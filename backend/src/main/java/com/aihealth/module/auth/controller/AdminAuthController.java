package com.aihealth.module.auth.controller;

import com.aihealth.common.result.Result;
import com.aihealth.module.auth.dto.AdminLoginDTO;
import com.aihealth.module.auth.dto.ChangeAdminPasswordDTO;
import com.aihealth.module.auth.dto.UpdateAdminProfileDTO;
import com.aihealth.module.auth.service.AdminAuthService;
import com.aihealth.module.auth.vo.AdminLoginVO;
import com.aihealth.module.auth.vo.AdminProfileVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端登录、退出与当前管理员信息接口控制器（/api/admin/auth/**）
 *
 * @author xiaoqi
 * @date 2026-12-04
 */
@Tag(name = "Admin-管理端登录与工作台")
@RestController
@RequestMapping("/api/admin/auth")
public class AdminAuthController {

    private final AdminAuthService adminAuthService;

    public AdminAuthController(AdminAuthService adminAuthService) {
        this.adminAuthService = adminAuthService;
    }

    /**
     * 管理员账号密码登录
     *
     * @param dto 管理员登录请求体
     * @return 管理端 JWT 令牌与管理员信息
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Operation(summary = "管理员账号密码登录", description = "白名单接口；校验账号密码与启用状态，返回带 ROLE_ADMIN 与角色编码的 JWT")
    @PostMapping("/login")
    public Result<AdminLoginVO> login(@Valid @RequestBody AdminLoginDTO dto) {
        return Result.ok(adminAuthService.login(dto));
    }

    /**
     * 退出当前管理员账号
     *
     * @param request HTTP 请求对象（用来取 Authorization 请求头）
     * @return 空成功响应
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Operation(summary = "管理员退出登录", description = "需携带有效 Bearer JWT；注销后当前令牌立即加入黑名单失效")
    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request) {
        adminAuthService.logout(request.getHeader(HttpHeaders.AUTHORIZATION));
        return Result.ok();
    }

    /**
     * 获取当前登录管理员的信息
     *
     * @return 当前管理员基础信息
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Operation(summary = "获取当前管理员信息", description = "需携带有效 Bearer JWT；返回管理员账号、姓名、角色编码与最近登录时间")
    @GetMapping("/me")
    public Result<AdminProfileVO> me() {
        return Result.ok(adminAuthService.getCurrentAdmin());
    }

    /**
     * 修改当前登录管理员的基础资料
     *
     * @param dto 资料修改入参
     * @return 更新后的管理员信息
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Operation(summary = "修改个人资料", description = "需携带有效 Bearer JWT；仅允许修改当前登录管理员自己的姓名")
    @PutMapping("/profile")
    public Result<AdminProfileVO> updateProfile(@Valid @RequestBody UpdateAdminProfileDTO dto) {
        return Result.ok(adminAuthService.updateProfile(dto));
    }

    /**
     * 修改当前登录管理员的登录密码
     *
     * @param dto     原密码与新密码入参
     * @param request HTTP 请求对象（用来拉黑当前令牌）
     * @return 空成功响应
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Operation(summary = "修改本人登录密码", description = "需携带有效 Bearer JWT；校验原密码后更新 BCrypt 密码并失效当前令牌")
    @PutMapping("/password")
    public Result<Void> changePassword(
            @Valid @RequestBody ChangeAdminPasswordDTO dto,
            HttpServletRequest request
    ) {
        adminAuthService.changePassword(dto, request.getHeader(HttpHeaders.AUTHORIZATION));
        return Result.ok();
    }
}
