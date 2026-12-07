package com.aihealth.module.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 忘记密码最后一步提交新密码的请求参数
 *
 * @param phone       11 位中国大陆手机号
 * @param resetTicket 短信核验通过后签发的一次性凭证
 * @param newPassword 新密码（8~20 位，同时包含字母与数字）
 * @author xiaoqi
 * @date 2026-12-07
 */
@Schema(description = "忘记密码-重置密码请求参数")
public record ResetPasswordDTO(
        @Schema(description = "11 位中国大陆手机号", example = "13800138000", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "手机号不能为空")
        @Pattern(regexp = "^1\\d{10}$", message = "请输入正确的 11 位手机号")
        String phone,
        @Schema(description = "一次性重置凭证", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "重置凭证不能为空")
        String resetTicket,
        @Schema(description = "新密码（8~20 位字母数字组合）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "新密码不能为空")
        String newPassword
) {
}
