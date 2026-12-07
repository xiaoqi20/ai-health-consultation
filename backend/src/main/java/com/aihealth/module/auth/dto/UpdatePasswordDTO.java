package com.aihealth.module.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * 已登录患者设置或修改登录密码请求参数
 *
 * @param mode        修改方式（SET_BY_SMS：首次设密；CHANGE_BY_OLD：原密码改密；CHANGE_BY_SMS：短信验证码改密）
 * @param oldPassword 原密码（当 mode 为 CHANGE_BY_OLD 时必填）
 * @param smsCode     6 位短信验证码（当 mode 为 SET_BY_SMS 或 CHANGE_BY_SMS 时必填）
 * @param newPassword 新密码（8~20 位，同时包含字母与数字）
 * @author xiaoqi
 * @date 2026-12-07
 */
@Schema(description = "设置或修改登录密码请求参数")
public record UpdatePasswordDTO(
        @Schema(description = "验证方式：SET_BY_SMS / CHANGE_BY_OLD / CHANGE_BY_SMS", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请选择密码验证方式")
        String mode,
        @Schema(description = "原登录密码（原密码验证模式必填）")
        String oldPassword,
        @Schema(description = "6 位短信验证码（短信验证模式必填）")
        String smsCode,
        @Schema(description = "新登录密码（8~20 位字母数字组合）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入新密码")
        String newPassword
) {
}
