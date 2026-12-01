package com.aihealth.common.util;

/**
 * 手机号打码工具类（防止把完整手机号直接返给前端或打印到日志里）
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
public final class PhoneMaskUtil {

    private PhoneMaskUtil() {
    }

    /**
     * 把手机号中间几位替换成星号（例如 13800138000 会变成 138****8000）
     *
     * @param phone 原始手机号
     * @return 打码后的手机号
     * @author xiaoqi
     * @date 2026-11-30
     */
    public static String mask(String phone) {
        // 1、空值直接返回空字符串
        if (phone == null || phone.isBlank()) {
            return "";
        }
        String trimmed = phone.trim();
        // 2、长度太短无法按标准格式截取时直接返回 ****
        if (trimmed.length() < 7) {
            return "****";
        }
        // 3、保留前 3 位和后 4 位，中间统一用 **** 遮盖
        return trimmed.substring(0, 3) + "****" + trimmed.substring(trimmed.length() - 4);
    }
}
