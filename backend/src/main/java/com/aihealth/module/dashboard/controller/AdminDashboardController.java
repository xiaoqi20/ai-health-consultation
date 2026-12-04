package com.aihealth.module.dashboard.controller;

import com.aihealth.common.result.Result;
import com.aihealth.module.dashboard.service.DashboardService;
import com.aihealth.module.dashboard.vo.DashboardOverviewVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端工作台概览接口控制器（/api/admin/dashboard/**）
 *
 * @author xiaoqi
 * @date 2026-12-04
 */
@Tag(name = "Admin-管理端登录与工作台")
@RestController
@RequestMapping("/api/admin/dashboard")
public class AdminDashboardController {

    private final DashboardService dashboardService;

    public AdminDashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    /**
     * 获取工作台汇总统计
     *
     * @return 工作台概览统计结果
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Operation(summary = "获取工作台概览统计", description = "需携带有效 Bearer JWT；返回用户、问诊、反馈、知识库、专家、医院与预警规则数量")
    @GetMapping("/overview")
    public Result<DashboardOverviewVO> overview() {
        return Result.ok(dashboardService.getOverview());
    }
}
