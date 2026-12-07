package com.aihealth.module.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * 已登录用户绑定微信账号请求参数
 *
 * @param code 微信小程序登录临时凭证
 * @author xiaoqi
 * @date 2026-12-07
 */
@Schema(description = "已登录账号绑定微信请求参数")
public record WechatBindDTO(
        @Schema(description = "微信小程序登录临时凭证 code", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "微信登录凭证不能为空")
        String code
) {
}
