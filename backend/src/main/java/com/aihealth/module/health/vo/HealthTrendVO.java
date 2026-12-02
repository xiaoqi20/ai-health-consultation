package com.aihealth.module.health.vo;

import java.util.List;
import lombok.Builder;

/**
 * 指标趋势图数据视图
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Builder
public record HealthTrendVO(
        String metricType,
        String metricLabel,
        String unit,
        int days,
        String latestValue,
        String latestTrendLabel,
        String averageValue,
        String averageTrendLabel,
        List<String> categories,
        List<HealthTrendSeriesVO> series,
        boolean hasAnyData
) {
}
