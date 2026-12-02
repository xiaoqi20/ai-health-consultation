package com.aihealth.module.device.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 绑定并尝试连接兼容智能监测设备的请求参数
 *
 * @param catalogId         目标兼容设备目录主键
 * @param aliasName         可选自定义设备显示名称（不传默认使用设备型号名）
 * @param deviceSn          可选设备序列号或蓝牙识别码（不传时生成模拟识别码）
 * @param permissionGranted 系统蓝牙与健康数据权限是否已获用户授权
 * @param simulateFailure   是否模拟蓝牙连接失败（默认不失败，用于异常回退验证）
 * @author xiaoqi
 * @date 2026-12-02
 */
public record BindDeviceDTO(
        @NotNull(message = "请选择要连接的设备型号")
        Long catalogId,

        @Size(max = 30, message = "设备名称不能超过 30 个字符")
        String aliasName,

        @Size(max = 64, message = "设备识别码长度不能超过 64 位")
        String deviceSn,

        @NotNull(message = "请先确认蓝牙连接权限状态")
        Boolean permissionGranted,

        Boolean simulateFailure
) {
}
