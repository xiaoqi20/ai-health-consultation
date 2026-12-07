package com.aihealth.module.auth.service;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;

/**
 * 患者端登录密码复杂度校验工具
 *
 * @author xiaoqi
 * @date 2026-12-07
 */
public final class PasswordValidator {

    /** 允许的密码最小长度 */
    public static final int MIN_LENGTH = 8;

    /** 允许的密码最大长度 */
    public static final int MAX_LENGTH = 20;

    private PasswordValidator() {
    }

    /**
     * 校验密码是否满足长度 8~20 位、不含空白字符且同时包含英文字母与数字的复杂度要求
     *
     * @param rawPassword 待校验的明文密码
     * @author xiaoqi
     * @date 2026-12-07
     */
    public static void validate(String rawPassword) {
        // 1、先校验非空与长度边界
        if (rawPassword == null || rawPassword.length() < MIN_LENGTH || rawPassword.length() > MAX_LENGTH) {
            throw new BusinessException(
                    ErrorCode.BAD_REQUEST,
                    "密码长度需为 8~20 位，且同时包含英文字母和数字，不能包含空格"
            );
        }

        // 2、遍历字符检查空白字符、英文字母与数字存在性
        boolean hasLetter = false;
        boolean hasDigit = false;
        for (int i = 0; i < rawPassword.length(); i++) {
            char ch = rawPassword.charAt(i);
            if (Character.isWhitespace(ch)) {
                throw new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        "密码长度需为 8~20 位，且同时包含英文字母和数字，不能包含空格"
                );
            }
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')) {
                hasLetter = true;
            } else if (ch >= '0' && ch <= '9') {
                hasDigit = true;
            }
        }
        if (!hasLetter || !hasDigit) {
            throw new BusinessException(
                    ErrorCode.BAD_REQUEST,
                    "密码长度需为 8~20 位，且同时包含英文字母和数字，不能包含空格"
            );
        }
    }
}
