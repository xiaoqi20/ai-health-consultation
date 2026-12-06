package com.aihealth.security;

/**
 * 当前登录用户的基础信息（Token 解析成功后放进 Spring Security 里）
 *
 * @param userId   当前用户主键 ID
 * @param subject  账号展示标识（患者端是打码手机号，管理端是管理员用户名）
 * @param role     用户角色（比如 ROLE_USER 或 ROLE_ADMIN）
 * @param roleCode 管理端细分角色编码（例如 SUPER_ADMIN / CONTENT_ADMIN，患者端为 null）
 * @author xiaoqi
 * @date 2026-11-30
 */
public record LoginUser(Long userId, String subject, String role, String roleCode) {

    /**
     * 兼容无细分角色编码场景的三参构造器
     *
     * @param userId  当前用户主键 ID
     * @param subject 账号展示标识
     * @param role    用户角色
     * @author xiaoqi
     * @date 2026-12-06
     */
    public LoginUser(Long userId, String subject, String role) {
        this(userId, subject, role, null);
    }
}
