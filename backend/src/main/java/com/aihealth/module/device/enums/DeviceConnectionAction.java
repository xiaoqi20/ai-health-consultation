package com.aihealth.module.device.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import lombok.Getter;

/**
 * 设备连接操作动作枚举
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Getter
public enum DeviceConnectionAction {

    /** 发起连接或重连 */
    CONNECT("连接"),
    /** 主动断开连接 */
    DISCONNECT("断开");

    /** 动作中文名称 */
    private final String label;

    /**
     * 构造连接操作动作枚举项
     *
     * @param label 动作中文名称
     * @author xiaoqi
     * @date 2026-12-02
     */
    DeviceConnectionAction(String label) {
        this.label = label;
    }

    /**
     * 按编码解析连接操作动作，不支持时抛出业务参数异常
     *
     * @param code 动作编码（CONNECT 或 DISCONNECT）
     * @return 连接动作枚举
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static DeviceConnectionAction fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请指定连接操作类型");
        }
        for (DeviceConnectionAction item : values()) {
            if (item.name().equalsIgnoreCase(code.trim())) {
                return item;
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的设备连接操作：" + code);
    }
}
