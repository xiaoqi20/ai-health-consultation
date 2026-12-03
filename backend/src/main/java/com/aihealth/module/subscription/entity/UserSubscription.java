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
 * 用户订阅订单实体，记录会员开通记录、支付状态、渠道与有效期区间
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("user_subscription")
public class UserSubscription {

    /** 订阅记录主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 业务唯一订阅单号 */
    private String subNo;

    /** 患者用户 ID */
    private Long userId;

    /** 关联订阅方案主键 ID */
    private Long planId;

    /** 本次实付金额（元） */
    private BigDecimal payAmount;

    /** 支付方式渠道编码 */
    private String payChannel;

    /** 支付状态（PENDING / PAID / CANCELLED / REFUNDED） */
    private String payStatus;

    /** 会员权益状态（ACTIVE / EXPIRED / CANCELLED） */
    private String status;

    /** 本次会员权益生效起始时间 */
    private LocalDateTime startAt;

    /** 本次会员权益到期时间 */
    private LocalDateTime expireAt;

    /** 支付确认时间 */
    private LocalDateTime paidAt;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
