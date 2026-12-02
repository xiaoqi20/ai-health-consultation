package com.aihealth.module.health.vo;

import java.math.BigDecimal;
import lombok.Builder;

/**
 * 单项实时健康指标视图
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Builder
public record RealtimeMetricVO(
        String metricType,
        String metricLabel,
        String unit,
        boolean hasData,
        String displayValue,
        BigDecimal valuePrimary,
        BigDecimal valueSecondary,
        String trendLabel,
        String trendDirection,
        String sourceType,
        String sourceLabel,
        String measuredAt,
        String syncedAt
) {
}
