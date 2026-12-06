package com.aihealth.module.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 超级管理员重置管理员登录密码请求参数
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Data
public class ResetAdminPasswordDTO {

    /** 新登录密码 */
    @NotBlank(message = "新密码不能为空")
    @Size(min = 6, max = 32, message = "新密码长度需在 6 至 32 位之间")
    private String newPassword;
}
