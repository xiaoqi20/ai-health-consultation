package com.aihealth.module.medication.entity;

import com.aihealth.module.medication.enums.RemindSendStatus;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用药提醒发送记录实体（用于幂等记录与查询历史触发结果）
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("medication_remind_log")
public class MedicationRemindLog {

    /** 日志主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联用药计划 ID */
    private Long planId;

    /** 所属患者用户 ID */
    private Long userId;

    /** 计划提醒日期 */
    private LocalDate scheduledDate;

    /** 计划提醒时分 */
    private String scheduledTime;

    /** 发送通道名称 */
    private String channel;

    /** 触发结果状态 */
    private String sendStatus;

    /** 跳过或失败原因说明 */
    private String failReason;

    /** 实际发送时间 */
    private LocalDateTime sentAt;

    /** 记录创建时间 */
    private LocalDateTime createdAt;

    /**
     * 构造一次用药提醒触发记录实体
     *
     * @param planId        关联用药计划 ID
     * @param userId        所属患者用户 ID
     * @param scheduledDate 计划提醒日期
     * @param scheduledTime 计划提醒时分（HH:mm）
     * @param channel       触发通道名称
     * @param sendStatus    发送结果状态
     * @param failReason    跳过或失败原因说明
     * @param sentAt        实际发送时间（未发送时可空）
     * @param now           记录创建时间
     * @return 待写入的提醒触发日志实体
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static MedicationRemindLog create(
            Long planId,
            Long userId,
            LocalDate scheduledDate,
            String scheduledTime,
            String channel,
            RemindSendStatus sendStatus,
            String failReason,
            LocalDateTime sentAt,
            LocalDateTime now
    ) {
        return MedicationRemindLog.builder()
                .planId(planId)
                .userId(userId)
                .scheduledDate(scheduledDate)
                .scheduledTime(scheduledTime)
                .channel(channel)
                .sendStatus(sendStatus.name())
                .failReason(failReason == null ? "" : failReason)
                .sentAt(sentAt)
                .createdAt(now)
                .build();
    }
}
