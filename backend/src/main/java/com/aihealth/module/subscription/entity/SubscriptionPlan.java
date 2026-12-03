package com.aihealth.module.subscription.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 订阅会员方案实体，维护会员价格、周期、每月赠送积分数及权益说明
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("subscription_plan")
public class SubscriptionPlan {

    /** 方案主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 方案唯一编码（如 MONTHLY_VIP_300） */
    private String planCode;

    /** 方案展示名称（如 连续包月会员） */
    private String planName;

    /** 实付售价（元） */
    private BigDecimal priceAmount;

    /** 有效期天数（如 30 天） */
    private Integer durationDays;

    /** 每月赠送积分数量（统一为 300 积分） */
    private Integer monthlyPointsGrant;

    /** 是否支持连续自动续费（1 是 / 0 否） */
    private Integer autoRenew;

    /** 权益说明列表序列化 JSON 文本 */
    private String benefitsJson;

    /** 方案启用状态（ENABLED / DISABLED） */
    private String status;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
