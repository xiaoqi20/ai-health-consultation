package com.aihealth.module.consult.vo;

/**
 * AI 回答参考来源追溯项视图
 *
 * @param sourceType 来源类型：PROFILE / LIBRARY_DOC / UPLOAD_FILE / KNOWLEDGE
 * @param sourceId   关联记录 ID（档案或通用科普可为 null）
 * @param title      参考来源标题
 * @author xiaoqi
 * @date 2026-12-01
 */
public record ConsultReferenceVO(
        String sourceType,
        Long sourceId,
        String title
) {
}
