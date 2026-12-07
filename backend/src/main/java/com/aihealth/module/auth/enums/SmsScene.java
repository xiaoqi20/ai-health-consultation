package com.aihealth.module.auth.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import java.util.Locale;

/**
 * 短信验证码业务场景枚举，用于防止不同业务环节的验证码被跨场景混用
 *
 * @author xiaoqi
 * @date 2026-12-07
 */
public enum SmsScene {

    /** 短信验证码登录 */
    LOGIN,

    /** 手机号注册账号 */
    REGISTER,

    /** 忘记密码找回重置 */
    RESET_PASSWORD,

    /** 已登录用户设置或修改密码 */
    CHANGE_PASSWORD,

    /** 微信首次登录绑定手机号 */
    WECHAT_BIND;

    /**
     * 解析客户端传入的场景字符串；未传入或为空白时默认返回登录场景
     *
     * @param raw 原始场景字符串
     * @return 解析后的短信场景枚举
     * @author xiaoqi
     * @date 2026-12-07
     */
    public static SmsScene fromNullable(String raw) {
        if (raw == null || raw.isBlank()) {
            return LOGIN;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (SmsScene value : values()) {
            if (value.name().equals(normalized)) {
                return value;
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的短信验证码场景");
    }
}
