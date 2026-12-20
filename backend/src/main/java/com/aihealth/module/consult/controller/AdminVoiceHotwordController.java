package com.aihealth.module.consult.controller;

import com.aihealth.common.result.PageVO;
import com.aihealth.common.result.Result;
import com.aihealth.module.consult.dto.ImportVoiceHotwordDTO;
import com.aihealth.module.consult.dto.SaveVoiceHotwordDTO;
import com.aihealth.module.consult.dto.UpdateVoiceHotwordStatusDTO;
import com.aihealth.module.consult.service.AdminVoiceHotwordService;
import com.aihealth.module.consult.vo.AdminVoiceHotwordVO;
import com.aihealth.module.consult.vo.VoiceHotwordImportVO;
import com.aihealth.module.consult.vo.VoiceHotwordSyncStateVO;
import com.aihealth.module.consult.vo.VoiceHotwordSyncVO;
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
 * 管理端语音医疗热词管理控制器（/api/admin/voice-hotwords/**）
 *
 * @author xiaoqi
 * @date 2026-12-18
 */
@Tag(name = "Admin-语音热词管理")
@RestController
@RequestMapping("/api/admin/voice-hotwords")
@RequiredArgsConstructor
public class AdminVoiceHotwordController {

    private final AdminVoiceHotwordService adminVoiceHotwordService;

    /**
     * 分页查询语音医疗热词列表
     *
     * @param keyword  可选关键词（匹配标准术语或误识变体）
     * @param category 可选医学分类编码
     * @param status   可选启停状态编码
     * @param pageNum  当前页码（默认 1）
     * @param pageSize 每页条数（默认 10）
     * @return 热词分页结果
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Operation(summary = "分页查询语音热词", description = "需 ROLE_ADMIN 鉴权；支持关键词、分类与启停状态筛选")
    @GetMapping
    public Result<PageVO<AdminVoiceHotwordVO>> pageHotwords(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "category", required = false) String category,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize
    ) {
        return Result.ok(adminVoiceHotwordService.pageHotwords(keyword, category, status, pageNum, pageSize));
    }

    /**
     * 新增语音医疗热词
     *
     * @param dto 新增热词参数载荷
     * @return 新建后的热词视图
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Operation(summary = "新增语音热词", description = "需 ROLE_ADMIN 鉴权；校验标准术语唯一性并立即刷新内存纠错词典")
    @PostMapping
    public Result<AdminVoiceHotwordVO> createHotword(@Valid @RequestBody SaveVoiceHotwordDTO dto) {
        Long adminId = SecurityUserContext.getCurrentUserId();
        return Result.ok(adminVoiceHotwordService.createHotword(adminId, dto));
    }

    /**
     * 编辑指定语音医疗热词
     *
     * @param id  热词主键 ID
     * @param dto 编辑热词参数载荷
     * @return 更新后的热词视图
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Operation(summary = "编辑语音热词", description = "需 ROLE_ADMIN 鉴权；更新术语、误识变体、分类与权重并刷新内存纠错词典")
    @PutMapping("/{id}")
    public Result<AdminVoiceHotwordVO> updateHotword(
            @PathVariable @Positive(message = "语音热词 ID 必须为正整数") Long id,
            @Valid @RequestBody SaveVoiceHotwordDTO dto
    ) {
        Long adminId = SecurityUserContext.getCurrentUserId();
        return Result.ok(adminVoiceHotwordService.updateHotword(adminId, id, dto));
    }

    /**
     * 切换语音医疗热词启停状态
     *
     * @param id  热词主键 ID
     * @param dto 状态切换请求载荷
     * @return 更新后的热词视图
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Operation(summary = "切换语音热词状态", description = "需 ROLE_ADMIN 鉴权；支持在 ENABLED 与 DISABLED 之间切换并刷新内存纠错词典")
    @PutMapping("/{id}/status")
    public Result<AdminVoiceHotwordVO> updateStatus(
            @PathVariable @Positive(message = "语音热词 ID 必须为正整数") Long id,
            @Valid @RequestBody UpdateVoiceHotwordStatusDTO dto
    ) {
        Long adminId = SecurityUserContext.getCurrentUserId();
        return Result.ok(adminVoiceHotwordService.updateStatus(adminId, id, dto.getStatus()));
    }

    /**
     * 删除指定语音医疗热词
     *
     * @param id 热词主键 ID
     * @return 空成功响应
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Operation(summary = "删除语音热词", description = "需 ROLE_ADMIN 鉴权；删除热词并立即刷新内存纠错词典")
    @DeleteMapping("/{id}")
    public Result<Void> deleteHotword(
            @PathVariable @Positive(message = "语音热词 ID 必须为正整数") Long id
    ) {
        adminVoiceHotwordService.deleteHotword(id);
        return Result.ok();
    }

    /**
     * 批量导入语音医疗热词
     *
     * @param dto 批量导入参数载荷
     * @return 导入结果统计
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Operation(summary = "批量导入语音热词", description = "需 ROLE_ADMIN 鉴权；按标准术语音存在则更新、不存在则新增")
    @PostMapping("/import")
    public Result<VoiceHotwordImportVO> importHotwords(@Valid @RequestBody ImportVoiceHotwordDTO dto) {
        Long adminId = SecurityUserContext.getCurrentUserId();
        return Result.ok(adminVoiceHotwordService.importHotwords(adminId, dto));
    }

    /**
     * 同步已启用热词至百炼云端热词表
     *
     * @return 云端热词表同步结果
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Operation(summary = "同步百炼云端热词表", description = "需 ROLE_ADMIN 鉴权；创建或更新云端热词表并持久化云端热词表标识")
    @PostMapping("/sync")
    public Result<VoiceHotwordSyncVO> syncCloudVocabulary() {
        return Result.ok(adminVoiceHotwordService.syncCloudVocabulary());
    }

    /**
     * 查询云端热词表同步状态
     *
     * @return 云端同步状态视图
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Operation(summary = "查询云端热词表同步状态", description = "需 ROLE_ADMIN 鉴权；返回当前云端热词表标识、最近同步时间与启用热词数")
    @GetMapping("/sync-state")
    public Result<VoiceHotwordSyncStateVO> getSyncState() {
        return Result.ok(adminVoiceHotwordService.getSyncState());
    }
}
