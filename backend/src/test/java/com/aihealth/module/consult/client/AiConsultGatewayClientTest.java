package com.aihealth.module.consult.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.config.AppProperties;
import com.aihealth.module.consult.client.AiConsultGatewayRequest.DocContext;
import com.aihealth.module.consult.client.AiConsultGatewayRequest.FileContext;
import com.aihealth.module.consult.client.AiConsultGatewayRequest.HistoryItem;
import com.aihealth.module.consult.client.AiConsultGatewayRequest.ProfileSummary;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * AI 问诊内部网关客户端单元测试（校验路由分流、内部令牌透传、知识库引用反序列化、瞬时故障重试及降级策略）
 *
 * @author xiaoqi
 * @date 2026-12-04
 */
class AiConsultGatewayClientTest {

    private static final String BASE_URL = "http://127.0.0.1:8000";
    private static final String TEST_TOKEN = "unit-test-internal-token";

    private AppProperties appProperties;
    private MockRestServiceServer server;
    private AiConsultGatewayClient gatewayClient;

    @BeforeEach
    void setUp() {
        appProperties = new AppProperties();
        appProperties.getAi().setServiceUrl(BASE_URL);
        appProperties.getAi().setInternalToken(TEST_TOKEN);
        appProperties.getAi().setProvider("rag");
        appProperties.getAi().setFallbackEnabled(true);

        RestClient.Builder builder = RestClient.builder()
                .baseUrl(BASE_URL)
                .defaultHeader("X-Internal-Token", TEST_TOKEN);
        server = MockRestServiceServer.bindTo(builder).build();
        gatewayClient = new AiConsultGatewayClient(builder.build(), appProperties);
    }

    @Test
    @DisplayName("普通问答模式应携带 X-Internal-Token 调用 /internal/ai/consult 并解析 KNOWLEDGE 引用")
    void shouldCallConsultEndpointWithTokenAndParseKnowledgeReference() {
        String responseJson = """
                {
                  "replyType": "ANALYSIS",
                  "answerText": "居家测量血压建议安静休息 5 分钟后坐位测量。",
                  "summaryCard": {
                    "title": "健康参考分析",
                    "focusPoints": ["固定早晚监测并记录"],
                    "references": [
                      {"sourceType": "KNOWLEDGE", "sourceId": 1001, "title": "成人高血压居家监测与生活方式参考指南"}
                    ],
                    "nextStepActions": ["NEARBY_HOSPITAL", "EXP_CONSULT"],
                    "visitAdvice": "如持续波动建议预约心内科复查。",
                    "urgentNotice": ""
                  },
                  "urgentNotice": "",
                  "disclaimer": "以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。",
                  "provider": "rag",
                  "degraded": false
                }
                """;

        server.expect(requestTo(BASE_URL + "/internal/ai/consult"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Token", TEST_TOKEN))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        AiConsultGatewayRequest request = buildSampleRequest("GENERAL_QA");
        AiConsultGatewayResponse response = gatewayClient.consult(request);

        server.verify();
        assertThat(response.replyType()).isEqualTo("ANALYSIS");
        assertThat(response.provider()).isEqualTo("rag");
        assertThat(response.degraded()).isFalse();
        assertThat(response.urgentNotice()).isEmpty();
        assertThat(response.summaryCard().references())
                .hasSize(1)
                .first()
                .satisfies(ref -> {
                    assertThat(ref.sourceType()).isEqualTo("KNOWLEDGE");
                    assertThat(ref.sourceId()).isEqualTo(1001L);
                });
    }

    @Test
    @DisplayName("远端返回 TEXT 且 summaryCard 为 null 时应直接放行，不得误判为不完整降级")
    void shouldAcceptPlainTextReplyWithoutSummaryCard() {
        String responseJson = """
                {
                  "replyType": "TEXT",
                  "answerText": "感冒期间通常可以适量吃煮鸡蛋补充蛋白质。",
                  "summaryCard": null,
                  "urgentNotice": "",
                  "disclaimer": "以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。",
                  "provider": "rag",
                  "degraded": false
                }
                """;

        server.expect(requestTo(BASE_URL + "/internal/ai/consult"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Token", TEST_TOKEN))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        AiConsultGatewayRequest request = new AiConsultGatewayRequest(
                1001L, "GENERAL_QA", "感冒期间可以吃鸡蛋吗？", List.of(), null, List.of(), List.of()
        );
        AiConsultGatewayResponse response = gatewayClient.consult(request);

        server.verify();
        assertThat(response.replyType()).isEqualTo("TEXT");
        assertThat(response.summaryCard()).isNull();
        assertThat(response.urgentNotice()).isEmpty();
        assertThat(response.degraded()).isFalse();
        assertThat(response.answerText()).contains("煮鸡蛋");
    }

    @Test
    @DisplayName("病历分析模式 RECORD_ANALYSIS 应路由至 /internal/ai/analyze-record")
    void shouldRouteRecordAnalysisToAnalyzeRecordEndpoint() {
        String responseJson = """
                {
                  "replyType": "ANALYSIS",
                  "answerText": "已围绕体检报告与附件进行参考梳理，具体指标需由接诊医生结合原件评估。",
                  "summaryCard": {
                    "title": "病历资料参考梳理",
                    "focusPoints": ["携完整化验单原件复诊"],
                    "references": [
                      {"sourceType": "LIBRARY_DOC", "sourceId": 12, "title": "近期体检报告"},
                      {"sourceType": "UPLOAD_FILE", "sourceId": 88, "title": "report.pdf"}
                    ],
                    "nextStepActions": ["NEARBY_HOSPITAL", "EXP_CONSULT"],
                    "visitAdvice": "建议携原件预约内分泌科复诊。",
                    "urgentNotice": ""
                  },
                  "urgentNotice": "",
                  "disclaimer": "以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。",
                  "provider": "rag",
                  "degraded": false
                }
                """;

        server.expect(requestTo(BASE_URL + "/internal/ai/analyze-record"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Token", TEST_TOKEN))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        AiConsultGatewayRequest request = buildSampleRequest("RECORD_ANALYSIS");
        AiConsultGatewayResponse response = gatewayClient.consult(request);

        server.verify();
        assertThat(response.replyType()).isEqualTo("ANALYSIS");
        assertThat(response.summaryCard().title()).isEqualTo("病历资料参考梳理");
        assertThat(response.summaryCard().references()).hasSize(2);
    }

    @Test
    @DisplayName("远端服务返回 500 时：共尝试两次，开启降级返回纯文本安全提示且不出伪造卡片，关闭降级抛出业务异常")
    void shouldFallbackOrThrowWhenRemoteErrors() {
        server.expect(requestTo(BASE_URL + "/internal/ai/consult"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withServerError());
        server.expect(requestTo(BASE_URL + "/internal/ai/consult"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withServerError());

        AiConsultGatewayResponse fallbackResp = gatewayClient.consult(buildSampleRequest("GENERAL_QA"));
        server.verify();
        assertThat(fallbackResp.degraded()).isTrue();
        assertThat(fallbackResp.provider()).isEqualTo("fallback");
        assertThat(fallbackResp.replyType()).isEqualTo("TEXT");
        assertThat(fallbackResp.summaryCard()).isNull();
        assertThat(fallbackResp.disclaimer()).isEqualTo(AiConsultGatewayClient.STANDARD_DISCLAIMER);

        server.reset();
        appProperties.getAi().setFallbackEnabled(false);
        server.expect(requestTo(BASE_URL + "/internal/ai/consult"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withServerError());
        server.expect(requestTo(BASE_URL + "/internal/ai/consult"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withServerError());

        assertThatThrownBy(() -> gatewayClient.consult(buildSampleRequest("GENERAL_QA")))
                .isInstanceOf(BusinessException.class);
        server.verify();
    }

    @Test
    @DisplayName("首次响应为异常内容类型时应自动重试一次并返回远端结果")
    void shouldRetryOnceWhenFirstResponseIsNotJson() {
        String responseJson = """
                {
                  "replyType": "TEXT",
                  "answerText": "健康参考答复",
                  "summaryCard": null,
                  "urgentNotice": "",
                  "disclaimer": "以上内容仅供健康参考。",
                  "provider": "rag",
                  "degraded": false
                }
                """;

        server.expect(requestTo(BASE_URL + "/internal/ai/consult"))
                .andRespond(withSuccess("not-a-json", MediaType.APPLICATION_OCTET_STREAM));
        server.expect(requestTo(BASE_URL + "/internal/ai/consult"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        AiConsultGatewayResponse response = gatewayClient.consult(buildSampleRequest("GENERAL_QA"));

        assertThat(response.replyType()).isEqualTo("TEXT");
        assertThat(response.summaryCard()).isNull();
        assertThat(response.answerText()).isEqualTo("健康参考答复");
        assertThat(response.degraded()).isFalse();
        server.verify();
    }

    @Test
    @DisplayName("4xx 配置类错误不应重试，直接按配置降级")
    void shouldNotRetryOnClientError() {
        server.expect(requestTo(BASE_URL + "/internal/ai/consult"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        AiConsultGatewayResponse response = gatewayClient.consult(buildSampleRequest("GENERAL_QA"));

        server.verify();
        assertThat(response.degraded()).isTrue();
        assertThat(response.provider()).isEqualTo("fallback");
        assertThat(response.replyType()).isEqualTo("TEXT");
        assertThat(response.summaryCard()).isNull();
    }

    @Test
    @DisplayName("provider 为 mock 时按意图分流：普通科普返回 TEXT 无卡片，完整症状分析返回 ANALYSIS 含卡片")
    void shouldUseLocalMockWithoutRemoteHttpCall() {
        appProperties.getAi().setProvider("mock");

        AiConsultGatewayRequest plainReq = new AiConsultGatewayRequest(
                1001L, "GENERAL_QA", "感冒期间可以吃鸡蛋吗？", List.of(), null, List.of(), List.of()
        );
        AiConsultGatewayResponse plainResp = gatewayClient.consult(plainReq);
        server.verify();
        assertThat(plainResp.provider()).isEqualTo("mock");
        assertThat(plainResp.replyType()).isEqualTo("TEXT");
        assertThat(plainResp.summaryCard()).isNull();
        assertThat(plainResp.urgentNotice()).isEmpty();

        AiConsultGatewayResponse mockResp = gatewayClient.consult(buildSampleRequest("SYMPTOM_ANALYSIS"));
        server.verify();
        assertThat(mockResp.provider()).isEqualTo("mock");
        assertThat(mockResp.degraded()).isFalse();
        assertThat(mockResp.replyType()).isEqualTo("ANALYSIS");
        assertThat(mockResp.summaryCard().references()).hasSize(3);
    }

    @Test
    @DisplayName("本地 mock 模式下传入空档案或仅含 UNKNOWN 占位值时不生成 PROFILE 引用")
    void shouldNotAddProfileReferenceForEmptyOrPlaceholderProfile() {
        appProperties.getAi().setProvider("mock");

        AiConsultGatewayRequest emptyProfileReq = new AiConsultGatewayRequest(
                1002L,
                "GENERAL_QA",
                "请帮我综合分析最近总是犯困要注意什么？",
                List.of(),
                new ProfileSummary("UNKNOWN", "UNKNOWN", "", "", List.of(), List.of(), List.of()),
                List.of(),
                List.of()
        );

        AiConsultGatewayResponse mockResp = gatewayClient.consult(emptyProfileReq);
        server.verify();
        assertThat(mockResp.replyType()).isEqualTo("ANALYSIS");
        assertThat(mockResp.summaryCard().references())
                .extracting("sourceType")
                .doesNotContain("PROFILE");
    }

    private AiConsultGatewayRequest buildSampleRequest(String sessionType) {
        return new AiConsultGatewayRequest(
                1001L,
                sessionType,
                "最近测量血压偏高，平时居家监测要注意什么？",
                List.of(new HistoryItem("user", "前两天头晕")),
                new ProfileSummary("男", "O型", "175", "72", List.of("青霉素"), List.of("高血压"), List.of()),
                List.of(new DocContext(12L, "近期体检报告", "体检报告", "2026-11-20", "血压波动")),
                List.of(new FileContext(88L, "report.pdf", "application/pdf"))
        );
    }
}
