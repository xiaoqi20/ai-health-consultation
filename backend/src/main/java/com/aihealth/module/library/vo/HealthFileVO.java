package com.aihealth.module.library.vo;

/**
 * 资料附件信息视图
 *
 * @param fileId     附件主键 ID
 * @param fileName   原始文件名
 * @param fileType   标准化扩展名（pdf / jpg / png）
 * @param mimeType   真实 MIME 类型
 * @param fileSize   文件字节大小
 * @param previewUrl 受 JWT 保护的预览下载接口路径
 * @author xiaoqi
 * @date 2026-12-01
 */
public record HealthFileVO(
        Long fileId,
        String fileName,
        String fileType,
        String mimeType,
        Long fileSize,
        String previewUrl
) {
}
