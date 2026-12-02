package com.aihealth.module.medication.enums;

import lombok.Getter;

/**
 * 服用频率类型枚举
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Getter
public enum MedicationFreqType {

    DAILY("每天"),
    WEEKLY("每周"),
    MONTHLY("每月"),
    CUSTOM("自定义");

    private final String label;

    MedicationFreqType(String label) {
        this.label = label;
    }

    /**
     * 安全解析频率类型编码，非法时返回空
     *
     * @param code 服用频率编码
     * @return 对应的频率枚举，未匹配时返回 null
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static MedicationFreqType fromCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String normalized = code.trim().toUpperCase();
        for (MedicationFreqType item : values()) {
            if (item.name().equals(normalized)) {
                return item;
            }
        }
        return null;
    }
}
