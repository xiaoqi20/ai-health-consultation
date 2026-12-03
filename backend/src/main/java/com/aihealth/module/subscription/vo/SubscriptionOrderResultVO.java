package com.aihealth.module.subscription.vo;

import java.time.LocalDateTime;

/**
 * 订阅支付开通结果视图
 *
 * @param subscription   本次开通或幂等命中的订阅订单详情
 * @param grantedPoints  本次同步发放的积分数（300 积分）
 * @param pointsBalance  最新可用积分余额
 * @param memberStatus   最新会员状态（VIP）
 * @param memberExpireAt 最新会员到期时间
 * @param idempotentHit  是否命中前端防重复提交幂等保护
 * @author xiaoqi
 * @date 2026-12-03
 */
public record SubscriptionOrderResultVO(
        UserSubscriptionVO subscription,
        Integer grantedPoints,
        Integer pointsBalance,
        String memberStatus,
        LocalDateTime memberExpireAt,
        Boolean idempotentHit
) {
}
