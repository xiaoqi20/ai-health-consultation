package com.aihealth.module.subscription.vo;

import java.math.BigDecimal;
import java.util.List;

/**
 * 订阅会员方案展示视图
 *
 * @param id                 方案主键 ID
 * @param planCode           方案唯一编码
 * @param planName           方案展示名称
 * @param priceAmount        当前优惠售价（元）
 * @param originPriceAmount  划线原价（元）
 * @param durationDays       单期有效天数（月度 30 天）
 * @param monthlyPointsGrant 每月赠送积分数量（统一 300 积分）
 * @param autoRenew          是否连续订阅方案
 * @param benefits           会员权益文案列表
 * @param promoTag           促销角标文案（如 首月特惠）
 * @author xiaoqi
 * @date 2026-12-03
 */
public record SubscriptionPlanVO(
        Long id,
        String planCode,
        String planName,
        BigDecimal priceAmount,
        BigDecimal originPriceAmount,
        Integer durationDays,
        Integer monthlyPointsGrant,
        Boolean autoRenew,
        List<String> benefits,
        String promoTag
) {
}
