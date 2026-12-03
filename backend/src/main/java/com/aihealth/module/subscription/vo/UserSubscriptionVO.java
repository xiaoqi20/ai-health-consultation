package com.aihealth.module.subscription.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用户订阅订单记录视图
 *
 * @param id              订阅记录主键 ID
 * @param subNo           订阅单号
 * @param planId          关联订阅方案主键 ID
 * @param planCode        订阅方案编码
 * @param planName        订阅方案名称
 * @param payAmount       实付金额（元）
 * @param payChannel      支付渠道编码
 * @param payChannelLabel 支付渠道中文标签
 * @param payStatus       支付状态编码
 * @param status          会员权益状态编码（ACTIVE / EXPIRED / CANCELLED）
 * @param statusLabel     会员权益状态中文标签
 * @param startAt         权益生效起始时间
 * @param expireAt        权益到期时间
 * @param paidAt          支付确认时间
 * @param createdAt       订单创建时间
 * @author xiaoqi
 * @date 2026-12-03
 */
public record UserSubscriptionVO(
        Long id,
        String subNo,
        Long planId,
        String planCode,
        String planName,
        BigDecimal payAmount,
        String payChannel,
        String payChannelLabel,
        String payStatus,
        String status,
        String statusLabel,
        LocalDateTime startAt,
        LocalDateTime expireAt,
        LocalDateTime paidAt,
        LocalDateTime createdAt
) {
}
