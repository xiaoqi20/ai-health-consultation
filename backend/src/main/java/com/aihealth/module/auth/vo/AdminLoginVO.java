package com.aihealth.module.auth.vo;

/**
 * 管理端登录成功后返回的令牌与管理员信息
 *
 * @param token     后续请求要带在请求头里的 JWT 令牌
 * @param expiresIn 令牌多少秒后过期
 * @param admin     当前登录管理员的基础信息
 * @author xiaoqi
 * @date 2026-12-04
 */
public record AdminLoginVO(String token, long expiresIn, AdminProfileVO admin) {
}
