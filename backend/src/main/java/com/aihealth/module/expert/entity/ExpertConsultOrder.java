package com.aihealth.module.expert.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 专家咨询会话订单实体
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("expert_consult_order")
public class ExpertConsultOrder {

    /** 订单主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 咨询业务单号 */
    private String orderNo;

    /** 患者用户 ID */
    private Long userId;

    /** 咨询专家 ID */
    private Long expertId;

    /** 咨询服务形式（文字、语音、视频） */
    private String consultType;

    /** 本次咨询消耗积分数 */
    private Integer pointsCost;

    /** 关联积分扣减流水 ID */
    private Long ledgerId;

    /** 会话订单状态（进行中、已结束、已取消） */
    private String status;

    /** 咨询开始时间 */
    private LocalDateTime startedAt;

    /** 咨询结束时间 */
    private LocalDateTime endedAt;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 最后更新时间 */
    private LocalDateTime updatedAt;
}
