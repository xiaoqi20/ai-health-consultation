package com.aihealth.config;

import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 内部跨服务 HTTP 客户端配置（仅用于代理调用 Python ai-service）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Configuration
public class RestClientConfig {

    /**
     * 构造指向 ai-service 的 RestClient，统一配置连接/读取超时与 X-Internal-Token 请求头
     *
     * @param appProperties 全局业务配置
     * @return 配置完毕的 RestClient
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Bean("aiServiceRestClient")
    public RestClient aiServiceRestClient(AppProperties appProperties) {
        AppProperties.Ai aiProps = appProperties.getAi();
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(Math.max(1000, aiProps.getConnectTimeoutMs())));
        requestFactory.setReadTimeout(Duration.ofMillis(Math.max(3000, aiProps.getReadTimeoutMs())));

        String baseUrl = aiProps.getServiceUrl() == null || aiProps.getServiceUrl().isBlank()
                ? "http://127.0.0.1:8000"
                : aiProps.getServiceUrl().trim();
        String token = aiProps.getInternalToken() == null ? "" : aiProps.getInternalToken().trim();

        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .defaultHeader("X-Internal-Token", token)
                .build();
    }
}
