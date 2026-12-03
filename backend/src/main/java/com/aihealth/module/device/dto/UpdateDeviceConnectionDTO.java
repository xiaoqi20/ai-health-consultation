package com.aihealth.module.device.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 更新已绑定设备连接状态的请求参数
 *
 * @param action            连接动作编码（CONNECT 连接 / DISCONNECT 断开）
 * @param permissionGranted 发起连接时蓝牙与健康数据权限是否已授权
 * @param simulateFailure   是否模拟连接失败状态
 * @param deviceSn          可选最新平台设备识别码（用于跨端重连时同步刷新设备标识）
 * @author xiaoqi
 * @date 2026-12-02
 */
public record UpdateDeviceConnectionDTO(
        @NotBlank(message = "请指定连接操作动作")
        String action,

        Boolean permissionGranted,

        Boolean simulateFailure,

        @Size(max = 64, message = "设备识别码长度不能超过 64 位")
        String deviceSn
) {

    /**
     * 兼容历史连接切换的三参构造方法
     *
     * @param action            连接动作编码
     * @param permissionGranted 是否已获得蓝牙权限
     * @param simulateFailure   是否模拟连接失败
     * @author xiaoqi
     * @date 2026-12-02
     */
    public UpdateDeviceConnectionDTO(String action, Boolean permissionGranted, Boolean simulateFailure) {
        this(action, permissionGranted, simulateFailure, null);
    }
}
