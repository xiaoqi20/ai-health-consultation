package com.aihealth.module.knowledge.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.knowledge.entity.RagKnowledgeDoc;

/**
 * 管理端 RAG 医学知识库文档视图对象
 *
 * @param id           文档主键 ID
 * @param title        文档标题
 * @param category     医学分类标签
 * @param source       权威出处或参考指南
 * @param version      内容版本号
 * @param fileName     原始上传文件名
 * @param fileExt      文档格式（pdf / txt / md）
 * @param chunkCount   向量切片总数
 * @param indexStatus  向量索引状态（PENDING / INDEXING / INDEXED / FAILED）
 * @param errorMsg     入库失败原因描述
 * @param reviewStatus 内容审校状态（DRAFT / APPROVED / ARCHIVED）
 * @param reviewerId   内容审校人 ID
 * @param effectiveAt  内容生效时间（未生效时为 null）
 * @param createdAt    创建时间（yyyy-MM-dd HH:mm:ss）
 * @param updatedAt    最近更新时间（yyyy-MM-dd HH:mm:ss）
 * @author xiaoqi
 * @date 2026-12-05
 */
public record RagKnowledgeDocVO(
        Long id,
        String title,
        String category,
        String source,
        String version,
        String fileName,
        String fileExt,
        Integer chunkCount,
        String indexStatus,
        String errorMsg,
        String reviewStatus,
        Long reviewerId,
        String effectiveAt,
        String createdAt,
        String updatedAt
) {

    /**
     * 从知识库文档持久化实体构造前端展示视图对象
     *
     * @param doc 知识库文档持久化实体
     * @return 脱敏并格式化时间后的知识库文档视图对象
     * @author xiaoqi
     * @date 2026-12-05
     */
    public static RagKnowledgeDocVO from(RagKnowledgeDoc doc) {
        String effectiveTime = doc.getEffectiveAt() == null
                ? null
                : DateTimeUtil.formatDateTime(doc.getEffectiveAt());
        return new RagKnowledgeDocVO(
                doc.getId(),
                doc.getTitle(),
                doc.getCategory(),
                doc.getSource() == null ? "" : doc.getSource(),
                doc.getVersion() == null ? "v1.0" : doc.getVersion(),
                doc.getFileName(),
                doc.getFileExt(),
                doc.getChunkCount() == null ? 0 : doc.getChunkCount(),
                doc.getIndexStatus(),
                doc.getErrorMsg() == null ? "" : doc.getErrorMsg(),
                doc.getReviewStatus(),
                doc.getReviewerId(),
                effectiveTime,
                DateTimeUtil.formatDateTime(doc.getCreatedAt()),
                DateTimeUtil.formatDateTime(doc.getUpdatedAt())
        );
    }
}
