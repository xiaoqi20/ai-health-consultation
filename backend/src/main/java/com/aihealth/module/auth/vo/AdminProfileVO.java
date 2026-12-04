package com.aihealth.module.auth.vo;

import java.time.LocalDateTime;

/**
 * 管理端当前登录管理员的基础信息
 *
 * @param adminId     管理员主键 ID
 * @param username    后台登录账号
 * @param realName    管理员真实姓名
 * @param roleCode    管理员角色编码（SUPER_ADMIN / CONTENT_ADMIN）
 * @param status      账号状态（ACTIVE / DISABLED）
 * @param lastLoginAt 最近一次登录时间
 * @author xiaoqi
 * @date 2026-12-04
 */
public record AdminProfileVO(
        Long adminId,
        String username,
        String realName,
        String roleCode,
        String status,
        LocalDateTime lastLoginAt
) {
}
