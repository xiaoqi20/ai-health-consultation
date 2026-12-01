package com.aihealth.module.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/**
 * 修改当前用户昵称或头像的请求参数
 *
 * @param nickname  新昵称（选填，1 到 32 个字）
 * @param avatarUrl 新头像地址（选填，不超过 255 个字符）
 * @author xiaoqi
 * @date 2026-11-30
 */
@Schema(description = "更新个人昵称或头像请求参数")
public record UpdateUserProfileDTO(
        @Schema(description = "新昵称（1~32 个字符）", example = "健康用户小李")
        @Size(min = 1, max = 32, message = "昵称长度需在 1~32 个字符之间")
        String nickname,

        @Schema(description = "新头像地址（不超过 255 个字符）", example = "https://example.com/avatar.png")
        @Size(max = 255, message = "头像地址长度不能超过 255 个字符")
        String avatarUrl
) {
}
