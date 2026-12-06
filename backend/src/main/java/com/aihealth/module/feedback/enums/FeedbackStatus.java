package com.aihealth.module.feedback.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;

/**
 * 用户意见反馈处理状态枚举
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
public enum FeedbackStatus {

    /** 待处理 */
    PENDING,

    /** 处理中 */
    PROCESSING,

    /** 已处理 */
    RESOLVED;

    /**
     * 按编码解析并校验反馈状态枚举（不区分大小写）
     *
     * @param code 状态编码文本
     * @return 规范化反馈状态枚举
     * @author xiaoqi
     * @date 2026-12-06
     */
    public static FeedbackStatus fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "反馈处理状态不能为空");
        }
        String normalized = code.trim().toUpperCase();
        for (FeedbackStatus value : values()) {
            if (value.name().equals(normalized)) {
                return value;
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的反馈处理状态：" + code);
    }

    /**
     * 校验管理员处理工单时的目标状态（仅允许转为处理中或已处理）
     *
     * @param code 目标状态编码文本
     * @return 目标反馈状态枚举
     * @author xiaoqi
     * @date 2026-12-06
     */
    public static FeedbackStatus fromHandleCode(String code) {
        FeedbackStatus parsed = fromCode(code);
        if (parsed == PENDING) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "工单处理目标状态仅支持 PROCESSING 或 RESOLVED");
        }
        return parsed;
    }
}
