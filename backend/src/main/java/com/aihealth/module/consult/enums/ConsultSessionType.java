package com.aihealth.module.consult.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;

/**
 * AI 问诊会话模式枚举
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
public enum ConsultSessionType {

    GENERAL_QA,
    SYMPTOM_ANALYSIS,
    RECORD_ANALYSIS;

    /**
     * 解析会话类型；未传时默认返回 GENERAL_QA，传非法值时抛参数异常
     *
     * @param raw 原始类型字符串
     * @return 标准化枚举值
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static ConsultSessionType resolveOrDefault(String raw) {
        if (raw == null || raw.isBlank()) {
            return GENERAL_QA;
        }
        String normalized = raw.trim().toUpperCase();
        for (ConsultSessionType value : values()) {
            if (value.name().equals(normalized)) {
                return value;
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的问诊会话类型：" + raw);
    }
}
