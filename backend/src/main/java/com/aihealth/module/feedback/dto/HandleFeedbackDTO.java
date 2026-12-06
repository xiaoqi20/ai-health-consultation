package com.aihealth.module.feedback.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 管理端处理并回复用户意见反馈请求参数
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Data
public class HandleFeedbackDTO {

    /** 目标处理状态（PROCESSING / RESOLVED） */
    @NotBlank(message = "处理状态不能为空")
    private String status;

    /** 管理员回复内容 */
    @NotBlank(message = "管理员回复内容不能为空")
    @Size(min = 2, max = 1000, message = "回复内容长度需在 2 至 1000 个字符之间")
    private String adminReply;
}
