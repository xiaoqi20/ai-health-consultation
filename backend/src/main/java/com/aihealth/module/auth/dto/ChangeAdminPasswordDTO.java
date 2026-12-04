package com.aihealth.module.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 管理员修改本人登录密码请求参数
 *
 * @param oldPassword 当前登录密码
 * @param newPassword 新登录密码
 * @author xiaoqi
 * @date 2026-12-04
 */
public record ChangeAdminPasswordDTO(
        @NotBlank(message = "原密码不能为空")
        @Size(min = 6, max = 64, message = "原密码长度为 6-64 个字符")
        String oldPassword,

        @NotBlank(message = "新密码不能为空")
        @Size(min = 6, max = 64, message = "新密码长度为 6-64 个字符")
        String newPassword
) {
}
