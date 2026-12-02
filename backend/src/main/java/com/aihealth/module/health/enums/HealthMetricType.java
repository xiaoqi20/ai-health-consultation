package com.aihealth.module.health.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import java.math.BigDecimal;
import lombok.Getter;

/**
 * 支持监测的健康指标类型（含计量单位与合理生理校验范围）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Getter
public enum HealthMetricType {

    BLOOD_PRESSURE("血压", "mmHg", true,
            new BigDecimal("50"), new BigDecimal("260"),
            new BigDecimal("30"), new BigDecimal("160")),
    HEART_RATE("心率", "次/分", false,
            new BigDecimal("30"), new BigDecimal("240"), null, null),
    BLOOD_GLUCOSE("血糖", "mmol/L", false,
            new BigDecimal("1.0"), new BigDecimal("35.0"), null, null),
    BLOOD_OXYGEN("血氧", "%", false,
            new BigDecimal("50"), new BigDecimal("100"), null, null);

    private final String label;
    private final String unit;
    private final boolean dualValue;
    private final BigDecimal minPrimary;
    private final BigDecimal maxPrimary;
    private final BigDecimal minSecondary;
    private final BigDecimal maxSecondary;

    HealthMetricType(
            String label,
            String unit,
            boolean dualValue,
            BigDecimal minPrimary,
            BigDecimal maxPrimary,
            BigDecimal minSecondary,
            BigDecimal maxSecondary
    ) {
        this.label = label;
        this.unit = unit;
        this.dualValue = dualValue;
        this.minPrimary = minPrimary;
        this.maxPrimary = maxPrimary;
        this.minSecondary = minSecondary;
        this.maxSecondary = maxSecondary;
    }

    /**
     * 按编码解析指标类型，不合法时抛出参数异常
     *
     * @param code 指标编码
     * @return 指标枚举
     */
    public static HealthMetricType fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "指标类型不能为空");
        }
        for (HealthMetricType item : values()) {
            if (item.name().equalsIgnoreCase(code.trim())) {
                return item;
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的健康指标类型：" + code);
    }
}
