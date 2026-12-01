package com.aihealth.module.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 发送短信验证码的请求参数
 *
 * @param phone 11 位中国大陆手机号
 * @author xiaoqi
 * @date 2026-11-30
 */
@Schema(description = "发送短信验证码请求参数")
public record SendSmsDTO(
        @Schema(description = "11 位中国大陆手机号", example = "13800138000", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "手机号不能为空")
        @Pattern(regexp = "^1\\d{10}$", message = "请输入正确的 11 位手机号")
        String phone
) {
}
