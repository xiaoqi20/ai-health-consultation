package com.aihealth.module.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 微信小程序快捷登录请求参数
 *
 * @param code         微信小程序登录临时凭证
 * @param agreedTerms  是否已主动勾选协议
 * @param termsVersion 勾选的协议版本号
 * @author xiaoqi
 * @date 2026-12-07
 */
@Schema(description = "微信小程序快捷登录请求参数")
public record WechatLoginDTO(
        @Schema(description = "微信小程序登录临时凭证 code", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "微信登录凭证不能为空")
        String code,
        @Schema(description = "是否已同意服务条款与隐私政策", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "请先阅读并同意服务条款与隐私政策")
        Boolean agreedTerms,
        @Schema(description = "同意的协议版本号", example = "v1.0", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "协议版本号不能为空")
        String termsVersion
) {
}
