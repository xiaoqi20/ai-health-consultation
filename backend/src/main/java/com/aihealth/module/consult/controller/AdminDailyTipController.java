package com.aihealth.module.consult.controller;

import com.aihealth.common.result.PageVO;
import com.aihealth.common.result.Result;
import com.aihealth.module.consult.dto.SaveDailyTipDTO;
import com.aihealth.module.consult.dto.UpdateDailyTipStatusDTO;
import com.aihealth.module.consult.service.AdminDailyTipService;
import com.aihealth.module.consult.vo.AdminDailyTipVO;
import com.aihealth.security.SecurityUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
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
 * 管理端每日健康小常识与推荐提问控制器（/api/admin/daily-tips/**）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Tag(name = "Admin-每日小常识与推荐提问")
@RestController
@RequestMapping("/api/admin/daily-tips")
@RequiredArgsConstructor
public class AdminDailyTipController {

    private final AdminDailyTipService adminDailyTipService;

    /**
     * 分页查询每日健康小常识与问一问推荐提问列表
     *
     * @param keyword  可选关键词
     * @param tipType  可选内容类型（DAILY_TIP 或 QUICK_PROMPT）
     * @param status   可选启停状态（ENABLED 或 DISABLED）
     * @param pageNum  当前页码（默认 1）
     * @param pageSize 每页条数（默认 10）
     * @return 运营内容分页结果
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "分页查询常识与推荐提问", description = "需 ROLE_ADMIN 鉴权；支持关键词、内容类型与启停状态筛选")
    @GetMapping
    public Result<PageVO<AdminDailyTipVO>> pageTips(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "tipType", required = false) String tipType,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize
    ) {
        return Result.ok(adminDailyTipService.pageTips(keyword, tipType, status, pageNum, pageSize));
    }

    /**
     * 新增每日小常识或推荐提问
     *
     * @param dto 新增内容参数载荷
     * @return 新建后的运营内容视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "新增常识或推荐提问", description = "需 ROLE_ADMIN 鉴权；新建每日健康小常识或问一问推荐提问")
    @PostMapping
    public Result<AdminDailyTipVO> createTip(@Valid @RequestBody SaveDailyTipDTO dto) {
        Long adminId = SecurityUserContext.getCurrentUserId();
        return Result.ok(adminDailyTipService.createTip(adminId, dto));
    }

    /**
     * 编辑指定每日小常识或推荐提问
     *
     * @param id  运营内容主键 ID
     * @param dto 编辑内容参数载荷
     * @return 更新后的运营内容视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "编辑常识或推荐提问", description = "需 ROLE_ADMIN 鉴权；更新科普内容、出处、展示日期与排序权重")
    @PutMapping("/{id}")
    public Result<AdminDailyTipVO> updateTip(
            @PathVariable @Positive(message = "运营内容 ID 必须为正整数") Long id,
            @Valid @RequestBody SaveDailyTipDTO dto
    ) {
        Long adminId = SecurityUserContext.getCurrentUserId();
        return Result.ok(adminDailyTipService.updateTip(adminId, id, dto));
    }

    /**
     * 切换运营内容启用或停用状态
     *
     * @param id  运营内容主键 ID
     * @param dto 状态切换请求载荷
     * @return 更新后的运营内容视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "切换常识或推荐提问状态", description = "需 ROLE_ADMIN 鉴权；支持在 ENABLED 与 DISABLED 之间切换")
    @PutMapping("/{id}/status")
    public Result<AdminDailyTipVO> updateStatus(
            @PathVariable @Positive(message = "运营内容 ID 必须为正整数") Long id,
            @Valid @RequestBody UpdateDailyTipStatusDTO dto
    ) {
        return Result.ok(adminDailyTipService.updateStatus(id, dto.getStatus()));
    }

    /**
     * 删除指定每日小常识或推荐提问
     *
     * @param id 运营内容主键 ID
     * @return 空成功响应
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "删除常识或推荐提问", description = "需 ROLE_ADMIN 鉴权；从数据库移除不再展示的运营内容")
    @DeleteMapping("/{id}")
    public Result<Void> deleteTip(
            @PathVariable @Positive(message = "运营内容 ID 必须为正整数") Long id
    ) {
        adminDailyTipService.deleteTip(id);
        return Result.ok();
    }
}
