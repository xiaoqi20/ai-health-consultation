package com.aihealth.module.subscription.vo;

/**
 * 积分发放执行结果视图
 *
 * @param ledgerId      生成的权威积分流水 ID
 * @param pointsDelta   本次发放的积分数（正数）
 * @param balanceAfter  本次发放后的最新可用积分余额
 * @param idempotentHit 是否命中已有幂等流水而未重复发分
 * @author xiaoqi
 * @date 2026-12-03
 */
public record PointsGrantResultVO(
        Long ledgerId,
        Integer pointsDelta,
        Integer balanceAfter,
        Boolean idempotentHit
) {
}
