package com.aihealth.module.health.vo;

import java.util.List;
import lombok.Builder;

/**
 * 健康预警详情视图（含趋势图、关键建议卡片与免责声明）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Builder
public record HealthWarningDetailVO(
        HealthWarningVO warning,
        String ruleVersion,
        HealthTrendVO trend,
        String analysisLead,
        List<WarningInsightVO> insights,
        String disclaimer
) {
}
