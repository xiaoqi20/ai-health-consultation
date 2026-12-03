package com.aihealth.module.subscription.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.auth.service.UserService;
import com.aihealth.module.auth.vo.UserMemberSnapshotVO;
import com.aihealth.module.subscription.entity.PointsLedger;
import com.aihealth.module.subscription.mapper.PointsLedgerMapper;
import com.aihealth.module.subscription.service.PointsLedgerService;
import com.aihealth.module.subscription.vo.PointsConsumeResultVO;
import com.aihealth.module.subscription.vo.PointsGrantResultVO;
import com.aihealth.module.subscription.vo.PointsLedgerItemVO;
import com.aihealth.module.subscription.vo.PointsSummaryVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 权威积分流水账本服务实现（统一承担积分发放、扣减、汇总统计与幂等保护）
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Service
@RequiredArgsConstructor
public class PointsLedgerServiceImpl implements PointsLedgerService {

    /** 积分变动类型：专家咨询消费 */
    private static final String CHANGE_TYPE_EXPERT_CONSUME = "EXPERT_CONSUME";

    /** 积分变动类型：订阅每月赠送 */
    private static final String CHANGE_TYPE_SUB_GRANT = "SUB_GRANT";

    /** 连续包月订阅统一每月赠送积分标准 */
    private static final int UNIFIED_MONTHLY_GRANT_POINTS = 300;

    /** 默认分页大小 */
    private static final int DEFAULT_PAGE_SIZE = 20;

    /** 单页最大拉取条数 */
    private static final int MAX_PAGE_SIZE = 50;

    /** 积分账本规则说明 */
    private static final String POINTS_RULES_NOTICE =
            "开通连续包月订阅每月赠送 300 积分；专家文字咨询每次扣减 10 积分，重复提交不会重复扣分或重复发分。";

    private final PointsLedgerMapper pointsLedgerMapper;
    private final UserService userService;

    /**
     * 按全局幂等键扣减当前用户积分并记录权威账本流水
     *
     * @param currentUserId  当前登录用户 ID
     * @param points         本次扣减积分数（正整数）
     * @param bizType        关联业务类型编码
     * @param bizId          关联业务主键 ID
     * @param idempotencyKey 全局幂等键
     * @param remark         流水说明
     * @return 积分扣减结果视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PointsConsumeResultVO consumePoints(
            Long currentUserId,
            int points,
            String bizType,
            Long bizId,
            String idempotencyKey,
            String remark
    ) {
        // 1、校验入参合法性与幂等键完整性
        if (currentUserId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        if (points <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "扣减积分必须大于 0");
        }
        String normalizedKey = normalizeIdempotencyKey(idempotencyKey, "缺少积分扣减幂等标识");

        // 2、先查询是否已经处理过相同幂等键，防止网络重试导致重复扣分
        PointsLedger existing = findByIdempotencyKey(normalizedKey);
        if (existing != null) {
            return buildConsumeIdempotentResult(currentUserId, existing);
        }

        // 3、委托用户服务执行原子余额扣减（余额不足将抛出业务异常并终止流程）
        int balanceAfter = userService.deductPointsBalance(currentUserId, points);

        // 4、写入权威积分账本流水；若高并发触发幂等唯一冲突则回查既有流水返回
        PointsLedger ledger = PointsLedger.builder()
                .userId(currentUserId)
                .changeType(CHANGE_TYPE_EXPERT_CONSUME)
                .pointsDelta(-points)
                .balanceAfter(balanceAfter)
                .bizType(bizType == null ? "EXPERT_CONSULT" : bizType.trim())
                .bizId(bizId)
                .idempotencyKey(normalizedKey)
                .remark(remark == null ? "" : remark.trim())
                .createdAt(LocalDateTime.now())
                .build();
        try {
            pointsLedgerMapper.insert(ledger);
            return new PointsConsumeResultVO(ledger.getId(), ledger.getPointsDelta(), balanceAfter, false);
        } catch (DuplicateKeyException ex) {
            PointsLedger duplicate = findByIdempotencyKey(normalizedKey);
            if (duplicate != null) {
                return buildConsumeIdempotentResult(currentUserId, duplicate);
            }
            throw ex;
        }
    }

    /**
     * 按全局幂等键查询当前用户的已有积分流水
     *
     * @param currentUserId  当前登录用户 ID
     * @param idempotencyKey 全局幂等键
     * @return 积分流水记录，不存在时返回 null
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    public PointsLedger findByIdempotencyKeyForUser(Long currentUserId, String idempotencyKey) {
        if (currentUserId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        String normalizedKey = normalizeIdempotencyKey(idempotencyKey, "缺少积分操作幂等标识");
        PointsLedger existing = findByIdempotencyKey(normalizedKey);
        if (existing != null && !currentUserId.equals(existing.getUserId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权操作该积分流水");
        }
        return existing;
    }

    /**
     * 按全局幂等键向当前用户发放积分并记录权威账本流水
     *
     * @param currentUserId  当前登录用户 ID
     * @param points         本次发放积分数（正整数）
     * @param changeType     积分变动类型编码
     * @param bizType        关联业务类型编码
     * @param bizId          关联业务记录 ID
     * @param idempotencyKey 全局幂等键
     * @param remark         流水说明
     * @return 积分发放结果视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PointsGrantResultVO grantPoints(
            Long currentUserId,
            int points,
            String changeType,
            String bizType,
            Long bizId,
            String idempotencyKey,
            String remark
    ) {
        // 1、校验入参合法性与幂等键完整性
        if (currentUserId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        if (points <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "发放积分必须大于 0");
        }
        String normalizedKey = normalizeIdempotencyKey(idempotencyKey, "缺少积分发放幂等标识");

        // 2、先查询是否已经处理过相同幂等键，防止重复下单/重复发放积分
        PointsLedger existing = findByIdempotencyKey(normalizedKey);
        if (existing != null) {
            return buildGrantIdempotentResult(currentUserId, existing);
        }

        // 3、委托用户服务执行原子余额增加，返回最新积分结余
        int balanceAfter = userService.addPointsBalance(currentUserId, points);

        // 4、写入权威积分账本流水；若高并发触发唯一约束冲突则回查既有流水返回
        String resolvedChangeType = (changeType == null || changeType.isBlank())
                ? CHANGE_TYPE_SUB_GRANT
                : changeType.trim().toUpperCase(Locale.ROOT);
        String resolvedBizType = (bizType == null || bizType.isBlank())
                ? "SUBSCRIPTION"
                : bizType.trim().toUpperCase(Locale.ROOT);
        PointsLedger ledger = PointsLedger.builder()
                .userId(currentUserId)
                .changeType(resolvedChangeType)
                .pointsDelta(points)
                .balanceAfter(balanceAfter)
                .bizType(resolvedBizType)
                .bizId(bizId)
                .idempotencyKey(normalizedKey)
                .remark(remark == null ? "" : remark.trim())
                .createdAt(LocalDateTime.now())
                .build();
        try {
            pointsLedgerMapper.insert(ledger);
            return new PointsGrantResultVO(ledger.getId(), ledger.getPointsDelta(), balanceAfter, false);
        } catch (DuplicateKeyException ex) {
            PointsLedger duplicate = findByIdempotencyKey(normalizedKey);
            if (duplicate != null) {
                return buildGrantIdempotentResult(currentUserId, duplicate);
            }
            throw ex;
        }
    }

    /**
     * 查询当前登录用户的积分汇总余额与收支统计
     *
     * @param currentUserId 当前登录用户 ID
     * @return 积分汇总视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    public PointsSummaryVO getPointsSummary(Long currentUserId) {
        // 1、查询当前登录用户的会员状态与可用积分余额快照
        UserMemberSnapshotVO snapshot = userService.getUserMemberSnapshot(currentUserId);

        // 2、汇总当前用户的全部积分流水，计算历史累计发放与累计消耗
        List<PointsLedger> ledgers = pointsLedgerMapper.selectList(
                new LambdaQueryWrapper<PointsLedger>()
                        .eq(PointsLedger::getUserId, currentUserId)
        );
        int totalGranted = 0;
        int totalConsumed = 0;
        if (ledgers != null) {
            for (PointsLedger ledger : ledgers) {
                int delta = ledger.getPointsDelta() == null ? 0 : ledger.getPointsDelta();
                if (delta > 0) {
                    totalGranted += delta;
                } else if (delta < 0) {
                    totalConsumed += Math.abs(delta);
                }
            }
        }

        // 3、校验有效会员状态展示（防止到期后状态仍停留为 VIP）
        String effectiveMemberStatus = resolveEffectiveMemberStatus(snapshot);
        LocalDateTime effectiveExpireAt = "VIP".equals(effectiveMemberStatus) ? snapshot.memberExpireAt() : null;
        return new PointsSummaryVO(
                snapshot.pointsBalance(),
                totalGranted,
                totalConsumed,
                effectiveMemberStatus,
                effectiveExpireAt,
                UNIFIED_MONTHLY_GRANT_POINTS,
                POINTS_RULES_NOTICE
        );
    }

    /**
     * 分页查询当前登录用户的权威积分流水明细
     *
     * @param currentUserId 当前登录用户 ID
     * @param direction     筛选方向或具体变动类型
     * @param page          页码（从 1 开始）
     * @param pageSize      每页条数
     * @return 积分流水明细分页结果
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    public PageVO<PointsLedgerItemVO> listPointsLedger(
            Long currentUserId,
            String direction,
            Integer page,
            Integer pageSize
    ) {
        // 1、校验当前用户身份并归一化分页参数
        if (currentUserId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        int normalizedPage = (page == null || page < 1) ? 1 : page;
        int normalizedSize = (pageSize == null || pageSize < 1)
                ? DEFAULT_PAGE_SIZE
                : Math.min(pageSize, MAX_PAGE_SIZE);

        // 2、构造归属当前用户的查询条件与方向/类型筛选条件
        LambdaQueryWrapper<PointsLedger> wrapper = new LambdaQueryWrapper<PointsLedger>()
                .eq(PointsLedger::getUserId, currentUserId);
        applyDirectionFilter(wrapper, direction);
        wrapper.orderByDesc(PointsLedger::getCreatedAt)
                .orderByDesc(PointsLedger::getId);

        // 3、执行分页查询并映射为前端展示视图
        Page<PointsLedger> resultPage = pointsLedgerMapper.selectPage(
                new Page<>(normalizedPage, normalizedSize),
                wrapper
        );
        List<PointsLedgerItemVO> items = resultPage.getRecords() == null
                ? List.of()
                : resultPage.getRecords().stream().map(PointsLedgerItemVO::from).toList();
        return new PageVO<>(items, resultPage.getTotal(), normalizedPage, normalizedSize);
    }

    /**
     * 根据前端筛选参数追加流水方向或变动类型过滤条件
     *
     * @param wrapper   查询条件构造器
     * @param direction 方向或变动类型参数
     * @author xiaoqi
     * @date 2026-12-03
     */
    private void applyDirectionFilter(LambdaQueryWrapper<PointsLedger> wrapper, String direction) {
        if (direction == null || direction.isBlank()) {
            return;
        }
        String normalized = direction.trim().toUpperCase(Locale.ROOT);
        if ("ALL".equals(normalized)) {
            return;
        }
        if ("GRANT".equals(normalized)) {
            wrapper.gt(PointsLedger::getPointsDelta, 0);
            return;
        }
        if ("CONSUME".equals(normalized)) {
            wrapper.lt(PointsLedger::getPointsDelta, 0);
            return;
        }
        wrapper.eq(PointsLedger::getChangeType, normalized);
    }

    /**
     * 按全局幂等键查询已落库的积分流水
     *
     * @param idempotencyKey 全局幂等键
     * @return 积分流水实体，不存在时返回 null
     * @author xiaoqi
     * @date 2026-12-03
     */
    private PointsLedger findByIdempotencyKey(String idempotencyKey) {
        return pointsLedgerMapper.selectOne(new LambdaQueryWrapper<PointsLedger>()
                .eq(PointsLedger::getIdempotencyKey, idempotencyKey)
                .last("LIMIT 1"));
    }

    /**
     * 规范化并校验幂等键非空
     *
     * @param idempotencyKey 原始幂等键
     * @param emptyMessage   为空时的报错提示
     * @return 去除首尾空白后的幂等键
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String normalizeIdempotencyKey(String idempotencyKey, String emptyMessage) {
        String normalized = idempotencyKey == null ? "" : idempotencyKey.trim();
        if (normalized.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, emptyMessage);
        }
        return normalized;
    }

    /**
     * 结合会员到期时间判定当前有效的会员状态展示值
     *
     * @param snapshot 用户会员与积分快照
     * @return 有效会员状态（VIP / FREE）
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String resolveEffectiveMemberStatus(UserMemberSnapshotVO snapshot) {
        if ("VIP".equalsIgnoreCase(snapshot.memberStatus())
                && snapshot.memberExpireAt() != null
                && snapshot.memberExpireAt().isAfter(LocalDateTime.now())) {
            return "VIP";
        }
        return "FREE";
    }

    /**
     * 校验幂等流水的用户归属并构造扣减幂等命中结果
     *
     * @param currentUserId 当前登录用户 ID
     * @param existing      已存在的积分流水实体
     * @return 积分扣减结果视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    private PointsConsumeResultVO buildConsumeIdempotentResult(Long currentUserId, PointsLedger existing) {
        if (!currentUserId.equals(existing.getUserId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权操作该积分流水");
        }
        return new PointsConsumeResultVO(
                existing.getId(),
                existing.getPointsDelta(),
                existing.getBalanceAfter(),
                true
        );
    }

    /**
     * 校验幂等流水的用户归属并构造发放幂等命中结果
     *
     * @param currentUserId 当前登录用户 ID
     * @param existing      已存在的积分流水实体
     * @return 积分发放结果视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    private PointsGrantResultVO buildGrantIdempotentResult(Long currentUserId, PointsLedger existing) {
        if (!currentUserId.equals(existing.getUserId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权操作该积分流水");
        }
        return new PointsGrantResultVO(
                existing.getId(),
                existing.getPointsDelta(),
                existing.getBalanceAfter(),
                true
        );
    }
}
