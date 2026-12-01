package com.aihealth.module.auth.controller;

import com.aihealth.common.result.Result;
import com.aihealth.module.auth.dto.UpdateUserProfileDTO;
import com.aihealth.module.auth.service.UserService;
import com.aihealth.module.auth.vo.UserProfileVO;
import com.aihealth.security.SecurityUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 患者端当前用户信息接口控制器（/api/app/user/**）
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Tag(name = "02. 患者端-个人中心与设置")
@RestController
@RequestMapping("/api/app/user")
public class AppUserController {

    private final UserService userService;

    public AppUserController(UserService userService) {
        this.userService = userService;
    }

    /**
     * 获取当前登录用户的个人资料（userId 从 Token 里取，不能让前端传）
     *
     * @return 个人资料视图
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Operation(summary = "获取当前用户信息", description = "需 ROLE_USER 鉴权；返回脱敏手机号、昵称、头像及积分余额")
    @GetMapping("/me")
    public Result<UserProfileVO> getCurrentUser() {
        return Result.ok(userService.getCurrentUserProfile(SecurityUserContext.getCurrentUserId()));
    }

    /**
     * 修改当前登录用户的昵称或头像地址
     *
     * @param dto 修改入参
     * @return 修改后的最新个人资料
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Operation(summary = "更新头像或昵称", description = "需 ROLE_USER 鉴权；至少传递 nickname 或 avatarUrl 之一")
    @PutMapping("/me")
    public Result<UserProfileVO> updateCurrentUser(@Valid @RequestBody UpdateUserProfileDTO dto) {
        return Result.ok(userService.updateCurrentUserProfile(SecurityUserContext.getCurrentUserId(), dto));
    }

    /**
     * 上传当前登录用户的新头像到阿里云 OSS 并保存头像地址
     *
     * @param file 上传的头像图片文件
     * @return 更新头像后的最新个人资料
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "上传并更新用户头像", description = "需 ROLE_USER 鉴权；支持 JPG/PNG/WEBP，单文件不超过 5MB，上传至阿里云 OSS 后自动更新头像")
    @PostMapping(value = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<UserProfileVO> uploadAvatar(@RequestPart("file") MultipartFile file) {
        return Result.ok(userService.uploadCurrentUserAvatar(SecurityUserContext.getCurrentUserId(), file));
    }
}
