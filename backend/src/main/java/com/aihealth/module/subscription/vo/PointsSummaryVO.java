package com.aihealth.module.subscription.vo;

import java.time.LocalDateTime;

/**
 * 用户积分汇总与会员权益状态视图
 *
 * @param pointsBalance      当前可用积分余额
 * @param totalGranted       历史累计发放积分数
 * @param totalConsumed      历史累计消耗积分数（正数展示）
 * @param memberStatus       当前会员状态（FREE 免费用户 / VIP 会员）
 * @param memberExpireAt     当前会员到期时间（未开通或已过期时可为空）
 * @param monthlyGrantPoints 连续包月订阅每月赠送积分标准（统一 300 积分）
 * @param rulesNotice        积分获取、消费与防重复扣减规则说明
 * @author xiaoqi
 * @date 2026-12-03
 */
public record PointsSummaryVO(
        Integer pointsBalance,
        Integer totalGranted,
        Integer totalConsumed,
        String memberStatus,
        LocalDateTime memberExpireAt,
        Integer monthlyGrantPoints,
        String rulesNotice
) {
}
