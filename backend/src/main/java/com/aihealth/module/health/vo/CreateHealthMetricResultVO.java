package com.aihealth.module.health.vo;

import lombok.Builder;

/**
 * 录入健康指标测量记录的返回视图
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Builder
public record CreateHealthMetricResultVO(
        HealthMetricRecordVO record,
        HealthWarningVO triggeredWarning
) {
}
