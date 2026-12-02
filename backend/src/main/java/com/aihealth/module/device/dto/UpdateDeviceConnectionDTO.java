package com.aihealth.module.device.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 更新已绑定设备连接状态的请求参数
 *
 * @param action            连接动作编码（CONNECT 连接 / DISCONNECT 断开）
 * @param permissionGranted 发起连接时蓝牙与健康数据权限是否已授权
 * @param simulateFailure   是否模拟连接失败状态
 * @author xiaoqi
 * @date 2026-12-02
 */
public record UpdateDeviceConnectionDTO(
        @NotBlank(message = "请指定连接操作动作")
        String action,

        Boolean permissionGranted,

        Boolean simulateFailure
) {
}
