package com.aihealth.security;

/**
 * 当前登录用户的基础信息（Token 解析成功后放进 Spring Security 里）
 *
 * @param userId  当前用户主键 ID
 * @param subject 账号展示标识（患者端是打码手机号，管理端是管理员用户名）
 * @param role    用户角色（比如 ROLE_USER 或 ROLE_ADMIN）
 * @author xiaoqi
 * @date 2026-11-30
 */
public record LoginUser(Long userId, String subject, String role) {
}
