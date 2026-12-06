package com.aihealth.module.feedback.controller;

import com.aihealth.common.result.PageVO;
import com.aihealth.common.result.Result;
import com.aihealth.module.feedback.dto.HandleFeedbackDTO;
import com.aihealth.module.feedback.service.AdminFeedbackService;
import com.aihealth.module.feedback.vo.AdminFeedbackVO;
import com.aihealth.module.library.vo.FileDownloadPayload;
import com.aihealth.security.SecurityUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端用户意见反馈运营控制器（/api/admin/feedbacks/**）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Tag(name = "Admin-用户意见反馈运营")
@Validated
@RestController
@RequestMapping("/api/admin/feedbacks")
@RequiredArgsConstructor
public class AdminFeedbackController {

    private final AdminFeedbackService adminFeedbackService;

    /**
     * 分页查询用户意见反馈工单列表
     *
     * @param keyword  可选关键词（反馈内容或联系方式）
     * @param status   可选处理状态（PENDING / PROCESSING / RESOLVED）
     * @param pageNum  页码（默认 1）
     * @param pageSize 每页条数（默认 10）
     * @return 用户意见反馈分页视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "分页查询用户反馈", description = "需 ROLE_ADMIN 鉴权；支持处理状态与关键词筛选")
    @GetMapping
    public Result<PageVO<AdminFeedbackVO>> pageFeedbacks(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize
    ) {
        return Result.ok(adminFeedbackService.pageFeedbacks(keyword, status, pageNum, pageSize));
    }

    /**
     * 查看指定用户意见反馈详情
     *
     * @param id 反馈主键 ID
     * @return 用户意见反馈视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "查看反馈工单详情", description = "需 ROLE_ADMIN 鉴权；返回反馈正文、脱敏用户手机号与关联截图附件 ID 列表")
    @GetMapping("/{id}")
    public Result<AdminFeedbackVO> getFeedbackDetail(
            @PathVariable @Positive(message = "反馈工单 ID 必须为正整数") Long id
    ) {
        return Result.ok(adminFeedbackService.getFeedbackDetail(id));
    }

    /**
     * 受管理端 JWT 保护流式预览反馈附图
     *
     * @param fileId 附件主键 ID
     * @return 图片二进制流响应
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "鉴权预览反馈附图", description = "需 ROLE_ADMIN 鉴权；仅放行反馈关联图片附件并禁止浏览器嗅探")
    @GetMapping("/files/{fileId}/preview")
    public ResponseEntity<Resource> previewFeedbackFile(
            @PathVariable @Positive(message = "附件 ID 必须为正整数") Long fileId
    ) {
        FileDownloadPayload payload = adminFeedbackService.previewFeedbackFile(fileId);
        ContentDisposition disposition = ContentDisposition.inline()
                .filename(payload.fileName(), StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(payload.mimeType()))
                .contentLength(payload.fileSize())
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(payload.resource());
    }

    /**
     * 处理并回复指定用户意见反馈
     *
     * @param id  反馈主键 ID
     * @param dto 处理状态与回复内容载荷
     * @return 更新后的用户意见反馈视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Operation(summary = "处理并回复用户反馈", description = "需 ROLE_ADMIN 鉴权；更新反馈状态为 PROCESSING 或 RESOLVED 并写入管理员回复")
    @PutMapping("/{id}/handle")
    public Result<AdminFeedbackVO> handleFeedback(
            @PathVariable @Positive(message = "反馈工单 ID 必须为正整数") Long id,
            @Valid @RequestBody HandleFeedbackDTO dto
    ) {
        Long currentAdminId = SecurityUserContext.getCurrentUserId();
        return Result.ok(adminFeedbackService.handleFeedback(id, dto, currentAdminId));
    }
}
