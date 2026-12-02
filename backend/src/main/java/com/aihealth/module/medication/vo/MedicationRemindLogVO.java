package com.aihealth.module.medication.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.medication.entity.MedicationRemindLog;
import com.aihealth.module.medication.enums.RemindSendStatus;
import lombok.Builder;

/**
 * 用药提醒触发记录视图对象
 *
 * @param id              触发日志主键 ID
 * @param planId          关联的用药计划 ID
 * @param drugName        药品名称（原计划已移除时展示为已移除药品）
 * @param scheduledDate   计划提醒日期（yyyy-MM-dd）
 * @param scheduledTime   计划提醒时分（HH:mm）
 * @param channel         触发通道名称（WX_SUBSCRIBE / IN_APP_MOCK）
 * @param sendStatus      发送结果状态编码（PENDING / SENT / FAILED / SKIPPED）
 * @param sendStatusLabel 发送结果中文标签
 * @param failReason      跳过或失败原因说明
 * @param sentAt          实际发送时间（yyyy-MM-dd HH:mm:ss）
 * @param createdAt       日志创建时间（yyyy-MM-dd HH:mm:ss）
 * @author xiaoqi
 * @date 2026-12-02
 */
@Builder
public record MedicationRemindLogVO(
        Long id,
        Long planId,
        String drugName,
        String scheduledDate,
        String scheduledTime,
        String channel,
        String sendStatus,
        String sendStatusLabel,
        String failReason,
        String sentAt,
        String createdAt
) {
    /**
     * 将提醒日志实体与对应的药品名称组装为前端展示视图
     *
     * @param log      提醒触发日志实体
     * @param drugName 对应药品名称
     * @return 提醒触发记录展示视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static MedicationRemindLogVO from(MedicationRemindLog log, String drugName) {
        RemindSendStatus statusEnum = RemindSendStatus.fromCode(log.getSendStatus());
        return MedicationRemindLogVO.builder()
                .id(log.getId())
                .planId(log.getPlanId())
                .drugName(drugName == null || drugName.isBlank() ? "已移除药品" : drugName)
                .scheduledDate(log.getScheduledDate() == null ? "" : log.getScheduledDate().toString())
                .scheduledTime(log.getScheduledTime())
                .channel(log.getChannel())
                .sendStatus(statusEnum.name())
                .sendStatusLabel(statusEnum.getLabel())
                .failReason(log.getFailReason() == null ? "" : log.getFailReason())
                .sentAt(DateTimeUtil.formatDateTime(log.getSentAt()))
                .createdAt(DateTimeUtil.formatDateTime(log.getCreatedAt()))
                .build();
    }
}
