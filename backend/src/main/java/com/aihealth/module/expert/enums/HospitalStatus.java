package com.aihealth.module.expert.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;

/**
 * 附近医院启停状态枚举
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
public enum HospitalStatus {

    /** 已启用 */
    ENABLED,

    /** 已停用 */
    DISABLED;

    /**
     * 按编码解析并校验医院启停状态枚举（不区分大小写）
     *
     * @param code 状态编码文本
     * @return 规范化医院启停状态枚举
     * @author xiaoqi
     * @date 2026-12-06
     */
    public static HospitalStatus fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "医院启停状态不能为空");
        }
        String normalized = code.trim().toUpperCase();
        for (HospitalStatus value : values()) {
            if (value.name().equals(normalized)) {
                return value;
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的医院启停状态：" + code);
    }
}
