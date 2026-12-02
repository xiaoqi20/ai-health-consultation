package com.aihealth.module.health.enums;

import lombok.Getter;

/**
 * 健康指标数据来源分类
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Getter
public enum MetricSourceType {

    DEVICE_SYNC("设备同步"),
    MANUAL("手动录入"),
    SIMULATED("模拟设备");

    private final String label;

    MetricSourceType(String label) {
        this.label = label;
    }

    /**
     * 按来源编码转换为中文显示名称
     *
     * @param code 来源编码
     * @return 中文标签
     */
    public static String resolveLabel(String code) {
        if (code == null || code.isBlank()) {
            return "";
        }
        for (MetricSourceType item : values()) {
            if (item.name().equalsIgnoreCase(code.trim())) {
                return item.label;
            }
        }
        return "其他来源";
    }
}
