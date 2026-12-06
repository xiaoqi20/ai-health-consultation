package com.aihealth.module.auth.controller;

import com.aihealth.common.result.PageVO;
import com.aihealth.common.result.Result;
import com.aihealth.module.auth.dto.CreateAdminAccountDTO;
import com.aihealth.module.auth.dto.ResetAdminPasswordDTO;
import com.aihealth.module.auth.dto.UpdateAdminAccountDTO;
import com.aihealth.module.auth.service.AdminAccountService;
import com.aihealth.module.auth.vo.AdminAccountVO;
import com.aihealth.security.SecurityUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端后台账号运营控制器（/api/admin/accounts/**，仅超级管理员可访问）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Tag(name = "Admin-管理员账号管理")
@Validated
@RestController
@RequestMapping("/api/admin/accounts")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@RequiredArgsConstructor
public class AdminAccountController {

    private final AdminAccountService adminAccountService;

    /**
     * 分页查询后台管理员账号列表
     *
     * @param keyword  可选关键词（登录账号或真实姓名）
     * @param roleCode 可选角色编码（SUPER_ADMIN / CONTENT_ADMIN）
     * @param status   可选账号状态（ACTIVE / DISABLED）
     * @param pageNum  页码（默认 1）
     * @param pageSize 每页条数（默认 10）
     * @return 管理员账号分页视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "分页查询管理员账号", description = "需 SUPER_ADMIN 权限；支持关键词、角色与账号状态筛选")
    @GetMapping
    public Result<PageVO<AdminAccountVO>> pageAccounts(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "roleCode", required = false) String roleCode,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize
    ) {
        Long currentAdminId = SecurityUserContext.getCurrentUserId();
        return Result.ok(adminAccountService.pageAccounts(currentAdminId, keyword, roleCode, status, pageNum, pageSize));
    }

    /**
     * 新增后台管理员账号
     *
     * @param dto 新增管理员请求载荷
     * @return 新建后的管理员账号视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "新增管理员账号", description = "需 SUPER_ADMIN 权限；创建启用/停用的后台管理员账号")
    @PostMapping
    public Result<AdminAccountVO> createAccount(@Valid @RequestBody CreateAdminAccountDTO dto) {
        Long currentAdminId = SecurityUserContext.getCurrentUserId();
        return Result.ok(adminAccountService.createAccount(currentAdminId, dto));
    }

    /**
     * 修改指定管理员的姓名、角色与启停状态
     *
     * @param id  目标管理员主键 ID
     * @param dto 修改请求载荷
     * @return 更新后的管理员账号视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "修改管理员姓名角色状态", description = "需 SUPER_ADMIN 权限；禁止禁用或降级自身，并保留至少 1 名活跃超管")
    @PutMapping("/{id}")
    public Result<AdminAccountVO> updateAccount(
            @PathVariable @Positive(message = "管理员 ID 必须为正整数") Long id,
            @Valid @RequestBody UpdateAdminAccountDTO dto
    ) {
        Long currentAdminId = SecurityUserContext.getCurrentUserId();
        return Result.ok(adminAccountService.updateAccount(currentAdminId, id, dto));
    }

    /**
     * 重置指定管理员登录密码
     *
     * @param id  目标管理员主键 ID
     * @param dto 新密码请求载荷
     * @return 空成功响应
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "重置管理员密码", description = "需 SUPER_ADMIN 权限；由超级管理员直接重置指定账号登录密码")
    @PutMapping("/{id}/password")
    public Result<Void> resetPassword(
            @PathVariable @Positive(message = "管理员 ID 必须为正整数") Long id,
            @Valid @RequestBody ResetAdminPasswordDTO dto
    ) {
        Long currentAdminId = SecurityUserContext.getCurrentUserId();
        adminAccountService.resetPassword(currentAdminId, id, dto);
        return Result.ok();
    }
}
