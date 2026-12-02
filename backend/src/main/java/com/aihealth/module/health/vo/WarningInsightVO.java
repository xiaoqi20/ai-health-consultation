package com.aihealth.module.health.vo;

import lombok.Builder;

/**
 * 预警详情中的关键关注与健康建议卡片
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Builder
public record WarningInsightVO(
        String title,
        String description,
        String theme
) {
}
