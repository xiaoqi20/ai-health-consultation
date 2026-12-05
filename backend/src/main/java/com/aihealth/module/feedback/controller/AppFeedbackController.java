package com.aihealth.module.feedback.controller;

import com.aihealth.common.result.PageVO;
import com.aihealth.common.result.Result;
import com.aihealth.module.feedback.dto.CreateFeedbackDTO;
import com.aihealth.module.feedback.service.FeedbackService;
import com.aihealth.module.feedback.vo.FeedbackFileVO;
import com.aihealth.module.feedback.vo.UserFeedbackVO;
import com.aihealth.security.SecurityUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 患者端意见反馈接口控制器（/api/app/feedback/**）
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@Tag(name = "10. 患者端-意见反馈")
@RestController
@RequestMapping("/api/app/feedback")
@RequiredArgsConstructor
public class AppFeedbackController {

    private final FeedbackService feedbackService;

    /**
     * 上传单张意见反馈图片（JPG / PNG / WEBP，单张最大 5MB）
     *
     * @param file         multipart 图片文件字段
     * @param originalName 可选原始文件名
     * @return 上传成功的附件视图
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Operation(summary = "上传反馈图片", description = "需 ROLE_USER 鉴权；校验图片魔数头，仅支持 JPG/PNG/WEBP 且 <= 5MB")
    @PostMapping(value = "/files/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<FeedbackFileVO> uploadImage(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "originalName", required = false) String originalName
    ) {
        Long userId = SecurityUserContext.getCurrentUserId();
        return Result.ok(feedbackService.uploadFeedbackImage(userId, file, originalName));
    }

    /**
     * 提交意见反馈并关联已上传的图片附件
     *
     * @param dto 意见反馈表单参数
     * @return 提交成功后的意见反馈视图
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Operation(summary = "提交意见反馈", description = "需 ROLE_USER 鉴权；校验反馈正文并绑定本人上传的图片附件")
    @PostMapping
    public Result<UserFeedbackVO> createFeedback(@Valid @RequestBody CreateFeedbackDTO dto) {
        Long userId = SecurityUserContext.getCurrentUserId();
        return Result.ok(feedbackService.createFeedback(userId, dto));
    }

    /**
     * 分页查询当前登录用户的意见反馈记录
     *
     * @param pageNum  页码，默认 1
     * @param pageSize 每页条数，默认 10
     * @return 分页反馈结果
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Operation(summary = "分页查询我的反馈", description = "需 ROLE_USER 鉴权；按提交时间倒序返回反馈及关联图片列表")
    @GetMapping
    public Result<PageVO<UserFeedbackVO>> listMyFeedbacks(
            @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", defaultValue = "10") int pageSize
    ) {
        Long userId = SecurityUserContext.getCurrentUserId();
        return Result.ok(feedbackService.listMyFeedbacks(userId, pageNum, pageSize));
    }
}
