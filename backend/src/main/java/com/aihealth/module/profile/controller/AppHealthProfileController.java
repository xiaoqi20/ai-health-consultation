package com.aihealth.module.profile.controller;

import com.aihealth.common.result.Result;
import com.aihealth.module.profile.dto.CreateAllergyDTO;
import com.aihealth.module.profile.dto.SaveChronicDiseaseDTO;
import com.aihealth.module.profile.dto.SaveFamilyHistoryDTO;
import com.aihealth.module.profile.dto.UpdateBasicInfoDTO;
import com.aihealth.module.profile.service.HealthProfileService;
import com.aihealth.module.profile.vo.AllergyItemVO;
import com.aihealth.module.profile.vo.BasicInfoVO;
import com.aihealth.module.profile.vo.ChronicDiseaseVO;
import com.aihealth.module.profile.vo.FamilyHistoryVO;
import com.aihealth.module.profile.vo.HealthArchiveVO;
import com.aihealth.security.SecurityUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 患者端健康档案接口控制器（/api/app/profile/**，统一从 JWT 取 currentUserId）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Tag(name = "03. 患者端-健康档案")
@RestController
@RequestMapping("/api/app/profile")
public class AppHealthProfileController {

    private final HealthProfileService healthProfileService;

    public AppHealthProfileController(HealthProfileService healthProfileService) {
        this.healthProfileService = healthProfileService;
    }

    /**
     * 获取当前登录患者的完整健康档案总览
     *
     * @return 健康档案聚合数据
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "获取完整健康档案", description = "需 ROLE_USER 鉴权；返回当前登录患者的基本信息、过敏史、慢性病史与家族病史")
    @GetMapping
    public Result<HealthArchiveVO> getHealthArchive() {
        return Result.ok(healthProfileService.getHealthArchive(SecurityUserContext.getCurrentUserId()));
    }

    /**
     * 增量更新基本信息或 AI 问答读取授权开关
     *
     * @param dto 更新入参
     * @return 更新后的基本信息视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "更新基本信息或 AI 授权", description = "需 ROLE_USER 鉴权；支持按字段增量更新姓名、性别、血型、身高、体重与 AI 读取授权开关")
    @PutMapping("/basic")
    public Result<BasicInfoVO> updateBasicInfo(@Valid @RequestBody UpdateBasicInfoDTO dto) {
        return Result.ok(healthProfileService.updateBasicInfo(SecurityUserContext.getCurrentUserId(), dto));
    }

    /**
     * 新增过敏史标签
     *
     * @param dto 过敏原入参
     * @return 新增后的过敏史标签
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "新增过敏史标签", description = "需 ROLE_USER 鉴权；同一患者下过敏原名称不可重复")
    @PostMapping("/allergies")
    public Result<AllergyItemVO> addAllergy(@Valid @RequestBody CreateAllergyDTO dto) {
        return Result.ok(healthProfileService.addAllergy(SecurityUserContext.getCurrentUserId(), dto));
    }

    /**
     * 删除指定过敏史标签
     *
     * @param id 过敏史记录 ID
     * @return 空成功响应
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "删除过敏史标签", description = "需 ROLE_USER 鉴权；仅允许删除当前登录患者自己的记录")
    @DeleteMapping("/allergies/{id}")
    public Result<Void> deleteAllergy(@PathVariable @Positive(message = "记录 ID 必须为正整数") Long id) {
        healthProfileService.deleteAllergy(SecurityUserContext.getCurrentUserId(), id);
        return Result.ok();
    }

    /**
     * 新增慢性病史记录
     *
     * @param dto 慢性病史入参
     * @return 新增后的慢性病史条目
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "新增慢性病史", description = "需 ROLE_USER 鉴权；记录疾病名称、确诊年份与可选备注")
    @PostMapping("/chronic")
    public Result<ChronicDiseaseVO> addChronicDisease(@Valid @RequestBody SaveChronicDiseaseDTO dto) {
        return Result.ok(healthProfileService.addChronicDisease(SecurityUserContext.getCurrentUserId(), dto));
    }

    /**
     * 编辑指定慢性病史记录
     *
     * @param id 慢性病史记录 ID
     * @param dto 慢性病史入参
     * @return 更新后的慢性病史条目
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "编辑慢性病史", description = "需 ROLE_USER 鉴权；仅允许编辑当前登录患者自己的记录")
    @PutMapping("/chronic/{id}")
    public Result<ChronicDiseaseVO> updateChronicDisease(
            @PathVariable @Positive(message = "记录 ID 必须为正整数") Long id,
            @Valid @RequestBody SaveChronicDiseaseDTO dto
    ) {
        return Result.ok(healthProfileService.updateChronicDisease(SecurityUserContext.getCurrentUserId(), id, dto));
    }

    /**
     * 删除指定慢性病史记录
     *
     * @param id 慢性病史记录 ID
     * @return 空成功响应
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "删除慢性病史", description = "需 ROLE_USER 鉴权；仅允许删除当前登录患者自己的记录")
    @DeleteMapping("/chronic/{id}")
    public Result<Void> deleteChronicDisease(@PathVariable @Positive(message = "记录 ID 必须为正整数") Long id) {
        healthProfileService.deleteChronicDisease(SecurityUserContext.getCurrentUserId(), id);
        return Result.ok();
    }

    /**
     * 新增家族病史记录
     *
     * @param dto 家族病史入参
     * @return 新增后的家族病史条目
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "新增家族病史", description = "需 ROLE_USER 鉴权；仅限本人记录与管理，不涉及家庭账户共享")
    @PostMapping("/family")
    public Result<FamilyHistoryVO> addFamilyHistory(@Valid @RequestBody SaveFamilyHistoryDTO dto) {
        return Result.ok(healthProfileService.addFamilyHistory(SecurityUserContext.getCurrentUserId(), dto));
    }

    /**
     * 编辑指定家族病史记录
     *
     * @param id 家族病史记录 ID
     * @param dto 家族病史入参
     * @return 更新后的家族病史条目
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "编辑家族病史", description = "需 ROLE_USER 鉴权；仅允许编辑当前登录患者自己的记录")
    @PutMapping("/family/{id}")
    public Result<FamilyHistoryVO> updateFamilyHistory(
            @PathVariable @Positive(message = "记录 ID 必须为正整数") Long id,
            @Valid @RequestBody SaveFamilyHistoryDTO dto
    ) {
        return Result.ok(healthProfileService.updateFamilyHistory(SecurityUserContext.getCurrentUserId(), id, dto));
    }

    /**
     * 删除指定家族病史记录
     *
     * @param id 家族病史记录 ID
     * @return 空成功响应
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "删除家族病史", description = "需 ROLE_USER 鉴权；仅允许删除当前登录患者自己的记录")
    @DeleteMapping("/family/{id}")
    public Result<Void> deleteFamilyHistory(@PathVariable @Positive(message = "记录 ID 必须为正整数") Long id) {
        healthProfileService.deleteFamilyHistory(SecurityUserContext.getCurrentUserId(), id);
        return Result.ok();
    }
}
