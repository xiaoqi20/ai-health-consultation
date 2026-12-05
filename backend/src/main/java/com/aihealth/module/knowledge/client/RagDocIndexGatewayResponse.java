package com.aihealth.module.knowledge.client;

/**
 * AI 服务返回的医学知识库文档切片与向量入库响应载体
 *
 * @param docId       知识库文档唯一标识
 * @param chunkCount  成功写入向量库的切片数量
 * @param indexStatus 本次入库结果状态（INDEXED / FAILED）
 * @param message     处理结果摘要或失败原因说明
 * @author xiaoqi
 * @date 2026-12-05
 */
public record RagDocIndexGatewayResponse(
        Long docId,
        Integer chunkCount,
        String indexStatus,
        String message
) {
}
