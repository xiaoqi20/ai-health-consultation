package com.aihealth.module.knowledge.client;

/**
 * AI 服务返回的按文档标识清理向量索引响应载体
 *
 * @param docId        已清理索引的知识库文档标识
 * @param deletedCount 清理的向量切片数量
 * @param status       删除操作结果状态
 * @author xiaoqi
 * @date 2026-12-05
 */
public record RagDocDeleteGatewayResponse(
        Long docId,
        Integer deletedCount,
        String status
) {
}
