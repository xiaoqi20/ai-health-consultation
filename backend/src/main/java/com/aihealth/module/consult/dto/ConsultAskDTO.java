package com.aihealth.module.consult.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 患者端发起 AI 健康问答请求参数
 *
 * @param sessionId       已有会话 ID（新对话时为 null）
 * @param sessionType     会话模式（GENERAL_QA / SYMPTOM_ANALYSIS / RECORD_ANALYSIS）
 * @param question        提问文本内容
 * @param attachedDocIds  关联的健康资料库记录 ID 列表
 * @param attachedFileIds 关联的本次上传临时附件 ID 列表
 * @param clientRequestId 客户端生成的本次提问唯一标识（同步接口兼容旧客户端可空，流式接口必填）
 * @param retry           是否为同一请求标识的显式重新生成（默认 false，仅对已失败或已取消请求生效）
 * @author xiaoqi
 * @date 2026-12-01
 */
public record ConsultAskDTO(
        @Positive(message = "会话 ID 必须为正整数")
        Long sessionId,

        @Size(max = 32, message = "会话类型长度超出限制")
        String sessionType,

        @NotBlank(message = "请先输入您的健康问题")
        @Size(max = 1000, message = "提问内容不能超过 1000 字")
        String question,

        @Size(max = 5, message = "单次最多关联 5 份健康资料")
        List<@Positive(message = "资料 ID 必须为正整数") Long> attachedDocIds,

        @Size(max = 5, message = "单次最多关联 5 个上传附件")
        List<@Positive(message = "附件 ID 必须为正整数") Long> attachedFileIds,

        @Pattern(regexp = "^[A-Za-z0-9_-]{8,48}$", message = "请求标识需为 8~48 位字母、数字、下划线或短横线")
        String clientRequestId,

        Boolean retry
) {
}
