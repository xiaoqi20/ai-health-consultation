package com.aihealth.module.health.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * 录入单条健康指标测量数据的请求参数
 *
 * @param metricType     指标类型（BLOOD_PRESSURE / HEART_RATE / BLOOD_GLUCOSE / BLOOD_OXYGEN）
 * @param valuePrimary   主测量值
 * @param valueSecondary 副测量值（录入血压时填写舒张压）
 * @param measuredAt     可选实际测量时间（yyyy-MM-dd HH:mm:ss，不传默认当前时间）
 * @author xiaoqi
 * @date 2026-12-01
 */
public record CreateHealthMetricDTO(
        @NotBlank(message = "请选择健康指标类型")
        String metricType,

        @NotNull(message = "请填写测量数值")
        @DecimalMin(value = "0.1", message = "测量数值必须大于 0")
        BigDecimal valuePrimary,

        BigDecimal valueSecondary,

        String measuredAt
) {
}
