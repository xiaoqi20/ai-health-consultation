package com.aihealth.module.subscription.vo;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 患者端订阅开通与权益总览视图
 *
 * @param memberStatus       当前会员状态编码（FREE / VIP）
 * @param isVipActive        当前是否存在未过期的有效会员权益
 * @param memberExpireAt     当前会员到期时间（未开通或已过期时可为空）
 * @param pointsBalance      当前可用积分余额
 * @param accountDisplay     当前开通账号脱敏展示文案（如 昵称 (手机号)）
 * @param activeSubscription 最近一条未过期的有效订阅订单（无有效订单时为空）
 * @param plans              当前可开通的订阅方案列表
 * @param renewNotice        自动续费与取消规则说明
 * @param mockPayNotice      本地模拟支付说明（生产接真实支付平台后替换）
 * @param agreementSummary   会员服务与自动续费协议摘要说明
 * @author xiaoqi
 * @date 2026-12-03
 */
public record SubscriptionOverviewVO(
        String memberStatus,
        Boolean isVipActive,
        LocalDateTime memberExpireAt,
        Integer pointsBalance,
        String accountDisplay,
        UserSubscriptionVO activeSubscription,
        List<SubscriptionPlanVO> plans,
        String renewNotice,
        String mockPayNotice,
        String agreementSummary
) {
}
