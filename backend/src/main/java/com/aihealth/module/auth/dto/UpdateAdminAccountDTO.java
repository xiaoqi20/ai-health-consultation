package com.aihealth.module.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 超级管理员编辑后台管理员姓名、角色与状态请求参数
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Data
public class UpdateAdminAccountDTO {

    /** 管理员真实姓名 */
    @NotBlank(message = "管理员姓名不能为空")
    @Size(max = 64, message = "管理员姓名最多 64 个字符")
    private String realName;

    /** 角色编码（SUPER_ADMIN / CONTENT_ADMIN） */
    @NotBlank(message = "管理员角色不能为空")
    private String roleCode;

    /** 账号状态（ACTIVE / DISABLED） */
    @NotBlank(message = "账号状态不能为空")
    private String status;
}
