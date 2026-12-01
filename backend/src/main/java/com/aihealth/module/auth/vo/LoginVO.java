package com.aihealth.module.auth.vo;

/**
 * 登录成功后返回给前端的令牌和用户信息
 *
 * @param token     后续请求要带在请求头里的 JWT 令牌
 * @param expiresIn 令牌多少秒后过期
 * @param isNewUser 是不是第一次登录并自动创建的新账号
 * @param user      当前用户的个人基础信息
 * @author xiaoqi
 * @date 2026-11-30
 */
public record LoginVO(String token, long expiresIn, boolean isNewUser, UserProfileVO user) {
}
