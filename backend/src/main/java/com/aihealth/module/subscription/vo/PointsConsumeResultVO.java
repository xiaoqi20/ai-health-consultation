package com.aihealth.module.subscription.vo;

/**
 * 积分扣减执行结果视图
 *
 * @param ledgerId      生成的权威积分流水 ID
 * @param pointsDelta   本次变动积分值（扣减为负数）
 * @param balanceAfter  本次变动后的最新可用积分余额
 * @param idempotentHit 是否命中已有幂等流水而未重复扣分
 * @author xiaoqi
 * @date 2026-12-03
 */
public record PointsConsumeResultVO(
        Long ledgerId,
        Integer pointsDelta,
        Integer balanceAfter,
        Boolean idempotentHit
) {
}
