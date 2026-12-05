package com.aihealth.module.knowledge.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.aihealth.module.knowledge.client.AiKnowledgeGatewayClient.DeleteIndexResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * RAG 医学知识库内部网关客户端单元测试（校验内部令牌透传、契约字段映射与远端异常安全降级）
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
class AiKnowledgeGatewayClientTest {

    private static final String BASE_URL = "http://127.0.0.1:8000";
    private static final String TEST_TOKEN = "unit-test-internal-token";

    private MockRestServiceServer server;
    private AiKnowledgeGatewayClient gatewayClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl(BASE_URL)
                .defaultHeader("X-Internal-Token", TEST_TOKEN);
        server = MockRestServiceServer.bindTo(builder).build();
        gatewayClient = new AiKnowledgeGatewayClient(builder.build());
    }

    @Test
    @DisplayName("触发向量入库应携带 X-Internal-Token 调用 /internal/rag/docs 并正确解析切片结果")
    void shouldIndexDocWithInternalTokenAndCamelCasePayload() {
        String responseJson = """
                {
                  "docId": 101,
                  "chunkCount": 14,
                  "indexStatus": "INDEXED",
                  "message": "成功切片并入库 14 个医学知识片段"
                }
                """;

        server.expect(requestTo(BASE_URL + "/internal/rag/docs"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Token", TEST_TOKEN))
                .andExpect(jsonPath("$.docId").value(101))
                .andExpect(jsonPath("$.fileExt").value("md"))
                .andExpect(jsonPath("$.filePath").value("C:/uploads/knowledge/20261205/doc.md"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        RagDocIndexGatewayRequest request = new RagDocIndexGatewayRequest(
                101L,
                "高血压居家监测指南",
                "慢病",
                "基层指南",
                "v1.0",
                "md",
                "C:/uploads/knowledge/20261205/doc.md",
                null,
                "2026-12-05 10:00:00"
        );
        RagDocIndexGatewayResponse response = gatewayClient.indexDoc(request);

        server.verify();
        assertThat(response.docId()).isEqualTo(101L);
        assertThat(response.indexStatus()).isEqualTo("INDEXED");
        assertThat(response.chunkCount()).isEqualTo(14);
    }

    @Test
    @DisplayName("清理向量索引应携带 X-Internal-Token 调用 DELETE /internal/rag/docs/{docId}")
    void shouldDeleteDocIndexWithInternalToken() {
        String responseJson = """
                {
                  "docId": 101,
                  "deletedCount": 14,
                  "status": "DELETED"
                }
                """;

        server.expect(requestTo(BASE_URL + "/internal/rag/docs/101"))
                .andExpect(method(HttpMethod.DELETE))
                .andExpect(header("X-Internal-Token", TEST_TOKEN))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        DeleteIndexResult result = gatewayClient.deleteDocIndex(101L);

        server.verify();
        assertThat(result.success()).isTrue();
        assertThat(result.deletedCount()).isEqualTo(14);
        assertThat(result.message()).isEqualTo("DELETED");
    }

    @Test
    @DisplayName("远端服务返回 500 时：入库返回 FAILED 状态与原因，删除索引返回失败标记")
    void shouldReturnFailedStatusWhenRemoteServerErrors() {
        server.expect(requestTo(BASE_URL + "/internal/rag/docs"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withServerError());

        RagDocIndexGatewayResponse indexResp = gatewayClient.indexDoc(new RagDocIndexGatewayRequest(
                202L, "糖尿病饮食", "慢病", "", "v1.0", "txt", "/tmp/a.txt", null, "2026-12-05 10:00:00"
        ));
        server.verify();
        assertThat(indexResp.indexStatus()).isEqualTo("FAILED");
        assertThat(indexResp.chunkCount()).isEqualTo(0);
        assertThat(indexResp.message()).contains("调用向量入库服务失败");

        server.reset();
        server.expect(requestTo(BASE_URL + "/internal/rag/docs/202"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withServerError());

        DeleteIndexResult deleteResp = gatewayClient.deleteDocIndex(202L);
        server.verify();
        assertThat(deleteResp.success()).isFalse();
        assertThat(deleteResp.message()).contains("清理向量索引失败");
    }
}
