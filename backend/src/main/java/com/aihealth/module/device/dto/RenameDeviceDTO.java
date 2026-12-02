package com.aihealth.module.device.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 重命名已绑定设备的请求参数
 *
 * @param aliasName 新的设备显示名称
 * @author xiaoqi
 * @date 2026-12-02
 */
public record RenameDeviceDTO(
        @NotBlank(message = "设备名称不能为空")
        @Size(max = 30, message = "设备名称不能超过 30 个字符")
        String aliasName
) {
}
