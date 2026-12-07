package com.aihealth.module.auth.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 忘记密码校验验证码通过后签发的短时重置凭证响应
 *
 * @param resetTicket 一次性重置凭证（5 分钟有效）
 * @param expiresIn   凭证有效时长（秒）
 * @author xiaoqi
 * @date 2026-12-07
 */
@Schema(description = "忘记密码核验响应")
public record VerifyResetPasswordVO(
        String resetTicket,
        int expiresIn
) {
}
