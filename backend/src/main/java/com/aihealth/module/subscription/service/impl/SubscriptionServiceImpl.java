package com.aihealth.module.subscription.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.module.auth.service.UserService;
import com.aihealth.module.auth.vo.UserMemberSnapshotVO;
import com.aihealth.module.subscription.dto.CreateSubscriptionOrderDTO;
import com.aihealth.module.subscription.entity.PointsLedger;
import com.aihealth.module.subscription.entity.SubscriptionPlan;
import com.aihealth.module.subscription.entity.UserSubscription;
import com.aihealth.module.subscription.mapper.SubscriptionPlanMapper;
import com.aihealth.module.subscription.mapper.UserSubscriptionMapper;
import com.aihealth.module.subscription.service.PointsLedgerService;
import com.aihealth.module.subscription.service.SubscriptionService;
import com.aihealth.module.subscription.vo.PointsGrantResultVO;
import com.aihealth.module.subscription.vo.RestoreSubscriptionResultVO;
import com.aihealth.module.subscription.vo.SubscriptionOrderResultVO;
import com.aihealth.module.subscription.vo.SubscriptionOverviewVO;
import com.aihealth.module.subscription.vo.SubscriptionPlanVO;
import com.aihealth.module.subscription.vo.UserSubscriptionVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * 会员订阅开通、续费、取消与恢复购买核验服务实现
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubscriptionServiceImpl implements SubscriptionService {

    /** 方案启用状态 */
    private static final String PLAN_STATUS_ENABLED = "ENABLED";

    /** 订阅支付状态：已支付 */
    private static final String PAY_STATUS_PAID = "PAID";

    /** 订阅支付状态：已退款 */
    private static final String PAY_STATUS_REFUNDED = "REFUNDED";

    /** 订阅权益状态：生效中 */
    private static final String SUB_STATUS_ACTIVE = "ACTIVE";

    /** 订阅权益状态：已取消 */
    private static final String SUB_STATUS_CANCELLED = "CANCELLED";

    /** 会员状态：VIP */
    private static final String MEMBER_STATUS_VIP = "VIP";

    /** 会员状态：FREE */
    private static final String MEMBER_STATUS_FREE = "FREE";

    /** 统一每月赠送积分最低保障标准（严禁回退 200 口径） */
    private static final int UNIFIED_MONTHLY_POINTS = 300;

    /** 默认划线原价（元） */
    private static final BigDecimal DEFAULT_ORIGIN_PRICE = new BigDecimal("39.90");

    /** 允许的模拟支付渠道白名单 */
    private static final Set<String> ALLOWED_PAY_CHANNELS = Set.of(
            "MOCK_WECHAT",
            "MOCK_ALIPAY",
            "MOCK_BANK",
            "MOCK_PAY"
    );

    /** 默认权益文案兜底 */
    private static final List<String> DEFAULT_BENEFITS = List.of(
            "AI 智能问诊，不限次数健康咨询参考",
            "个性化健康趋势建议与风险预警",
            "每月赠送 300 积分，专业医生一对一文字咨询",
            "智能病历健康资料云端归档管理"
    );

    /** 订单号时间前缀格式 */
    private static final DateTimeFormatter SUB_NO_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /** 续费规则提示 */
    private static final String RENEW_NOTICE = "连续包月到期自动续费，支持随时在本页取消连续订阅";

    /** 本地模拟支付边界说明 */
    private static final String MOCK_PAY_NOTICE = "当前处于本地演示环境，确认支付将生成模拟支付回执并实时同步 300 积分到账";

    /** 协议摘要说明 */
    private static final String AGREEMENT_SUMMARY =
            "开通即代表同意《会员服务协议》与《自动扣费协议》，虚拟会员及赠送积分一经发放不支持无故退款，可随时取消下期续费。";

    private final SubscriptionPlanMapper subscriptionPlanMapper;
    private final UserSubscriptionMapper userSubscriptionMapper;
    private final PointsLedgerService pointsLedgerService;
    private final UserService userService;
    private final ObjectMapper objectMapper;

    /**
     * 获取当前登录用户的会员权益与可开通订阅方案总览
     *
     * @param currentUserId 当前登录用户 ID
     * @return 订阅总览视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    public SubscriptionOverviewVO getOverview(Long currentUserId) {
        // 1、查询当前登录用户的会员快照并加载全部可用订阅方案
        UserMemberSnapshotVO snapshot = userService.getUserMemberSnapshot(currentUserId);
        List<SubscriptionPlan> enabledPlans = subscriptionPlanMapper.selectList(
                new LambdaQueryWrapper<SubscriptionPlan>()
                        .eq(SubscriptionPlan::getStatus, PLAN_STATUS_ENABLED)
                        .orderByAsc(SubscriptionPlan::getId)
        );
        List<SubscriptionPlanVO> planVOs = (enabledPlans == null ? List.<SubscriptionPlan>of() : enabledPlans)
                .stream()
                .map(this::toPlanVO)
                .toList();

        // 2、查找当前用户最近一条有效已支付订单，并校准确认当前真实会员态
        LocalDateTime now = LocalDateTime.now();
        UserSubscription effectiveOrder = findLatestEffectiveOrder(currentUserId, now);
        Map<Long, SubscriptionPlan> planMap = buildPlanLookupMap(enabledPlans, effectiveOrder == null
                ? List.of()
                : List.of(effectiveOrder));
        UserSubscriptionVO activeSubscriptionVO = effectiveOrder == null
                ? null
                : toUserSubscriptionVO(effectiveOrder, planMap.get(effectiveOrder.getPlanId()));

        LocalDateTime effectiveExpireAt = resolveEffectiveExpireAt(snapshot, effectiveOrder, now);
        boolean isVipActive = effectiveExpireAt != null && effectiveExpireAt.isAfter(now);
        String effectiveMemberStatus = isVipActive ? MEMBER_STATUS_VIP : MEMBER_STATUS_FREE;

        // 3、组装并返回完整订阅总览视图
        return new SubscriptionOverviewVO(
                effectiveMemberStatus,
                isVipActive,
                effectiveExpireAt,
                snapshot.pointsBalance(),
                buildAccountDisplay(snapshot),
                activeSubscriptionVO,
                planVOs,
                RENEW_NOTICE,
                MOCK_PAY_NOTICE,
                AGREEMENT_SUMMARY
        );
    }

    /**
     * 模拟支付开通或续订连续包月会员，并幂等发放每月赠送 300 积分
     *
     * @param currentUserId 当前登录用户 ID
     * @param dto           创建订阅订单请求参数
     * @return 订阅开通结果视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SubscriptionOrderResultVO createOrder(Long currentUserId, CreateSubscriptionOrderDTO dto) {
        // 1、校验当前用户身份、协议同意状态与支付方式白名单
        if (currentUserId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        if (!Boolean.TRUE.equals(dto.agreedTerms())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请先阅读并同意会员服务协议与自动续费协议");
        }
        String normalizedPayChannel = normalizePayChannel(dto.payChannel());

        // 2、查询目标订阅方案并校验启用状态及 300 积分赠送基线
        String normalizedPlanCode = dto.planCode().trim();
        SubscriptionPlan plan = subscriptionPlanMapper.selectOne(
                new LambdaQueryWrapper<SubscriptionPlan>()
                        .eq(SubscriptionPlan::getPlanCode, normalizedPlanCode)
                        .last("LIMIT 1")
        );
        if (plan == null || !PLAN_STATUS_ENABLED.equalsIgnoreCase(plan.getStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "所选订阅方案不存在或已下线");
        }
        int grantPoints = resolveGrantPoints(plan);

        // 3、检查全局防重幂等键，若已处理过同一笔请求则直接回查并返回幂等结果
        String idempotencyKey = buildSubscriptionIdempotencyKey(currentUserId, dto.clientRequestId());
        PointsLedger existingLedger = pointsLedgerService.findByIdempotencyKeyForUser(currentUserId, idempotencyKey);
        if (existingLedger != null) {
            return buildIdempotentOrderResult(currentUserId, existingLedger, plan);
        }

        // 4、计算本次订阅权益生效区间（若已有未过期权益则在原到期时间后顺延）
        LocalDateTime now = LocalDateTime.now();
        int durationDays = (plan.getDurationDays() == null || plan.getDurationDays() <= 0)
                ? 30
                : plan.getDurationDays();
        UserSubscription latestEffective = findLatestEffectiveOrder(currentUserId, now);
        LocalDateTime startAt = (latestEffective != null
                && latestEffective.getExpireAt() != null
                && latestEffective.getExpireAt().isAfter(now))
                ? latestEffective.getExpireAt()
                : now;
        LocalDateTime expireAt = startAt.plusDays(durationDays);

        // 5、创建已支付订阅订单记录（生成唯一订阅单号）
        UserSubscription subscription = UserSubscription.builder()
                .subNo(generateSubNo())
                .userId(currentUserId)
                .planId(plan.getId())
                .payAmount(plan.getPriceAmount())
                .payChannel(normalizedPayChannel)
                .payStatus(PAY_STATUS_PAID)
                .status(SUB_STATUS_ACTIVE)
                .startAt(startAt)
                .expireAt(expireAt)
                .paidAt(now)
                .createdAt(now)
                .updatedAt(now)
                .build();
        userSubscriptionMapper.insert(subscription);

        // 6、通过权威积分账本幂等发放每月赠送 300 积分
        PointsGrantResultVO grantResult = pointsLedgerService.grantPoints(
                currentUserId,
                grantPoints,
                "SUB_GRANT",
                "SUBSCRIPTION",
                subscription.getId(),
                idempotencyKey,
                "开通" + plan.getPlanName() + "赠送 " + grantPoints + " 积分"
        );

        // 7、同步更新当前用户的会员状态与到期时间
        userService.updateMemberStatus(currentUserId, MEMBER_STATUS_VIP, expireAt);

        // 8、组装并返回开通结果视图
        return new SubscriptionOrderResultVO(
                toUserSubscriptionVO(subscription, plan),
                grantResult.pointsDelta(),
                grantResult.balanceAfter(),
                MEMBER_STATUS_VIP,
                expireAt,
                grantResult.idempotentHit()
        );
    }

    /**
     * 查询当前登录用户的历史订阅订单列表
     *
     * @param currentUserId 当前登录用户 ID
     * @return 按创建时间倒序排列的订阅订单列表
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    public List<UserSubscriptionVO> listOrders(Long currentUserId) {
        if (currentUserId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        List<UserSubscription> orders = userSubscriptionMapper.selectList(
                new LambdaQueryWrapper<UserSubscription>()
                        .eq(UserSubscription::getUserId, currentUserId)
                        .orderByDesc(UserSubscription::getCreatedAt)
                        .orderByDesc(UserSubscription::getId)
        );
        if (orders == null || orders.isEmpty()) {
            return List.of();
        }
        Map<Long, SubscriptionPlan> planMap = buildPlanLookupMap(null, orders);
        return orders.stream()
                .map(order -> toUserSubscriptionVO(order, planMap.get(order.getPlanId())))
                .toList();
    }

    /**
     * 取消当前登录用户的连续自动订阅（不退还已发放积分，保留当前有效期记录）
     *
     * @param currentUserId 当前登录用户 ID
     * @return 取消后的最新订阅总览视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SubscriptionOverviewVO cancelSubscription(Long currentUserId) {
        if (currentUserId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        // 1、查询当前用户所有处于生效中状态的已支付订阅订单
        List<UserSubscription> activeOrders = userSubscriptionMapper.selectList(
                new LambdaQueryWrapper<UserSubscription>()
                        .eq(UserSubscription::getUserId, currentUserId)
                        .eq(UserSubscription::getPayStatus, PAY_STATUS_PAID)
                        .eq(UserSubscription::getStatus, SUB_STATUS_ACTIVE)
        );
        if (activeOrders == null || activeOrders.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "当前没有生效中的连续订阅");
        }

        // 2、将连续订阅状态变更为已取消，停止下期自动续费提示
        LocalDateTime now = LocalDateTime.now();
        for (UserSubscription order : activeOrders) {
            order.setStatus(SUB_STATUS_CANCELLED);
            order.setUpdatedAt(now);
            userSubscriptionMapper.updateById(order);
        }

        // 3、返回刷新后的订阅总览
        return getOverview(currentUserId);
    }

    /**
     * 核验当前用户已支付记录并恢复有效会员状态（严禁产生扣费或重复发分）
     *
     * @param currentUserId 当前登录用户 ID
     * @return 恢复购买核验结果视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public RestoreSubscriptionResultVO restoreSubscription(Long currentUserId) {
        // 1、校验当前用户身份并读取账户最新积分余额
        UserMemberSnapshotVO snapshot = userService.getUserMemberSnapshot(currentUserId);
        LocalDateTime now = LocalDateTime.now();

        // 2、仅查询已支付且未过期的历史订阅记录（不新增订单、不扣费、不重复发放积分）
        UserSubscription latestValid = userSubscriptionMapper.selectOne(
                new LambdaQueryWrapper<UserSubscription>()
                        .eq(UserSubscription::getUserId, currentUserId)
                        .eq(UserSubscription::getPayStatus, PAY_STATUS_PAID)
                        .ne(UserSubscription::getStatus, PAY_STATUS_REFUNDED)
                        .gt(UserSubscription::getExpireAt, now)
                        .orderByDesc(UserSubscription::getExpireAt)
                        .orderByDesc(UserSubscription::getId)
                        .last("LIMIT 1")
        );

        // 3、根据核验结果同步会员状态并返回清晰说明
        if (latestValid != null) {
            userService.updateMemberStatus(currentUserId, MEMBER_STATUS_VIP, latestValid.getExpireAt());
            Map<Long, SubscriptionPlan> planMap = buildPlanLookupMap(null, List.of(latestValid));
            UserSubscriptionVO orderVO = toUserSubscriptionVO(latestValid, planMap.get(latestValid.getPlanId()));
            return new RestoreSubscriptionResultVO(
                    true,
                    "已为您核验并恢复有效会员状态，本次操作未产生任何扣费",
                    MEMBER_STATUS_VIP,
                    latestValid.getExpireAt(),
                    snapshot.pointsBalance(),
                    orderVO
            );
        }

        userService.updateMemberStatus(currentUserId, MEMBER_STATUS_FREE, null);
        return new RestoreSubscriptionResultVO(
                false,
                "未查询到未过期的有效付费订阅记录，本次操作未产生任何扣费",
                MEMBER_STATUS_FREE,
                null,
                snapshot.pointsBalance(),
                null
        );
    }

    /**
     * 查询当前用户最新一条有效（未过期）的已支付订阅记录
     *
     * @param currentUserId 当前登录用户 ID
     * @param now           当前参考时间
     * @return 最近一条有效订阅记录，不存在时返回 null
     * @author xiaoqi
     * @date 2026-12-03
     */
    private UserSubscription findLatestEffectiveOrder(Long currentUserId, LocalDateTime now) {
        UserSubscription activeOrder = userSubscriptionMapper.selectOne(
                new LambdaQueryWrapper<UserSubscription>()
                        .eq(UserSubscription::getUserId, currentUserId)
                        .eq(UserSubscription::getPayStatus, PAY_STATUS_PAID)
                        .eq(UserSubscription::getStatus, SUB_STATUS_ACTIVE)
                        .gt(UserSubscription::getExpireAt, now)
                        .orderByDesc(UserSubscription::getExpireAt)
                        .orderByDesc(UserSubscription::getId)
                        .last("LIMIT 1")
        );
        if (activeOrder != null) {
            return activeOrder;
        }
        return userSubscriptionMapper.selectOne(
                new LambdaQueryWrapper<UserSubscription>()
                        .eq(UserSubscription::getUserId, currentUserId)
                        .eq(UserSubscription::getPayStatus, PAY_STATUS_PAID)
                        .gt(UserSubscription::getExpireAt, now)
                        .orderByDesc(UserSubscription::getExpireAt)
                        .orderByDesc(UserSubscription::getId)
                        .last("LIMIT 1")
        );
    }

    /**
     * 解析当前账号真实有效的会员到期时间
     *
     * @param snapshot       用户会员快照
     * @param effectiveOrder 当前有效订阅订单
     * @param now            当前参考时间
     * @return 有效到期时间，已过期或未开通时返回 null
     * @author xiaoqi
     * @date 2026-12-03
     */
    private LocalDateTime resolveEffectiveExpireAt(
            UserMemberSnapshotVO snapshot,
            UserSubscription effectiveOrder,
            LocalDateTime now
    ) {
        if (effectiveOrder != null && effectiveOrder.getExpireAt() != null && effectiveOrder.getExpireAt().isAfter(now)) {
            return effectiveOrder.getExpireAt();
        }
        if (MEMBER_STATUS_VIP.equalsIgnoreCase(snapshot.memberStatus())
                && snapshot.memberExpireAt() != null
                && snapshot.memberExpireAt().isAfter(now)) {
            return snapshot.memberExpireAt();
        }
        return null;
    }

    /**
     * 命中防重复提交幂等流水时，回查原订阅订单并构造幂等返回视图
     *
     * @param currentUserId  当前登录用户 ID
     * @param existingLedger 已命中的积分发放流水
     * @param fallbackPlan   当前请求方案兜底
     * @return 订阅开通结果视图（幂等命中标记为 true）
     * @author xiaoqi
     * @date 2026-12-03
     */
    private SubscriptionOrderResultVO buildIdempotentOrderResult(
            Long currentUserId,
            PointsLedger existingLedger,
            SubscriptionPlan fallbackPlan
    ) {
        UserMemberSnapshotVO snapshot = userService.getUserMemberSnapshot(currentUserId);
        UserSubscription existingOrder = existingLedger.getBizId() == null
                ? null
                : userSubscriptionMapper.selectById(existingLedger.getBizId());
        if (existingOrder != null && !currentUserId.equals(existingOrder.getUserId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该订阅记录");
        }
        SubscriptionPlan matchedPlan = fallbackPlan;
        if (existingOrder != null && existingOrder.getPlanId() != null) {
            SubscriptionPlan loadedPlan = subscriptionPlanMapper.selectById(existingOrder.getPlanId());
            if (loadedPlan != null) {
                matchedPlan = loadedPlan;
            }
        }
        UserSubscriptionVO orderVO = existingOrder == null
                ? null
                : toUserSubscriptionVO(existingOrder, matchedPlan);
        LocalDateTime expireAt = existingOrder != null ? existingOrder.getExpireAt() : snapshot.memberExpireAt();
        return new SubscriptionOrderResultVO(
                orderVO,
                existingLedger.getPointsDelta(),
                snapshot.pointsBalance(),
                snapshot.memberStatus(),
                expireAt,
                true
        );
    }

    /**
     * 校验并规范化支付渠道编码
     *
     * @param payChannel 前端传入的支付渠道
     * @return 规范化后的支付渠道编码
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String normalizePayChannel(String payChannel) {
        String normalized = payChannel == null ? "" : payChannel.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_PAY_CHANNELS.contains(normalized)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的支付方式");
        }
        return normalized;
    }

    /**
     * 解析方案对应的每月赠送积分，确保不低于统一 300 积分标准
     *
     * @param plan 订阅方案实体
     * @return 赠送积分数（至少 300）
     * @author xiaoqi
     * @date 2026-12-03
     */
    private int resolveGrantPoints(SubscriptionPlan plan) {
        Integer configured = plan.getMonthlyPointsGrant();
        if (configured == null || configured < UNIFIED_MONTHLY_POINTS) {
            return UNIFIED_MONTHLY_POINTS;
        }
        return configured;
    }

    /**
     * 构造订阅发分全局幂等键
     *
     * @param currentUserId   当前登录用户 ID
     * @param clientRequestId 前端防重提交请求标识
     * @return 全局唯一幂等键
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String buildSubscriptionIdempotencyKey(Long currentUserId, String clientRequestId) {
        return "SUB_GRANT:" + currentUserId + ":" + clientRequestId.trim();
    }

    /**
     * 生成业务唯一订阅单号
     *
     * @return 订阅单号字符串
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String generateSubNo() {
        String timePart = LocalDateTime.now().format(SUB_NO_TIME_FORMATTER);
        int randomPart = ThreadLocalRandom.current().nextInt(100000, 1000000);
        return "SUB" + timePart + randomPart;
    }

    /**
     * 构建方案 ID 到方案实体的查找映射，避免订单列表逐条查库
     *
     * @param loadedPlans 已查询的方案列表（可为空）
     * @param orders      需要关联方案名称的订单列表
     * @return 方案主键映射表
     * @author xiaoqi
     * @date 2026-12-03
     */
    private Map<Long, SubscriptionPlan> buildPlanLookupMap(
            List<SubscriptionPlan> loadedPlans,
            List<UserSubscription> orders
    ) {
        List<SubscriptionPlan> allPlans = loadedPlans;
        if (allPlans == null || allPlans.isEmpty()) {
            if (orders == null || orders.isEmpty()) {
                return Collections.emptyMap();
            }
            Set<Long> planIds = orders.stream()
                    .map(UserSubscription::getPlanId)
                    .filter(id -> id != null)
                    .collect(Collectors.toSet());
            if (planIds.isEmpty()) {
                return Collections.emptyMap();
            }
            allPlans = subscriptionPlanMapper.selectList(
                    new LambdaQueryWrapper<SubscriptionPlan>().in(SubscriptionPlan::getId, planIds)
            );
        }
        if (allPlans == null || allPlans.isEmpty()) {
            return Collections.emptyMap();
        }
        return allPlans.stream().collect(Collectors.toMap(
                SubscriptionPlan::getId,
                Function.identity(),
                (first, second) -> first
        ));
    }

    /**
     * 将订阅方案实体转换为前端展示视图
     *
     * @param plan 订阅方案实体
     * @return 订阅方案视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    private SubscriptionPlanVO toPlanVO(SubscriptionPlan plan) {
        List<String> benefits = parseBenefits(plan.getBenefitsJson());
        return new SubscriptionPlanVO(
                plan.getId(),
                plan.getPlanCode(),
                plan.getPlanName(),
                plan.getPriceAmount(),
                DEFAULT_ORIGIN_PRICE,
                plan.getDurationDays() == null ? 30 : plan.getDurationDays(),
                resolveGrantPoints(plan),
                plan.getAutoRenew() != null && plan.getAutoRenew() == 1,
                benefits,
                "首月特惠"
        );
    }

    /**
     * 反序列化方案权益 JSON 文案，失败时安全回退默认权益列表
     *
     * @param benefitsJson 方案权益 JSON 文本
     * @return 权益描述列表
     * @author xiaoqi
     * @date 2026-12-03
     */
    private List<String> parseBenefits(String benefitsJson) {
        if (benefitsJson == null || benefitsJson.isBlank()) {
            return DEFAULT_BENEFITS;
        }
        try {
            List<String> parsed = objectMapper.readValue(benefitsJson, new TypeReference<List<String>>() {});
            if (parsed != null && !parsed.isEmpty()) {
                return parsed;
            }
        } catch (Exception ex) {
            log.warn("解析订阅方案权益说明失败，已安全降级默认文案: {}", ex.getMessage());
        }
        return DEFAULT_BENEFITS;
    }

    /**
     * 将用户订阅记录转换为前端展示视图
     *
     * @param order 用户订阅记录实体
     * @param plan  关联订阅方案（可为空）
     * @return 用户订阅订单视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    private UserSubscriptionVO toUserSubscriptionVO(UserSubscription order, SubscriptionPlan plan) {
        String effectiveStatus = resolveOrderEffectiveStatus(order);
        return new UserSubscriptionVO(
                order.getId(),
                order.getSubNo(),
                order.getPlanId(),
                plan != null ? plan.getPlanCode() : "MONTHLY_VIP_300",
                plan != null ? plan.getPlanName() : "连续包月会员",
                order.getPayAmount(),
                order.getPayChannel(),
                resolvePayChannelLabel(order.getPayChannel()),
                order.getPayStatus(),
                effectiveStatus,
                resolveOrderStatusLabel(effectiveStatus),
                order.getStartAt(),
                order.getExpireAt(),
                order.getPaidAt(),
                order.getCreatedAt()
        );
    }

    /**
     * 结合到期时间校正订单实时权益状态展示
     *
     * @param order 订阅订单实体
     * @return 订单权益状态编码
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String resolveOrderEffectiveStatus(UserSubscription order) {
        if (SUB_STATUS_CANCELLED.equalsIgnoreCase(order.getStatus())) {
            return SUB_STATUS_CANCELLED;
        }
        if (order.getExpireAt() != null && order.getExpireAt().isBefore(LocalDateTime.now())) {
            return "EXPIRED";
        }
        return order.getStatus() == null ? SUB_STATUS_ACTIVE : order.getStatus();
    }

    /**
     * 将支付渠道编码映射为中文名称
     *
     * @param payChannel 支付渠道编码
     * @return 支付渠道中文名称
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String resolvePayChannelLabel(String payChannel) {
        if (payChannel == null) {
            return "模拟支付";
        }
        return switch (payChannel.toUpperCase(Locale.ROOT)) {
            case "MOCK_WECHAT" -> "微信支付";
            case "MOCK_ALIPAY" -> "支付宝";
            case "MOCK_BANK" -> "银行卡支付";
            default -> "模拟支付";
        };
    }

    /**
     * 将订阅权益状态编码映射为中文标签
     *
     * @param status 权益状态编码
     * @return 状态中文标签
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String resolveOrderStatusLabel(String status) {
        if (status == null) {
            return "生效中";
        }
        return switch (status.toUpperCase(Locale.ROOT)) {
            case SUB_STATUS_ACTIVE -> "生效中";
            case SUB_STATUS_CANCELLED -> "已取消自动续费";
            case "EXPIRED" -> "已过期";
            default -> "已处理";
        };
    }

    /**
     * 拼装开通账号脱敏展示文案
     *
     * @param snapshot 用户会员快照
     * @return 脱敏账号展示文案
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String buildAccountDisplay(UserMemberSnapshotVO snapshot) {
        String nickname = (snapshot.nickname() == null || snapshot.nickname().isBlank())
                ? "健康用户"
                : snapshot.nickname();
        String phone = snapshot.phoneMasked() == null ? "" : snapshot.phoneMasked();
        return phone.isBlank() ? nickname : nickname + " (" + phone + ")";
    }
}
