package com.aihealth.module.expert.enums;

import lombok.Getter;

/**
 * 在线专家列表排序方式枚举
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Getter
public enum ExpertSortType {

    /** 综合排序（默认按评分与问诊量综合权重排序） */
    COMPREHENSIVE("综合排序"),

    /** 按累计问诊量从高到低排序 */
    CONSULT_COUNT("问诊量"),

    /** 按综合评分从高到低排序 */
    RATING("评分从高到低");

    /** 展示用中文名称 */
    private final String label;

    ExpertSortType(String label) {
        this.label = label;
    }

    /**
     * 按前端传入的排序编码或标签解析排序枚举，非法或空值时兜底返回综合排序
     *
     * @param rawCode 前端传入的排序编码或中文标签
     * @return 对应的排序枚举值
     * @author xiaoqi
     * @date 2026-12-03
     */
    public static ExpertSortType fromCode(String rawCode) {
        if (rawCode == null || rawCode.trim().isEmpty()) {
            return COMPREHENSIVE;
        }
        String normalized = rawCode.trim();
        for (ExpertSortType type : values()) {
            if (type.name().equalsIgnoreCase(normalized) || type.label.equals(normalized)) {
                return type;
            }
        }
        return COMPREHENSIVE;
    }
}
