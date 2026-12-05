package com.aihealth.module.knowledge.client;

/**
 * 调用 AI 服务执行医学知识库文档解析切片与向量入库的请求载体
 *
 * @param docId     知识库文档唯一标识
 * @param title     文档标题
 * @param category  医学分类标签
 * @param source    权威出处或参考指南名称
 * @param version   文档内容版本号
 * @param fileExt   原始文档格式（pdf / txt / md）
 * @param filePath  受保护本地目录中的文档绝对路径
 * @param rawText   可选纯文本直传正文（文件模式传 null）
 * @param updatedAt 文档最新更新时间字符串
 * @author xiaoqi
 * @date 2026-12-05
 */
public record RagDocIndexGatewayRequest(
        Long docId,
        String title,
        String category,
        String source,
        String version,
        String fileExt,
        String filePath,
        String rawText,
        String updatedAt
) {
}
