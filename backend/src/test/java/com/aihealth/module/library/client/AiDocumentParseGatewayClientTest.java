package com.aihealth.module.library.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * 医疗文档多模态解析内部网关客户端单元测试
 *
 * @author xiaoqi
 * @date 2026-12-15
 */
class AiDocumentParseGatewayClientTest {

    private static final String BASE_URL = "http://127.0.0.1:8000";
    private static final String TEST_TOKEN = "unit-test-internal-token";

    private MockRestServiceServer server;
    private AiDocumentParseGatewayClient gatewayClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl(BASE_URL)
                .defaultHeader("X-Internal-Token", TEST_TOKEN);
        server = MockRestServiceServer.bindTo(builder).build();
        gatewayClient = new AiDocumentParseGatewayClient(builder.build());
    }

    @Test
    @DisplayName("触发医疗文档解析应携带 X-Internal-Token 调用 /internal/ai/documents/parse 并正确映射结果")
    void shouldParseDocumentsWithInternalToken() {
        String responseJson = """
                {
                  "status": "SUCCESS",
                  "contentCategory": "LAB_REPORT",
                  "qualityLevel": "GOOD",
                  "examDate": "2026-12-10",
                  "totalPages": 1,
                  "parsedPages": 1,
                  "pageCoverage": "共 1 页，已全部解析",
                  "summaryText": "空腹血糖轻度升高",
                  "formattedText": "【文档类型】检验报告单 | 检查日期：2026-12-10\\n- 空腹血糖：7.1 mmol/L",
                  "guardrailBlocked": false,
                  "guardrailReason": "",
                  "warnings": [],
                  "provider": "openai",
                  "degraded": false
                }
                """;

        server.expect(requestTo(BASE_URL + "/internal/ai/documents/parse"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Token", TEST_TOKEN))
                .andExpect(jsonPath("$.userId").value(101))
                .andExpect(jsonPath("$.docId").value(55))
                .andExpect(jsonPath("$.files[0].filePath").value("/tmp/uploads/library/101/report.pdf"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        DocumentParseGatewayRequest request = new DocumentParseGatewayRequest(
                101L,
                55L,
                "门诊检验单",
                "检验报告",
                "2026-12-10",
                List.of(new DocumentParseGatewayRequest.FileInput(
                        12L, "report.pdf", "/tmp/uploads/library/101/report.pdf", "application/pdf", "pdf"
                )),
                6
        );
        DocumentParseGatewayResponse response = gatewayClient.parseDocuments(request);

        server.verify();
        assertThat(response.status()).isEqualTo("SUCCESS");
        assertThat(response.formattedText()).contains("空腹血糖：7.1 mmol/L");
        assertThat(response.degraded()).isFalse();
    }

    @Test
    @DisplayName("远端文档解析服务返回 500 时应安全降级返回 FAILED 与可读提示")
    void shouldReturnFailedResponseWhenRemoteErrors() {
        server.expect(requestTo(BASE_URL + "/internal/ai/documents/parse"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withServerError());

        DocumentParseGatewayRequest request = new DocumentParseGatewayRequest(
                101L,
                66L,
                "检验单",
                "检验报告",
                "2026-12-10",
                List.of(new DocumentParseGatewayRequest.FileInput(
                        13L, "scan.png", "/tmp/uploads/library/101/scan.png", "image/png", "png"
                )),
                6
        );
        DocumentParseGatewayResponse response = gatewayClient.parseDocuments(request);

        server.verify();
        assertThat(response.status()).isEqualTo("FAILED");
        assertThat(response.degraded()).isTrue();
        assertThat(response.formattedText()).contains("文档解析服务暂时不可用");
    }
}
