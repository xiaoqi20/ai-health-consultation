package com.aihealth.module.medication.enums;

import lombok.Getter;

/**
 * 自定义服药周期单位枚举
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Getter
public enum MedicationFreqUnit {

    DAY("天"),
    WEEK("周"),
    MONTH("月");

    private final String label;

    MedicationFreqUnit(String label) {
        this.label = label;
    }

    /**
     * 安全解析周期单位编码，非法时返回空
     *
     * @param code 周期单位编码
     * @return 对应的单位枚举，未匹配时返回 null
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static MedicationFreqUnit fromCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String normalized = code.trim().toUpperCase();
        for (MedicationFreqUnit item : values()) {
            if (item.name().equals(normalized)) {
                return item;
            }
        }
        return null;
    }
}
