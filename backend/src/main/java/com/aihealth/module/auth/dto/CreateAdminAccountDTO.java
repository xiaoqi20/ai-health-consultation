package com.aihealth.module.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 超级管理员新增后台管理员账号请求参数
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Data
public class CreateAdminAccountDTO {

    /** 登录账号（唯一） */
    @NotBlank(message = "登录账号不能为空")
    @Pattern(regexp = "^[a-zA-Z0-9_]{3,32}$", message = "登录账号需为 3 至 32 位字母、数字或下划线")
    private String username;

    /** 初始登录密码 */
    @NotBlank(message = "初始密码不能为空")
    @Size(min = 6, max = 32, message = "初始密码长度需在 6 至 32 位之间")
    private String password;

    /** 管理员真实姓名 */
    @NotBlank(message = "管理员姓名不能为空")
    @Size(max = 64, message = "管理员姓名最多 64 个字符")
    private String realName;

    /** 角色编码（SUPER_ADMIN / CONTENT_ADMIN） */
    @NotBlank(message = "管理员角色不能为空")
    private String roleCode;

    /** 初始账号状态（ACTIVE / DISABLED，缺省为 ACTIVE） */
    private String status;
}
