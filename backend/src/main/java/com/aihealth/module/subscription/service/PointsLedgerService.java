package com.aihealth.module.subscription.service;

import com.aihealth.common.result.PageVO;
import com.aihealth.module.subscription.entity.PointsLedger;
import com.aihealth.module.subscription.vo.PointsConsumeResultVO;
import com.aihealth.module.subscription.vo.PointsGrantResultVO;
import com.aihealth.module.subscription.vo.PointsLedgerItemVO;
import com.aihealth.module.subscription.vo.PointsSummaryVO;

/**
 * 权威积分流水账本服务接口
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
public interface PointsLedgerService {

    /**
     * 按全局幂等键扣减当前用户的积分并写入权威账本流水
     *
     * @param currentUserId  当前登录用户 ID
     * @param points         本次扣减积分数（必须大于 0）
     * @param bizType        关联业务类型
     * @param bizId          关联业务记录 ID（可为空）
     * @param idempotencyKey 全局幂等键
     * @param remark         流水摘要说明
     * @return 积分扣减结果视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    PointsConsumeResultVO consumePoints(
            Long currentUserId,
            int points,
            String bizType,
            Long bizId,
            String idempotencyKey,
            String remark
    );

    /**
     * 按全局幂等键查询已落库的积分流水，并校验是否归属当前用户
     *
     * @param currentUserId  当前登录用户 ID
     * @param idempotencyKey 全局幂等键
     * @return 对应的积分流水记录，不存在时返回 null
     * @author xiaoqi
     * @date 2026-12-03
     */
    PointsLedger findByIdempotencyKeyForUser(Long currentUserId, String idempotencyKey);

    /**
     * 按全局幂等键向当前用户发放积分并写入权威账本流水
     *
     * @param currentUserId  当前登录用户 ID
     * @param points         本次发放积分数（必须大于 0）
     * @param changeType     积分变动类型编码
     * @param bizType        关联业务类型编码
     * @param bizId          关联业务记录 ID
     * @param idempotencyKey 全局幂等键
     * @param remark         流水摘要说明
     * @return 积分发放结果视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    PointsGrantResultVO grantPoints(
            Long currentUserId,
            int points,
            String changeType,
            String bizType,
            Long bizId,
            String idempotencyKey,
            String remark
    );

    /**
     * 查询当前登录用户的积分汇总余额与收支统计
     *
     * @param currentUserId 当前登录用户 ID
     * @return 积分汇总视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    PointsSummaryVO getPointsSummary(Long currentUserId);

    /**
     * 分页查询当前登录用户的权威积分流水明细
     *
     * @param currentUserId 当前登录用户 ID
     * @param direction     筛选方向或变动类型（ALL / GRANT / CONSUME 或具体类型编码）
     * @param page          页码（从 1 开始）
     * @param pageSize      每页条数
     * @return 积分流水明细分页结果
     * @author xiaoqi
     * @date 2026-12-03
     */
    PageVO<PointsLedgerItemVO> listPointsLedger(
            Long currentUserId,
            String direction,
            Integer page,
            Integer pageSize
    );
}
