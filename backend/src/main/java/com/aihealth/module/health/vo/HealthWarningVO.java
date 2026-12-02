package com.aihealth.module.health.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.health.entity.HealthWarningRecord;
import com.aihealth.module.health.enums.HealthMetricType;
import com.aihealth.module.health.enums.WarningRiskLevel;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import lombok.Builder;

/**
 * 健康预警列表项视图
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Builder
public record HealthWarningVO(
        Long id,
        String metricType,
        String metricLabel,
        String riskLevel,
        String riskLevelLabel,
        String title,
        String detailText,
        String triggerValue,
        String readStatus,
        String triggeredAt,
        String dateGroup
) {

    /**
     * 将预警记录实体转换为列表视图
     *
     * @param entity 预警记录实体
     * @return 预警列表视图
     */
    public static HealthWarningVO from(HealthWarningRecord entity) {
        HealthMetricType metricType = HealthMetricType.fromCode(entity.getMetricType());
        WarningRiskLevel level = WarningRiskLevel.fromCode(entity.getRiskLevel());
        return HealthWarningVO.builder()
                .id(entity.getId())
                .metricType(metricType.name())
                .metricLabel(metricType.getLabel())
                .riskLevel(level.name())
                .riskLevelLabel(level.getLabel())
                .title(entity.getTitle())
                .detailText(entity.getDetailText())
                .triggerValue(entity.getTriggerValue())
                .readStatus(entity.getReadStatus())
                .triggeredAt(DateTimeUtil.formatDateTime(entity.getTriggeredAt()))
                .dateGroup(resolveDateGroup(entity.getTriggeredAt()))
                .build();
    }

    private static String resolveDateGroup(LocalDateTime triggeredAt) {
        if (triggeredAt == null) {
            return "最近";
        }
        LocalDate date = triggeredAt.toLocalDate();
        LocalDate today = LocalDate.now();
        if (date.equals(today)) {
            return "今天";
        }
        long diffDays = ChronoUnit.DAYS.between(date, today);
        return diffDays >= 0 && diffDays <= 7 ? "近7天" : "更早";
    }
}
