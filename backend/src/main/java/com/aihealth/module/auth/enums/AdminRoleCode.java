package com.aihealth.module.auth.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;

/**
 * 后台管理员角色编码枚举
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
public enum AdminRoleCode {

    /** 超级管理员 */
    SUPER_ADMIN,

    /** 内容运营管理员 */
    CONTENT_ADMIN;

    /**
     * 按编码解析并校验管理员角色枚举（不区分大小写）
     *
     * @param code 角色编码文本
     * @return 规范化管理员角色枚举
     * @author xiaoqi
     * @date 2026-12-06
     */
    public static AdminRoleCode fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "管理员角色编码不能为空");
        }
        String normalized = code.trim().toUpperCase();
        for (AdminRoleCode value : values()) {
            if (value.name().equals(normalized)) {
                return value;
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的管理员角色编码：" + code);
    }
}
