package com.aihealth.module.medication.enums;

import lombok.Getter;

/**
 * 微信订阅消息授权状态枚举
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Getter
public enum WxSubscribeStatus {

    NOT_ASKED("未授权"),
    ACCEPTED("已授权"),
    REJECTED("已拒绝"),
    UNAVAILABLE("暂不可用");

    private final String label;

    WxSubscribeStatus(String label) {
        this.label = label;
    }

    /**
     * 安全解析订阅授权状态编码，非法时返回空
     *
     * @param code 微信订阅授权状态编码
     * @return 对应的授权枚举，未匹配时返回 null
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static WxSubscribeStatus fromCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String normalized = code.trim().toUpperCase();
        for (WxSubscribeStatus item : values()) {
            if (item.name().equals(normalized)) {
                return item;
            }
        }
        return null;
    }
}
