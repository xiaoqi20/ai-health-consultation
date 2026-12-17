package com.aihealth.module.consult.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 停止生成问诊回答请求参数
 *
 * @param clientRequestId 客户端本次提问唯一标识
 * @author xiaoqi
 * @date 2026-12-16
 */
public record ConsultCancelDTO(
        @NotBlank(message = "缺少请求标识")
        @Size(max = 48, message = "请求标识长度不能超过 48 个字符")
        @Pattern(regexp = "^[A-Za-z0-9_-]{8,48}$", message = "请求标识格式不正确")
        String clientRequestId
) {
}
