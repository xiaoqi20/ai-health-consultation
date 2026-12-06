package com.aihealth.module.auth.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;

/**
 * 后台管理员账号启停状态枚举
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
public enum AdminAccountStatus {

    /** 正常启用 */
    ACTIVE,

    /** 已禁用 */
    DISABLED;

    /**
     * 按编码解析并校验管理员账号状态枚举（不区分大小写）
     *
     * @param code 状态编码文本
     * @return 规范化管理员账号状态枚举
     * @author xiaoqi
     * @date 2026-12-06
     */
    public static AdminAccountStatus fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "管理员账号状态不能为空");
        }
        String normalized = code.trim().toUpperCase();
        for (AdminAccountStatus value : values()) {
            if (value.name().equals(normalized)) {
                return value;
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的管理员账号状态：" + code);
    }
}
