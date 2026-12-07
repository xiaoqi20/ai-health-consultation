package com.aihealth.module.auth.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 微信小程序快捷登录响应：已绑定账号直接返回登录结果，首次登录未绑定账号返回一次性 bindTicket 引导绑定手机号
 *
 * @param needBindPhone 是否需要首次绑定手机号
 * @param bindTicket    一次性绑定凭证（仅当 needBindPhone 为 true 时返回）
 * @param loginData     直接登录成功后的令牌与用户信息（仅当 needBindPhone 为 false 时返回）
 * @author xiaoqi
 * @date 2026-12-07
 */
@Schema(description = "微信小程序快捷登录响应")
public record WechatLoginVO(
        boolean needBindPhone,
        String bindTicket,
        LoginVO loginData
) {
}
