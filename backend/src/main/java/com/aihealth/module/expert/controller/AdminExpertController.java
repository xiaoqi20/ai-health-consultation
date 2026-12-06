package com.aihealth.module.expert.controller;

import com.aihealth.common.result.PageVO;
import com.aihealth.common.result.Result;
import com.aihealth.module.expert.dto.SaveExpertDTO;
import com.aihealth.module.expert.dto.UpdateExpertStatusDTO;
import com.aihealth.module.expert.service.AdminExpertService;
import com.aihealth.module.expert.vo.AdminExpertVO;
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
 * 管理端在线专家运营控制器（/api/admin/experts/**）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Tag(name = "Admin-在线专家管理")
@Validated
@RestController
@RequestMapping("/api/admin/experts")
@RequiredArgsConstructor
public class AdminExpertController {

    private final AdminExpertService adminExpertService;

    /**
     * 分页查询在线专家列表
     *
     * @param keyword    可选关键词
     * @param department 可选科室
     * @param city       可选城市
     * @param status     可选接诊状态（ONLINE / OFFLINE / DISABLED）
     * @param pageNum    页码（默认 1）
     * @param pageSize   每页条数（默认 10）
     * @return 在线专家分页视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "分页查询在线专家", description = "需 ROLE_ADMIN 鉴权；支持关键词、科室、城市与接诊状态筛选")
    @GetMapping
    public Result<PageVO<AdminExpertVO>> pageExperts(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "department", required = false) String department,
            @RequestParam(value = "city", required = false) String city,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize
    ) {
        return Result.ok(adminExpertService.pageExperts(keyword, department, city, status, pageNum, pageSize));
    }

    /**
     * 查询在线专家详情
     *
     * @param id 专家主键 ID
     * @return 在线专家视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "查看在线专家详情", description = "需 ROLE_ADMIN 鉴权；按主键查询在线专家详情")
    @GetMapping("/{id}")
    public Result<AdminExpertVO> getExpertDetail(
            @PathVariable @Positive(message = "专家 ID 必须为正整数") Long id
    ) {
        return Result.ok(adminExpertService.getExpertDetail(id));
    }

    /**
     * 新增在线专家资料
     *
     * @param dto 新增在线专家请求载荷
     * @return 新建后的在线专家视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "新增在线专家", description = "需 ROLE_ADMIN 鉴权；维护专家档案、擅长标签及文字咨询积分")
    @PostMapping
    public Result<AdminExpertVO> createExpert(@Valid @RequestBody SaveExpertDTO dto) {
        return Result.ok(adminExpertService.createExpert(dto));
    }

    /**
     * 编辑指定在线专家资料
     *
     * @param id  专家主键 ID
     * @param dto 编辑在线专家请求载荷
     * @return 更新后的在线专家视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "编辑在线专家", description = "需 ROLE_ADMIN 鉴权；更新专家基础信息、擅长标签与服务设置")
    @PutMapping("/{id}")
    public Result<AdminExpertVO> updateExpert(
            @PathVariable @Positive(message = "专家 ID 必须为正整数") Long id,
            @Valid @RequestBody SaveExpertDTO dto
    ) {
        return Result.ok(adminExpertService.updateExpert(id, dto));
    }

    /**
     * 切换在线专家接诊状态
     *
     * @param id  专家主键 ID
     * @param dto 状态切换请求载荷
     * @return 更新后的在线专家视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "切换专家接诊状态", description = "需 ROLE_ADMIN 鉴权；支持 ONLINE / OFFLINE / DISABLED 切换")
    @PutMapping("/{id}/status")
    public Result<AdminExpertVO> updateExpertStatus(
            @PathVariable @Positive(message = "专家 ID 必须为正整数") Long id,
            @Valid @RequestBody UpdateExpertStatusDTO dto
    ) {
        return Result.ok(adminExpertService.updateExpertStatus(id, dto.getStatus()));
    }

    /**
     * 逻辑删除在线专家资料
     *
     * @param id 专家主键 ID
     * @return 空成功响应
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "逻辑删除在线专家", description = "需 ROLE_ADMIN 鉴权；逻辑删除专家档案，历史订单与消息仍保留")
    @DeleteMapping("/{id}")
    public Result<Void> deleteExpert(
            @PathVariable @Positive(message = "专家 ID 必须为正整数") Long id
    ) {
        adminExpertService.deleteExpert(id);
        return Result.ok();
    }
}
