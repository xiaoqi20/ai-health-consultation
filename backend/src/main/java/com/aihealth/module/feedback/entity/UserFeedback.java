package com.aihealth.module.feedback.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户意见反馈领域实体
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("user_feedback")
public class UserFeedback {

    /** 反馈主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 提交反馈的患者用户 ID */
    private Long userId;

    /** 反馈正文内容 */
    private String content;

    /** 可选联系方式 */
    private String contact;

    /** 处理状态：PENDING 待处理 / PROCESSING 处理中 / RESOLVED 已处理 */
    private String status;

    /** 管理员处理回复 */
    private String adminReply;

    /** 处理管理员 ID */
    private Long handledBy;

    /** 处理完成时间 */
    private LocalDateTime handledAt;

    /** 提交时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /**
     * 初始化新建反馈实体状态与默认字段
     *
     * @param ownerId        提交用户 ID
     * @param trimmedContent 清洗后的反馈正文
     * @param trimmedContact 清洗后的联系方式
     * @param now            当前时间
     * @author xiaoqi
     * @date 2026-12-05
     */
    public void initOnCreate(Long ownerId, String trimmedContent, String trimmedContact, LocalDateTime now) {
        this.userId = ownerId;
        this.content = trimmedContent;
        this.contact = trimmedContact;
        this.status = "PENDING";
        this.adminReply = null;
        this.handledBy = null;
        this.handledAt = null;
        this.createdAt = now;
        this.updatedAt = now;
    }
}
