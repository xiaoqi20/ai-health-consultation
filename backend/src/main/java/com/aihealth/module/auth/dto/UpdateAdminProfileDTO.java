package com.aihealth.module.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 管理员修改本人基础资料请求参数
 *
 * @param realName 管理员真实姓名
 * @author xiaoqi
 * @date 2026-12-04
 */
public record UpdateAdminProfileDTO(
        @NotBlank(message = "管理员姓名不能为空")
        @Size(min = 2, max = 64, message = "管理员姓名长度为 2-64 个字符")
        String realName
) {
}
