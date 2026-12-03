package com.aihealth.module.subscription.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 权威积分流水账本实体，记录每次积分发放、消费扣减与结余变化
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("points_ledger")
public class PointsLedger {

    /** 积分流水主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 患者用户 ID */
    private Long userId;

    /** 积分变动类型（如发放、专家咨询消费、退款等） */
    private String changeType;

    /** 本次变动积分值（发放为正数，扣减为负数） */
    private Integer pointsDelta;

    /** 本次变动完成后的可用积分结余 */
    private Integer balanceAfter;

    /** 关联业务类型编码 */
    private String bizType;

    /** 关联业务记录主键 ID */
    private Long bizId;

    /** 全局幂等键，防止重复提交造成重复扣分或重复发分 */
    private String idempotencyKey;

    /** 流水变动摘要说明 */
    private String remark;

    /** 流水发生时间 */
    private LocalDateTime createdAt;
}
