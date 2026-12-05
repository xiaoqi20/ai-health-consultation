package com.aihealth.module.feedback.vo;

import java.time.LocalDateTime;

/**
 * 反馈图片附件上传结果视图
 *
 * @param fileId       附件主键 ID
 * @param originalName 原始文件名
 * @param fileExt      文件扩展名
 * @param mimeType     媒体类型
 * @param fileSize     文件大小（字节）
 * @param createdAt    上传时间
 * @author xiaoqi
 * @date 2026-12-05
 */
public record FeedbackFileVO(
        Long fileId,
        String originalName,
        String fileExt,
        String mimeType,
        Long fileSize,
        LocalDateTime createdAt
) {
}
