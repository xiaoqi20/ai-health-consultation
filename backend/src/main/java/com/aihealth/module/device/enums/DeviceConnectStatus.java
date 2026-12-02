package com.aihealth.module.device.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import lombok.Getter;

/**
 * 用户绑定设备连接状态枚举
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Getter
public enum DeviceConnectStatus {

    /** 未连接 */
    DISCONNECTED("未连接"),
    /** 正在连接中 */
    CONNECTING("连接中"),
    /** 已连接 */
    CONNECTED("已连接"),
    /** 连接失败 */
    FAILED("连接失败");

    /** 状态中文显示名称 */
    private final String label;

    /**
     * 构造设备连接状态枚举项
     *
     * @param label 状态中文显示名称
     * @author xiaoqi
     * @date 2026-12-02
     */
    DeviceConnectStatus(String label) {
        this.label = label;
    }

    /**
     * 根据编码解析设备连接状态，不合法时抛出参数异常
     *
     * @param code 状态编码
     * @return 连接状态枚举
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static DeviceConnectStatus fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "设备连接状态不能为空");
        }
        for (DeviceConnectStatus item : values()) {
            if (item.name().equalsIgnoreCase(code.trim())) {
                return item;
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的设备连接状态：" + code);
    }

    /**
     * 根据状态编码安全返回中文说明
     *
     * @param code 状态编码
     * @return 状态中文说明
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static String resolveLabel(String code) {
        if (code == null || code.isBlank()) {
            return DISCONNECTED.label;
        }
        for (DeviceConnectStatus item : values()) {
            if (item.name().equalsIgnoreCase(code.trim())) {
                return item.label;
            }
        }
        return DISCONNECTED.label;
    }
}
