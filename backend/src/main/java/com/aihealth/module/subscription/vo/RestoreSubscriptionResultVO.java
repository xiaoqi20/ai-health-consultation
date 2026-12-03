package com.aihealth.module.subscription.vo;

import java.time.LocalDateTime;

/**
 * 恢复购买核验结果视图
 *
 * @param restored           是否核验并恢复有效会员状态
 * @param message            向用户展示的核验说明文案（明确无重复扣费）
 * @param memberStatus       核验同步后的最新会员状态（FREE / VIP）
 * @param memberExpireAt     核验同步后的最新到期时间（无有效记录时为空）
 * @param pointsBalance      当前可用积分余额
 * @param activeSubscription 核验到的最新有效订阅记录（无有效记录时为空）
 * @author xiaoqi
 * @date 2026-12-03
 */
public record RestoreSubscriptionResultVO(
        Boolean restored,
        String message,
        String memberStatus,
        LocalDateTime memberExpireAt,
        Integer pointsBalance,
        UserSubscriptionVO activeSubscription
) {
}
