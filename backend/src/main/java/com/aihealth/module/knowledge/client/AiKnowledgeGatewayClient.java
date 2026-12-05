package com.aihealth.module.knowledge.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * RAG 医学知识库内部网关客户端（复用 RestClient 携带 X-Internal-Token 代理调用 Python ai-service）
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@Slf4j
@Component
public class AiKnowledgeGatewayClient {

    /** 失败原因最大保存长度 */
    private static final int MAX_ERROR_LEN = 480;

    private final RestClient aiServiceRestClient;

    public AiKnowledgeGatewayClient(@Qualifier("aiServiceRestClient") RestClient aiServiceRestClient) {
        this.aiServiceRestClient = aiServiceRestClient;
    }

    /**
     * 触发 AI 服务解析切片并幂等写入医学知识库向量索引
     *
     * @param request 知识库文档解析与入库请求
     * @return 入库响应结果（网络或远端异常时统一返回 FAILED 与可读原因）
     * @author xiaoqi
     * @date 2026-12-05
     */
    public RagDocIndexGatewayResponse indexDoc(RagDocIndexGatewayRequest request) {
        try {
            RagDocIndexGatewayResponse remote = aiServiceRestClient.post()
                    .uri("/internal/rag/docs")
                    .body(request)
                    .retrieve()
                    .body(RagDocIndexGatewayResponse.class);
            if (remote != null && remote.indexStatus() != null && !remote.indexStatus().isBlank()) {
                int count = remote.chunkCount() == null ? 0 : Math.max(0, remote.chunkCount());
                String msg = remote.message() == null ? "" : truncateError(remote.message());
                return new RagDocIndexGatewayResponse(request.docId(), count, remote.indexStatus(), msg);
            }
            log.warn("ai-service 知识库入库响应不完整: docId={}", request.docId());
            return new RagDocIndexGatewayResponse(
                    request.docId(),
                    0,
                    "FAILED",
                    "AI 知识库入库服务返回结构异常，请检查 ai-service 日志后重试"
            );
        } catch (Exception ex) {
            log.warn("调用 ai-service 知识库入库接口失败: docId={}, reason={}", request.docId(), ex.getMessage());
            return new RagDocIndexGatewayResponse(
                    request.docId(),
                    0,
                    "FAILED",
                    truncateError("调用向量入库服务失败：" + safeReason(ex.getMessage()))
            );
        }
    }

    /**
     * 通知 AI 服务按文档标识精准清理对应向量索引切片
     *
     * @param docId 知识库文档唯一标识
     * @return 索引清理结果
     * @author xiaoqi
     * @date 2026-12-05
     */
    public DeleteIndexResult deleteDocIndex(Long docId) {
        try {
            RagDocDeleteGatewayResponse remote = aiServiceRestClient.delete()
                    .uri("/internal/rag/docs/{docId}", docId)
                    .retrieve()
                    .body(RagDocDeleteGatewayResponse.class);
            if (remote != null) {
                int deletedCount = remote.deletedCount() == null ? 0 : Math.max(0, remote.deletedCount());
                String status = (remote.status() == null || remote.status().isBlank()) ? "DELETED" : remote.status();
                return new DeleteIndexResult(true, deletedCount, status);
            }
            log.warn("ai-service 知识库删除索引返回空响应: docId={}", docId);
            return new DeleteIndexResult(false, 0, "AI 服务清理向量索引返回空响应");
        } catch (Exception ex) {
            log.warn("调用 ai-service 清理向量索引失败: docId={}, reason={}", docId, ex.getMessage());
            return new DeleteIndexResult(false, 0, truncateError("清理向量索引失败：" + safeReason(ex.getMessage())));
        }
    }

    /**
     * 安全截取异常描述，防止写入过长文本导致落库失败
     *
     * @param raw 原始异常消息
     * @return 截断后的错误文本
     * @author xiaoqi
     * @date 2026-12-05
     */
    private String truncateError(String raw) {
        if (raw == null || raw.isBlank()) {
            return "未知异常";
        }
        String normalized = raw.replaceAll("[\\r\\n]+", " ").trim();
        if (normalized.length() <= MAX_ERROR_LEN) {
            return normalized;
        }
        return normalized.substring(0, MAX_ERROR_LEN) + "...";
    }

    /**
     * 兜底处理空异常消息
     *
     * @param message 异常消息
     * @return 非空可读消息
     * @author xiaoqi
     * @date 2026-12-05
     */
    private String safeReason(String message) {
        return (message == null || message.isBlank()) ? "服务连接超时或暂不可用" : message;
    }

    /**
     * 清理向量索引调用结果视图
     *
     * @param success      是否成功清理远端索引
     * @param deletedCount 清理的向量切片数
     * @param message      结果状态或失败说明
     * @author xiaoqi
     * @date 2026-12-05
     */
    public record DeleteIndexResult(
            boolean success,
            int deletedCount,
            String message
    ) {
    }
}
