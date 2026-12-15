package com.aihealth.module.library.client;

import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * 医疗文档多模态解析内部网关客户端（携带内部令牌代理调用 Python AI 服务）
 *
 * @author xiaoqi
 * @date 2026-12-15
 */
@Slf4j
@Component
public class AiDocumentParseGatewayClient {

    private final RestClient aiServiceRestClient;

    public AiDocumentParseGatewayClient(@Qualifier("aiServiceRestClient") RestClient aiServiceRestClient) {
        this.aiServiceRestClient = aiServiceRestClient;
    }

    /**
     * 调用 AI 服务执行病历与检验单多模态解析（异常时返回可读失败响应，不向业务主流程抛出未捕获异常）
     *
     * @param request 待解析资料及受控附件路径请求
     * @return 文档解析网关响应
     * @author xiaoqi
     * @date 2026-12-15
     */
    public DocumentParseGatewayResponse parseDocuments(DocumentParseGatewayRequest request) {
        try {
            DocumentParseGatewayResponse remote = aiServiceRestClient.post()
                    .uri("/internal/ai/documents/parse")
                    .accept(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(DocumentParseGatewayResponse.class);
            if (remote != null && remote.status() != null && !remote.status().isBlank()) {
                return remote;
            }
            log.warn("AI 文档解析服务返回结构不完整: userId={}, docId={}", request.userId(), request.docId());
            return buildFailedResponse("文档解析服务返回结构异常，请点击重新解析或直接查看原件");
        } catch (Exception ex) {
            log.warn("调用 AI 文档解析服务失败: userId={}, docId={}, reason={}",
                    request.userId(), request.docId(), ex.getMessage());
            return buildFailedResponse("文档解析服务暂时不可用，请点击重新解析或直接查看原件");
        }
    }

    private DocumentParseGatewayResponse buildFailedResponse(String warningMessage) {
        return new DocumentParseGatewayResponse(
                "FAILED",
                "UNKNOWN",
                "UNKNOWN",
                "",
                0,
                0,
                "",
                "",
                warningMessage,
                false,
                "",
                List.of(warningMessage),
                "fallback",
                true
        );
    }
}
