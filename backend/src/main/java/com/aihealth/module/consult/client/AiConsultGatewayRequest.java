package com.aihealth.module.consult.client;

import java.util.List;

/**
 * 内部调用 Python ai-service (/internal/ai/consult) 的请求体
 *
 * @param userId           患者用户 ID（仅内部审计与日志关联，不含手机号/真实姓名）
 * @param sessionType      会话模式：GENERAL_QA / SYMPTOM_ANALYSIS / RECORD_ANALYSIS
 * @param question         本次提问正文
 * @param history          最近多轮对话历史摘要
 * @param profileSummary   已授权的脱敏健康档案摘要（未授权时为 null）
 * @param libraryDocs      用户显式选择关联的健康资料库元信息
 * @param uploadedFiles    用户本次上传的临时附件元信息
 * @author xiaoqi
 * @date 2026-12-01
 */
public record AiConsultGatewayRequest(
        Long userId,
        String sessionType,
        String question,
        List<HistoryItem> history,
        ProfileSummary profileSummary,
        List<DocContext> libraryDocs,
        List<FileContext> uploadedFiles
) {

    /** 最近对话历史条目 */
    public record HistoryItem(String role, String content) {
    }

    /** 脱敏健康档案摘要（严禁传真实姓名、手机号等直接身份标识） */
    public record ProfileSummary(
            String gender,
            String bloodType,
            String heightCm,
            String weightKg,
            List<String> allergies,
            List<String> chronicDiseases,
            List<String> familyHistories
    ) {
    }

    /** 关联的健康资料库记录摘要 */
    public record DocContext(
            Long docId,
            String title,
            String docTypeLabel,
            String visitDate,
            String remark
    ) {
    }

    /** 关联的临时上传附件摘要 */
    public record FileContext(
            Long fileId,
            String fileName,
            String fileType
    ) {
    }
}
