package com.aihealth.module.health.controller;

import com.aihealth.common.result.PageVO;
import com.aihealth.common.result.Result;
import com.aihealth.module.health.dto.CreateHealthMetricDTO;
import com.aihealth.module.health.service.HealthDataService;
import com.aihealth.module.health.vo.CreateHealthMetricResultVO;
import com.aihealth.module.health.vo.HealthTrendVO;
import com.aihealth.module.health.vo.HealthWarningDetailVO;
import com.aihealth.module.health.vo.HealthWarningVO;
import com.aihealth.module.health.vo.RealtimeHealthVO;
import com.aihealth.security.SecurityUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 患者端健康数据、趋势分析与预警控制层（仅操作当前登录用户本人数据）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Tag(name = "App-健康数据与预警")
@RestController
@RequestMapping("/api/app/health")
@RequiredArgsConstructor
public class AppHealthController {

    private final HealthDataService healthDataService;

    /**
     * 获取当前用户的实时健康指标概览
     */
    @Operation(summary = "获取实时健康数据概览")
    @GetMapping("/realtime")
    public Result<RealtimeHealthVO> getRealtimeHealth() {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(healthDataService.getRealtimeHealth(currentUserId));
    }

    /**
     * 录入一条健康指标测量记录并触发预警规则评估
     */
    @Operation(summary = "录入健康指标测量记录")
    @PostMapping("/records")
    public Result<CreateHealthMetricResultVO> createMetricRecord(@Valid @RequestBody CreateHealthMetricDTO dto) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(healthDataService.createMetricRecord(currentUserId, dto));
    }

    /**
     * 查询指定指标的变化趋势数据
     */
    @Operation(summary = "查询健康指标趋势图")
    @GetMapping("/trends")
    public Result<HealthTrendVO> getTrend(
            @RequestParam(defaultValue = "BLOOD_PRESSURE") String metricType,
            @RequestParam(defaultValue = "30") int days
    ) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(healthDataService.getTrend(currentUserId, metricType, days));
    }

    /**
     * 分页获取当前用户的健康预警记录
     */
    @Operation(summary = "分页查询健康预警")
    @GetMapping("/warnings")
    public Result<PageVO<HealthWarningVO>> pageWarnings(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String readStatus
    ) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(healthDataService.pageWarnings(currentUserId, pageNum, pageSize, readStatus));
    }

    /**
     * 获取健康预警详情并自动标为已读
     */
    @Operation(summary = "查看健康预警详情")
    @GetMapping("/warnings/{id}")
    public Result<HealthWarningDetailVO> getWarningDetail(@PathVariable Long id) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(healthDataService.getWarningDetail(currentUserId, id));
    }

    /**
     * 将当前用户全部未读预警标记为已读
     */
    @Operation(summary = "全部未读预警标为已读")
    @PostMapping("/warnings/read-all")
    public Result<Void> markAllRead() {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        healthDataService.markAllWarningsRead(currentUserId);
        return Result.ok();
    }
}
