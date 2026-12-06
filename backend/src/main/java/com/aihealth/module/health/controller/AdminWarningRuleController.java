package com.aihealth.module.health.controller;

import com.aihealth.common.result.PageVO;
import com.aihealth.common.result.Result;
import com.aihealth.module.health.dto.CreateWarningRuleDTO;
import com.aihealth.module.health.dto.UpdateWarningRuleDTO;
import com.aihealth.module.health.dto.UpdateWarningRuleStatusDTO;
import com.aihealth.module.health.service.AdminWarningRuleService;
import com.aihealth.module.health.vo.HealthWarningRuleVO;
import com.aihealth.security.SecurityUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端健康预警规则配置控制器（/api/admin/warning-rules/**）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Tag(name = "Admin-健康预警规则")
@RestController
@RequestMapping("/api/admin/warning-rules")
@RequiredArgsConstructor
public class AdminWarningRuleController {

    private final AdminWarningRuleService adminWarningRuleService;

    /**
     * 分页查询健康预警规则配置列表
     *
     * @param keyword    可选关键词
     * @param metricType 可选监测指标类型
     * @param riskLevel  可选风险级别
     * @param status     可选启停状态
     * @param pageNum    当前页码（默认 1）
     * @param pageSize   每页条数（默认 10）
     * @return 健康预警规则分页结果
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "分页查询健康预警规则", description = "需 ROLE_ADMIN 鉴权；支持关键词、指标类型、风险级别与状态筛选")
    @GetMapping
    public Result<PageVO<HealthWarningRuleVO>> pageRules(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "metricType", required = false) String metricType,
            @RequestParam(value = "riskLevel", required = false) String riskLevel,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize
    ) {
        return Result.ok(adminWarningRuleService.pageRules(
                keyword,
                metricType,
                riskLevel,
                status,
                pageNum,
                pageSize
        ));
    }

    /**
     * 新增健康预警规则
     *
     * @param dto 新增规则参数载荷
     * @return 新建后的健康预警规则视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "新增健康预警规则", description = "需 ROLE_ADMIN 鉴权；校验编码唯一性与指标阈值范围")
    @PostMapping
    public Result<HealthWarningRuleVO> createRule(@Valid @RequestBody CreateWarningRuleDTO dto) {
        Long adminId = SecurityUserContext.getCurrentUserId();
        return Result.ok(adminWarningRuleService.createRule(adminId, dto));
    }

    /**
     * 编辑指定健康预警规则
     *
     * @param id  规则主键 ID
     * @param dto 编辑规则参数载荷
     * @return 更新后的健康预警规则视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "编辑健康预警规则", description = "需 ROLE_ADMIN 鉴权；更新规则条件阈值与健康提示模板")
    @PutMapping("/{id}")
    public Result<HealthWarningRuleVO> updateRule(
            @PathVariable @Positive(message = "预警规则 ID 必须为正整数") Long id,
            @Valid @RequestBody UpdateWarningRuleDTO dto
    ) {
        Long adminId = SecurityUserContext.getCurrentUserId();
        return Result.ok(adminWarningRuleService.updateRule(adminId, id, dto));
    }

    /**
     * 切换健康预警规则启停状态
     *
     * @param id  规则主键 ID
     * @param dto 状态切换请求载荷
     * @return 更新后的健康预警规则视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "切换预警规则启停状态", description = "需 ROLE_ADMIN 鉴权；支持在 ENABLED 与 DISABLED 之间切换")
    @PutMapping("/{id}/status")
    public Result<HealthWarningRuleVO> updateStatus(
            @PathVariable @Positive(message = "预警规则 ID 必须为正整数") Long id,
            @Valid @RequestBody UpdateWarningRuleStatusDTO dto
    ) {
        Long adminId = SecurityUserContext.getCurrentUserId();
        return Result.ok(adminWarningRuleService.updateStatus(adminId, id, dto.getStatus()));
    }
}
