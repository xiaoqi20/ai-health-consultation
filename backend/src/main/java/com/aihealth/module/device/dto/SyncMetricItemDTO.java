package com.aihealth.module.device.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * 真实蓝牙设备单条实测健康指标上报明细
 *
 * @param metricType     健康指标类型编码（如 HEART_RATE）
 * @param valuePrimary   主测量数值（如心率 bpm 数值）
 * @param valueSecondary 可选副测量数值（如双值指标的舒张压）
 * @param measuredAt     可选实际采样时间（格式 yyyy-MM-dd HH:mm:ss，为空时默认服务器当前时间）
 * @author xiaoqi
 * @date 2026-12-02
 */
public record SyncMetricItemDTO(
        @NotBlank(message = "上报指标类型不能为空")
        String metricType,

        @NotNull(message = "上报测量数值不能为空")
        @DecimalMin(value = "0.1", message = "上报测量数值必须大于 0")
        BigDecimal valuePrimary,

        BigDecimal valueSecondary,

        String measuredAt
) {
}
