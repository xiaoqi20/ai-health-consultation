package com.aihealth.module.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 忘记密码第一步核验短信验证码请求参数
 *
 * @param phone 11 位中国大陆手机号
 * @param code  6 位短信验证码
 * @author xiaoqi
 * @date 2026-12-07
 */
@Schema(description = "忘记密码-校验短信验证码请求参数")
public record VerifyResetPasswordDTO(
        @Schema(description = "11 位中国大陆手机号", example = "13800138000", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "手机号不能为空")
        @Pattern(regexp = "^1\\d{10}$", message = "请输入正确的 11 位手机号")
        String phone,
        @Schema(description = "6 位短信验证码", example = "123456", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "验证码不能为空")
        @Pattern(regexp = "^\\d{6}$", message = "请输入 6 位数字验证码")
        String code
) {
}
