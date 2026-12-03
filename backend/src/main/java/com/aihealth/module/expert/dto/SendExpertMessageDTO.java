package com.aihealth.module.expert.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 发送专家咨询文字消息请求参数
 *
 * @param content 患者咨询消息正文内容
 * @author xiaoqi
 * @date 2026-12-03
 */
public record SendExpertMessageDTO(
        @NotBlank(message = "咨询消息内容不能为空")
        @Size(max = 1000, message = "单条消息内容不能超过 1000 个字符")
        String content
) {
}
