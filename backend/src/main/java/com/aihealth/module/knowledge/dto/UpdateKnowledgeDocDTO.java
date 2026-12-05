package com.aihealth.module.knowledge.dto;

import com.aihealth.module.knowledge.enums.KnowledgeCategory;
import com.aihealth.module.knowledge.enums.KnowledgeReviewStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 编辑医学知识库文档元信息与审校状态入参
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@Data
public class UpdateKnowledgeDocDTO {

    /** 文档标题 */
    @NotBlank(message = "文档标题不能为空")
    @Size(max = 200, message = "文档标题不能超过 200 个字符")
    private String title;

    /** 医学分类标签（内科 / 慢病 / 用药安全 / 急诊提示） */
    @NotBlank(message = "医学分类不能为空")
    @Size(max = 64, message = "医学分类长度不能超过 64 个字符")
    private String category;

    /** 权威出处或参考指南 */
    @Size(max = 128, message = "权威出处不能超过 128 个字符")
    private String source;

    /** 文档内容版本号 */
    @NotBlank(message = "内容版本号不能为空")
    @Size(max = 32, message = "版本号长度不能超过 32 个字符")
    private String version;

    /** 内容审校状态（DRAFT / APPROVED / ARCHIVED） */
    @NotBlank(message = "审校状态不能为空")
    @Size(max = 20, message = "审校状态长度不能超过 20 个字符")
    private String reviewStatus;

    /**
     * 规范化文本空白、可选出处及枚举编码，便于通过 BeanCopyUtil 直接拷贝至持久化实体
     *
     * @author xiaoqi
     * @date 2026-12-05
     */
    public void normalize() {
        this.title = this.title == null ? "" : this.title.trim();
        this.category = KnowledgeCategory.fromLabelOrThrow(this.category).getLabel();
        this.source = (this.source == null || this.source.isBlank()) ? "" : this.source.trim();
        this.version = this.version == null ? "v1.0" : this.version.trim();
        this.reviewStatus = KnowledgeReviewStatus.fromCodeOrThrow(this.reviewStatus).getCode();
    }
}
