package com.aihealth.module.health.enums;

import lombok.Getter;

/**
 * 预警风险等级及中文标签
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Getter
public enum WarningRiskLevel {

    HIGH("高风险", 3),
    MEDIUM("中度风险", 2),
    LOW("轻度关注", 1);

    private final String label;
    private final int priority;

    WarningRiskLevel(String label, int priority) {
        this.label = label;
        this.priority = priority;
    }

    /**
     * 按编码获取风险等级枚举，未知编码回退为轻度关注
     *
     * @param code 风险等级编码
     * @return 风险等级枚举
     */
    public static WarningRiskLevel fromCode(String code) {
        if (code == null || code.isBlank()) {
            return LOW;
        }
        for (WarningRiskLevel item : values()) {
            if (item.name().equalsIgnoreCase(code.trim())) {
                return item;
            }
        }
        return LOW;
    }
}
