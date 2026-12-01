package com.aihealth.module.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 手机号验证码登录的请求参数
 *
 * @param phone        11 位中国大陆手机号
 * @param code         6 位短信验证码
 * @param agreedTerms  用户是不是主动勾选了同意协议
 * @param termsVersion 当前同意的协议版本号
 * @author xiaoqi
 * @date 2026-11-30
 */
@Schema(description = "手机号短信验证码登录请求参数")
public record SmsLoginDTO(
        @Schema(description = "11 位中国大陆手机号", example = "13800138000", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "手机号不能为空")
        @Pattern(regexp = "^1\\d{10}$", message = "请输入正确的 11 位手机号")
        String phone,

        @Schema(description = "6 位短信验证码", example = "123456", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "验证码不能为空")
        @Pattern(regexp = "^\\d{6}$", message = "请输入 6 位数字验证码")
        String code,

        @Schema(description = "是否已阅读并同意服务条款、隐私政策及儿童信息保护政策", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "请先阅读并同意服务条款与隐私政策")
        Boolean agreedTerms,

        @Schema(description = "当前同意的协议版本号", example = "v1.0", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "协议版本号不能为空")
        @Size(max = 32, message = "协议版本号长度不能超过 32 个字符")
        String termsVersion
) {
}
