package com.aihealth.module.expert.controller;

import com.aihealth.common.result.PageVO;
import com.aihealth.common.result.Result;
import com.aihealth.module.expert.dto.SaveHospitalDTO;
import com.aihealth.module.expert.dto.UpdateHospitalStatusDTO;
import com.aihealth.module.expert.service.AdminHospitalService;
import com.aihealth.module.expert.vo.AdminHospitalVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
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
 * 管理端附近医院运营控制器（/api/admin/hospitals/**）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Tag(name = "Admin-附近医院管理")
@Validated
@RestController
@RequestMapping("/api/admin/hospitals")
@RequiredArgsConstructor
public class AdminHospitalController {

    private final AdminHospitalService adminHospitalService;

    /**
     * 分页查询附近医院列表
     *
     * @param keyword  可选关键词（医院名称/地址/联系电话）
     * @param city     可选所在城市
     * @param status   可选启停状态（ENABLED / DISABLED）
     * @param pageNum  页码（默认 1）
     * @param pageSize 每页条数（默认 10）
     * @return 附近医院分页视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "分页查询附近医院", description = "需 ROLE_ADMIN 鉴权；支持关键词、城市与启停状态筛选")
    @GetMapping
    public Result<PageVO<AdminHospitalVO>> pageHospitals(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "city", required = false) String city,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize
    ) {
        return Result.ok(adminHospitalService.pageHospitals(keyword, city, status, pageNum, pageSize));
    }

    /**
     * 新增附近医院信息
     *
     * @param dto 新增医院请求载荷
     * @return 新建后的医院视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "新增附近医院", description = "需 ROLE_ADMIN 鉴权；录入医院基础信息、GCJ-02 坐标与挂号链接")
    @PostMapping
    public Result<AdminHospitalVO> createHospital(@Valid @RequestBody SaveHospitalDTO dto) {
        return Result.ok(adminHospitalService.createHospital(dto));
    }

    /**
     * 编辑附近医院信息
     *
     * @param id  医院主键 ID
     * @param dto 编辑医院请求载荷
     * @return 更新后的医院视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "编辑附近医院", description = "需 ROLE_ADMIN 鉴权；更新医院基础信息与地理坐标")
    @PutMapping("/{id}")
    public Result<AdminHospitalVO> updateHospital(
            @PathVariable @Positive(message = "医院 ID 必须为正整数") Long id,
            @Valid @RequestBody SaveHospitalDTO dto
    ) {
        return Result.ok(adminHospitalService.updateHospital(id, dto));
    }

    /**
     * 切换附近医院启停状态
     *
     * @param id  医院主键 ID
     * @param dto 状态切换请求载荷
     * @return 更新后的医院视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "切换医院启停状态", description = "需 ROLE_ADMIN 鉴权；支持在 ENABLED 与 DISABLED 之间切换")
    @PutMapping("/{id}/status")
    public Result<AdminHospitalVO> updateHospitalStatus(
            @PathVariable @Positive(message = "医院 ID 必须为正整数") Long id,
            @Valid @RequestBody UpdateHospitalStatusDTO dto
    ) {
        return Result.ok(adminHospitalService.updateHospitalStatus(id, dto.getStatus()));
    }

    /**
     * 删除指定附近医院记录
     *
     * @param id 医院主键 ID
     * @return 空成功响应
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "删除附近医院", description = "需 ROLE_ADMIN 鉴权；删除指定附近医院基础记录")
    @DeleteMapping("/{id}")
    public Result<Void> deleteHospital(
            @PathVariable @Positive(message = "医院 ID 必须为正整数") Long id
    ) {
        adminHospitalService.deleteHospital(id);
        return Result.ok();
    }
}
