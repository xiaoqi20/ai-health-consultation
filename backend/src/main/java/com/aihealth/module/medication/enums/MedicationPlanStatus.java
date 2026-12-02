package com.aihealth.module.medication.enums;

import lombok.Getter;

/**
 * 用药计划状态枚举
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Getter
public enum MedicationPlanStatus {

    ACTIVE("当前用药"),
    EXPIRED("已过期"),
    STOPPED("已停用");

    private final String label;

    MedicationPlanStatus(String label) {
        this.label = label;
    }

    /**
     * 安全解析用药状态编码，非法时返回空
     *
     * @param code 用药状态编码
     * @return 对应的状态枚举，未匹配时返回 null
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static MedicationPlanStatus fromCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String normalized = code.trim().toUpperCase();
        for (MedicationPlanStatus item : values()) {
            if (item.name().equals(normalized)) {
                return item;
            }
        }
        return null;
    }
}
