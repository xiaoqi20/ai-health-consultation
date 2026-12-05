package com.aihealth.module.feedback.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;

/**
 * 患者端提交意见反馈请求参数
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@Data
public class CreateFeedbackDTO {

    /** 反馈正文内容 */
    @NotBlank(message = "请填写您的反馈意见")
    @Size(max = 500, message = "反馈内容不能超过 500 字")
    private String content;

    /** 可选联系方式 */
    @Size(max = 64, message = "联系方式不能超过 64 字")
    private String contact;

    /** 已上传的反馈图片附件 ID 列表（最多 4 张） */
    @Size(max = 4, message = "最多上传 4 张反馈图片")
    private List<Long> imageFileIds;
}
