package com.aihealth.module.feedback.vo;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 患者端意见反馈详情与列表视图
 *
 * @param id           反馈主键 ID
 * @param content      反馈正文内容
 * @param contact      可选联系方式
 * @param status       处理状态编码（PENDING / PROCESSING / RESOLVED）
 * @param statusLabel  处理状态中文名称
 * @param adminReply   管理员处理回复
 * @param imageFileIds 关联图片附件 ID 列表
 * @param handledAt    处理完成时间
 * @param createdAt    提交时间
 * @author xiaoqi
 * @date 2026-12-05
 */
public record UserFeedbackVO(
        Long id,
        String content,
        String contact,
        String status,
        String statusLabel,
        String adminReply,
        List<Long> imageFileIds,
        LocalDateTime handledAt,
        LocalDateTime createdAt
) {
}
