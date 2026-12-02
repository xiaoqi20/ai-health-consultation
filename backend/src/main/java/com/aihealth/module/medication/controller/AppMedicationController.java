package com.aihealth.module.medication.controller;

import com.aihealth.common.result.Result;
import com.aihealth.module.medication.dto.SaveMedicationPlanDTO;
import com.aihealth.module.medication.dto.UpdateMedicationReminderDTO;
import com.aihealth.module.medication.service.MedicationService;
import com.aihealth.module.medication.vo.BatchReminderUpdateVO;
import com.aihealth.module.medication.vo.MedicationListVO;
import com.aihealth.module.medication.vo.MedicationPlanVO;
import com.aihealth.module.medication.vo.MedicationRemindLogVO;
import com.aihealth.security.SecurityUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 患者端用药管理与提醒控制层（仅允许操作当前登录用户本人用药计划）
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Tag(name = "App-用药管理与提醒")
@RestController
@RequestMapping("/api/app/medications")
@RequiredArgsConstructor
public class AppMedicationController {

    private final MedicationService medicationService;

    /**
     * 获取当前用户的用药计划列表与今日用药概览
     *
     * @param status 筛选状态（ALL / ACTIVE / EXPIRED）
     * @return 用药列表聚合响应
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Operation(summary = "查询我的用药列表")
    @GetMapping
    public Result<MedicationListVO> listPlans(@RequestParam(defaultValue = "ALL") String status) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(medicationService.listPlans(currentUserId, status));
    }

    /**
     * 获取当前用户单条用药计划详情
     *
     * @param id 用药计划主键 ID
     * @return 用药计划详情响应
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Operation(summary = "查看用药计划详情")
    @GetMapping("/{id}")
    public Result<MedicationPlanVO> getPlanDetail(@PathVariable Long id) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(medicationService.getPlanDetail(currentUserId, id));
    }

    /**
     * 新增一条用药计划
     *
     * @param dto 用药表单参数
     * @return 新增后的用药计划详情响应
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Operation(summary = "新增用药计划")
    @PostMapping
    public Result<MedicationPlanVO> createPlan(@Valid @RequestBody SaveMedicationPlanDTO dto) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(medicationService.createPlan(currentUserId, dto));
    }

    /**
     * 编辑本人已有用药计划
     *
     * @param id  用药计划主键 ID
     * @param dto 修改后的用药表单参数
     * @return 更新后的用药计划详情响应
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Operation(summary = "编辑用药计划")
    @PutMapping("/{id}")
    public Result<MedicationPlanVO> updatePlan(
            @PathVariable Long id,
            @Valid @RequestBody SaveMedicationPlanDTO dto
    ) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(medicationService.updatePlan(currentUserId, id, dto));
    }

    /**
     * 删除本人指定用药计划
     *
     * @param id 用药计划主键 ID
     * @return 统一成功空响应
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Operation(summary = "删除用药计划")
    @DeleteMapping("/{id}")
    public Result<Void> deletePlan(@PathVariable Long id) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        medicationService.deletePlan(currentUserId, id);
        return Result.ok();
    }

    /**
     * 更新单条用药计划的提醒开关或微信订阅授权状态
     *
     * @param id  用药计划主键 ID
     * @param dto 提醒配置参数
     * @return 更新后的用药计划详情响应
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Operation(summary = "更新单条用药提醒配置")
    @PutMapping("/{id}/reminder")
    public Result<MedicationPlanVO> updateReminder(
            @PathVariable Long id,
            @RequestBody UpdateMedicationReminderDTO dto
    ) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(medicationService.updateReminder(currentUserId, id, dto));
    }

    /**
     * 批量更新当前用户全部有效用药计划的提醒设置
     *
     * @param dto 批量提醒配置参数
     * @return 批量更新结果响应
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Operation(summary = "批量更新当前用药提醒设置")
    @PostMapping("/reminder/batch")
    public Result<BatchReminderUpdateVO> batchUpdateReminder(@RequestBody UpdateMedicationReminderDTO dto) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(medicationService.batchUpdateReminder(currentUserId, dto));
    }

    /**
     * 查询当前用户近期用药提醒执行日志
     *
     * @param limit 返回条数上限
     * @return 提醒触发日志列表响应
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Operation(summary = "查询近期用药提醒日志")
    @GetMapping("/remind-logs")
    public Result<List<MedicationRemindLogVO>> listRemindLogs(@RequestParam(defaultValue = "20") int limit) {
        Long currentUserId = SecurityUserContext.getCurrentUserId();
        return Result.ok(medicationService.listRemindLogs(currentUserId, limit));
    }
}
