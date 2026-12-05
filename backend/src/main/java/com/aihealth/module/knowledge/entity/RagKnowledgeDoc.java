package com.aihealth.module.knowledge.entity;

import com.aihealth.module.knowledge.enums.KnowledgeIndexStatus;
import com.aihealth.module.knowledge.enums.KnowledgeReviewStatus;
import com.aihealth.module.knowledge.service.KnowledgeFileStorageService.StoredKnowledgeFile;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * RAG 医学知识库文档持久化实体
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("rag_knowledge_doc")
public class RagKnowledgeDoc {

    /** 知识文档主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 文档标题 */
    private String title;

    /** 医学分类标签 */
    private String category;

    /** 权威出处或参考指南 */
    private String source;

    /** 内容版本号 */
    private String version;

    /** 原始上传文件名 */
    private String fileName;

    /** 受保护目录中的相对存储路径 */
    private String storageKey;

    /** 文档扩展格式（pdf / txt / md） */
    private String fileExt;

    /** 向量切片总数 */
    private Integer chunkCount;

    /** 向量索引状态（PENDING / INDEXING / INDEXED / FAILED） */
    private String indexStatus;

    /** 入库失败原因摘要 */
    private String errorMsg;

    /** 内容审校状态（DRAFT / APPROVED / ARCHIVED） */
    private String reviewStatus;

    /** 审校管理员主键 ID */
    private Long reviewerId;

    /** 内容生效时间 */
    private LocalDateTime effectiveAt;

    /** 上传创建管理员主键 ID */
    private Long createdBy;

    /** 逻辑删除标记（0 未删除，1 已删除） */
    @TableLogic
    private Integer deleted;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 最近更新时间 */
    private LocalDateTime updatedAt;

    /**
     * 绑定本地落盘文件信息并初始化新建文档默认索引态与操作人审计字段
     *
     * @param adminId 当前操作管理员 ID
     * @param stored  已落盘的文件存储元数据
     * @param now     当前操作时间
     * @author xiaoqi
     * @date 2026-12-05
     */
    public void initOnCreate(Long adminId, StoredKnowledgeFile stored, LocalDateTime now) {
        this.fileName = stored.originalName();
        this.storageKey = stored.storageKey();
        this.fileExt = stored.fileExt();
        this.chunkCount = 0;
        this.indexStatus = KnowledgeIndexStatus.PENDING.getCode();
        this.errorMsg = "";
        this.createdBy = adminId;
        this.deleted = 0;
        this.createdAt = now;
        this.updatedAt = now;
        if (KnowledgeReviewStatus.APPROVED.getCode().equals(this.reviewStatus)) {
            this.reviewerId = adminId;
            this.effectiveAt = now;
        }
    }

    /**
     * 按变更后审校状态刷新审校审计人与首次生效时间戳
     *
     * @param adminId              当前操作管理员 ID
     * @param previousReviewStatus 变更前的审校状态编码
     * @param now                  当前操作时间
     * @author xiaoqi
     * @date 2026-12-05
     */
    public void applyReviewAudit(Long adminId, String previousReviewStatus, LocalDateTime now) {
        if (KnowledgeReviewStatus.APPROVED.getCode().equals(this.reviewStatus)) {
            this.reviewerId = adminId;
            if (!KnowledgeReviewStatus.APPROVED.getCode().equals(previousReviewStatus) || this.effectiveAt == null) {
                this.effectiveAt = now;
            }
        }
        this.updatedAt = now;
    }

    /**
     * 切换文档为正在入库状态并清空上一次错误原因
     *
     * @param now 当前操作时间
     * @author xiaoqi
     * @date 2026-12-05
     */
    public void markIndexing(LocalDateTime now) {
        this.indexStatus = KnowledgeIndexStatus.INDEXING.getCode();
        this.errorMsg = "";
        this.updatedAt = now;
    }

    /**
     * 记录文档向量入库成功与最新切片总数
     *
     * @param count 成功写入向量库的切片数量
     * @param now   当前操作时间
     * @author xiaoqi
     * @date 2026-12-05
     */
    public void markIndexed(int count, LocalDateTime now) {
        this.indexStatus = KnowledgeIndexStatus.INDEXED.getCode();
        this.chunkCount = Math.max(0, count);
        this.errorMsg = "";
        this.updatedAt = now;
    }

    /**
     * 记录文档向量入库失败及原因摘要
     *
     * @param reason 失败原因摘要
     * @param now    当前操作时间
     * @author xiaoqi
     * @date 2026-12-05
     */
    public void markIndexFailed(String reason, LocalDateTime now) {
        this.indexStatus = KnowledgeIndexStatus.FAILED.getCode();
        this.chunkCount = 0;
        this.errorMsg = reason;
        this.updatedAt = now;
    }

    /**
     * 清理远端索引后重置文档向量状态为待入库
     *
     * @param now 当前操作时间
     * @author xiaoqi
     * @date 2026-12-05
     */
    public void resetIndexToPending(LocalDateTime now) {
        this.indexStatus = KnowledgeIndexStatus.PENDING.getCode();
        this.chunkCount = 0;
        this.errorMsg = "";
        this.updatedAt = now;
    }
}
