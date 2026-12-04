package com.aihealth.module.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 管理端账号密码登录入参
 *
 * @param username 管理员登录账号
 * @param password 管理员登录密码（明文只在本次请求内使用，绝不落库与记日志）
 * @author xiaoqi
 * @date 2026-12-04
 */
public record AdminLoginDTO(
        @NotBlank(message = "请输入管理员账号")
        @Size(max = 64, message = "管理员账号长度不能超过 64 个字符")
        String username,

        @NotBlank(message = "请输入登录密码")
        @Size(max = 64, message = "登录密码长度不能超过 64 个字符")
        String password
) {
}
