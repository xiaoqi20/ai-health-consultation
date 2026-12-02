package com.aihealth.module.health.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.health.entity.HealthMetricRecord;
import com.aihealth.module.health.enums.HealthMetricType;
import com.aihealth.module.health.enums.MetricSourceType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import lombok.Builder;

/**
 * 健康指标测量记录视图
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Builder
public record HealthMetricRecordVO(
        Long id,
        String metricType,
        String metricLabel,
        String displayValue,
        BigDecimal valuePrimary,
        BigDecimal valueSecondary,
        String unit,
        String sourceType,
        String sourceLabel,
        String measuredAt,
        String syncedAt
) {

    /**
     * 格式化单条测量数值用于展示（血压展示为 高压/低压）
     *
     * @param type      指标枚举
     * @param primary   主测量值
     * @param secondary 副测量值
     * @return 展示数值字符串
     */
    public static String formatDisplayValue(HealthMetricType type, BigDecimal primary, BigDecimal secondary) {
        if (primary == null) {
            return "--";
        }
        if (type == HealthMetricType.BLOOD_PRESSURE && secondary != null) {
            return primary.setScale(0, RoundingMode.HALF_UP).toPlainString()
                    + "/"
                    + secondary.setScale(0, RoundingMode.HALF_UP).toPlainString();
        }
        if (type == HealthMetricType.BLOOD_GLUCOSE) {
            return primary.setScale(1, RoundingMode.HALF_UP).toPlainString();
        }
        return primary.setScale(0, RoundingMode.HALF_UP).toPlainString();
    }

    /**
     * 将健康指标记录实体转换为列表展示视图
     *
     * @param entity 指标记录实体
     * @return 指标记录视图
     */
    public static HealthMetricRecordVO from(HealthMetricRecord entity) {
        HealthMetricType type = HealthMetricType.fromCode(entity.getMetricType());
        return HealthMetricRecordVO.builder()
                .id(entity.getId())
                .metricType(type.name())
                .metricLabel(type.getLabel())
                .displayValue(formatDisplayValue(type, entity.getValuePrimary(), entity.getValueSecondary()))
                .valuePrimary(entity.getValuePrimary())
                .valueSecondary(entity.getValueSecondary())
                .unit(entity.getUnit())
                .sourceType(entity.getSourceType())
                .sourceLabel(MetricSourceType.resolveLabel(entity.getSourceType()))
                .measuredAt(DateTimeUtil.formatDateTime(entity.getMeasuredAt()))
                .syncedAt(DateTimeUtil.formatDateTime(entity.getSyncedAt()))
                .build();
    }
}
