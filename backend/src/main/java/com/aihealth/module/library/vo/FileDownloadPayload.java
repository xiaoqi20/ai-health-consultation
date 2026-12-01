package com.aihealth.module.library.vo;

import org.springframework.core.io.Resource;

/**
 * 受鉴权文件下载流封装对象（由 Service 构造、Controller 输出响应头与二进制流）
 *
 * @param resource 文件资源句柄
 * @param fileName 原始文件名
 * @param mimeType 真实 MIME 类型
 * @param fileSize 文件大小（字节）
 * @author xiaoqi
 * @date 2026-12-01
 */
public record FileDownloadPayload(
        Resource resource,
        String fileName,
        String mimeType,
        long fileSize
) {
}
