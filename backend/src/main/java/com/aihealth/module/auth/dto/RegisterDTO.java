package com.aihealth.module.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * 手机号注册并设置登录密码的请求参数
 *
 * @param phone        11 位中国大陆手机号
 * @param code         6 位短信验证码
 * @param password     登录密码（8~20 位，同时包含英文字母与数字）
 * @param agreedTerms  是否已主动勾选协议
 * @param termsVersion 勾选的协议版本号
 * @author xiaoqi
 * @date 2026-12-07
 */
@Schema(description = "手机号注册请求参数")
public record RegisterDTO(
        @Schema(description = "11 位中国大陆手机号", example = "13800138000", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "手机号不能为空")
        @Pattern(regexp = "^1\\d{10}$", message = "请输入正确的 11 位手机号")
        String phone,
        @Schema(description = "6 位短信验证码", example = "123456", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "验证码不能为空")
        @Pattern(regexp = "^\\d{6}$", message = "请输入 6 位数字验证码")
        String code,
        @Schema(description = "登录密码（8~20 位字母数字组合）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请设置登录密码")
        String password,
        @Schema(description = "是否已同意服务条款与隐私政策", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "请先阅读并同意服务条款与隐私政策")
        Boolean agreedTerms,
        @Schema(description = "同意的协议版本号", example = "v1.0", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "协议版本号不能为空")
        String termsVersion
) {
}
