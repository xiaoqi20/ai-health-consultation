package com.aihealth.module.medication.enums;

import lombok.Getter;

/**
 * 用药提醒触发状态枚举
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Getter
public enum RemindSendStatus {

    PENDING("待触发"),
    SENT("已触发"),
    FAILED("发送失败"),
    SKIPPED("已跳过");

    private final String label;

    RemindSendStatus(String label) {
        this.label = label;
    }

    /**
     * 安全解析触发状态编码，未知值默认回退为待触发状态
     *
     * @param code 触发状态编码
     * @return 对应的触发状态枚举
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static RemindSendStatus fromCode(String code) {
        if (code == null || code.isBlank()) {
            return PENDING;
        }
        String normalized = code.trim().toUpperCase();
        for (RemindSendStatus item : values()) {
            if (item.name().equals(normalized)) {
                return item;
            }
        }
        return PENDING;
    }
}
