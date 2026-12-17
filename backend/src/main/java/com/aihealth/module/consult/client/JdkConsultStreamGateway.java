package com.aihealth.module.consult.client;

import com.aihealth.config.AppProperties;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * 基于 JDK HttpClient 的 AI 文本流式问诊网关实现
 *
 * @author xiaoqi
 * @date 2026-12-16
 */
@Component
public class JdkConsultStreamGateway implements ConsultStreamGateway {

    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public JdkConsultStreamGateway(AppProperties appProperties, ObjectMapper objectMapper) {
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofMillis(Math.max(1000, appProperties.getAi().getConnectTimeoutMs())))
                .build();
    }

    /**
     * 向 ai-service 建立文本流式问诊连接
     *
     * @param request 内部网关请求
     * @return 上游流式响应句柄
     * @throws Exception 连接或序列化异常
     * @author xiaoqi
     * @date 2026-12-16
     */
    @Override
    public UpstreamStream open(AiConsultGatewayRequest request) throws Exception {
        String baseUrl = appProperties.getAi().getServiceUrl();
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "http://127.0.0.1:8000";
        }
        String uri = baseUrl.trim().replaceAll("/+$", "") + "/internal/ai/consult/stream";
        String token = appProperties.getAi().getInternalToken() == null
                ? ""
                : appProperties.getAi().getInternalToken().trim();
        HttpRequest httpRequest = HttpRequest.newBuilder(URI.create(uri))
                .timeout(Duration.ofSeconds(30))
                .header("X-Internal-Token", token)
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(
                        objectMapper.writeValueAsString(request), StandardCharsets.UTF_8))
                .build();
        HttpResponse<InputStream> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofInputStream());
        InputStream body = response.body();
        return new JdkUpstreamStream(
                response.statusCode(),
                response.headers().firstValue("Content-Type").orElse(""),
                new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8)),
                body
        );
    }

    /**
     * JDK 上游流式响应句柄
     *
     * @author xiaoqi
     * @date 2026-12-16
     */
    private static final class JdkUpstreamStream implements UpstreamStream {

        private final int statusCode;
        private final String contentType;
        private final BufferedReader reader;
        private final InputStream body;

        private JdkUpstreamStream(int statusCode, String contentType, BufferedReader reader, InputStream body) {
            this.statusCode = statusCode;
            this.contentType = contentType;
            this.reader = reader;
            this.body = body;
        }

        @Override
        public int statusCode() {
            return statusCode;
        }

        @Override
        public String contentType() {
            return contentType;
        }

        @Override
        public BufferedReader reader() {
            return reader;
        }

        @Override
        public void close() {
            try {
                body.close();
            } catch (Exception ignored) {
                // 上游已断开时忽略关闭异常
            }
        }
    }
}
