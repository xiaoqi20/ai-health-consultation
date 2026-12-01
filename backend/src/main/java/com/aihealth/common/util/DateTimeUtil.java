package com.aihealth.common.util;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 日期时间格式化工具类（统一全项目的接口时间字符串格式）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
public final class DateTimeUtil {

    /** 标准日期时间格式：yyyy-MM-dd HH:mm:ss */
    private static final DateTimeFormatter STANDARD_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private DateTimeUtil() {
    }

    /**
     * 把 LocalDateTime 格式化为 yyyy-MM-dd HH:mm:ss 字符串，空值返回空字符串
     *
     * @param dateTime 日期时间对象
     * @return 格式化后的时间文本
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static String formatDateTime(LocalDateTime dateTime) {
        return dateTime == null ? "" : dateTime.format(STANDARD_FORMATTER);
    }
}
