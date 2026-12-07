package com.aihealth.module.consult.ws;

import static org.assertj.core.api.Assertions.assertThat;

import com.aihealth.config.AppProperties;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.TokenBlacklistStore;
import java.net.URI;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.socket.WebSocketHandler;

/**
 * 流式语音 WebSocket 握手鉴权拦截器测试
 *
 * @author xiaoqi
 * @date 2026-12-07
 */
class VoiceStreamHandshakeInterceptorTest {

    private AppProperties appProperties;
    private JwtTokenProvider jwtTokenProvider;
    private TokenBlacklistStore tokenBlacklistStore;
    private VoiceStreamHandshakeInterceptor interceptor;
    private final WebSocketHandler dummyHandler = new VoiceStreamProxyHandler(
            new AppProperties(), null, new tools.jackson.databind.ObjectMapper());

    @BeforeEach
    void setUp() {
        appProperties = new AppProperties();
        appProperties.getJwt().setSecret("ai-health-unit-test-jwt-secret-key-at-least-32-bytes");
        appProperties.getJwt().setExpireSeconds(3600L);
        appProperties.getAi().setVoiceStreamEnabled(true);
        jwtTokenProvider = new JwtTokenProvider(appProperties);
        tokenBlacklistStore = new TokenBlacklistStore();
        interceptor = new VoiceStreamHandshakeInterceptor(appProperties, jwtTokenProvider, tokenBlacklistStore);
    }

    @Test
    @DisplayName("支持请求头 Bearer 与 query token 鉴权，拒绝黑名单/管理端/未登录及关闭开关时的握手")
    void shouldAuthenticateUserAndRejectInvalidHandshakes() {
        String userToken = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");
        String adminToken = jwtTokenProvider.generateToken(1L, "admin", "ROLE_ADMIN");

        // 1、Header Bearer 校验通过
        MockHttpServletRequest req1 = new MockHttpServletRequest("GET", "/ws/app/consult/voice/stream");
        req1.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + userToken);
        MockHttpServletResponse resp1 = new MockHttpServletResponse();
        Map<String, Object> attrs1 = new HashMap<>();
        assertThat(interceptor.beforeHandshake(
                new ServletServerHttpRequest(req1), new ServletServerHttpResponse(resp1), dummyHandler, attrs1))
                .isTrue();
        assertThat(attrs1.get(VoiceStreamHandshakeInterceptor.ATTR_USER_ID)).isEqualTo(101L);

        // 2、query ?token= 兜底校验通过
        MockHttpServletRequest req2 = new MockHttpServletRequest("GET", "/ws/app/consult/voice/stream");
        req2.setQueryString("token=" + userToken);
        MockHttpServletResponse resp2 = new MockHttpServletResponse();
        Map<String, Object> attrs2 = new HashMap<>();
        assertThat(interceptor.beforeHandshake(
                new ServletServerHttpRequest(req2), new ServletServerHttpResponse(resp2), dummyHandler, attrs2))
                .isTrue();

        // 3、管理端 Token 越权拒绝（403）
        MockHttpServletRequest reqAdmin = new MockHttpServletRequest("GET", "/ws/app/consult/voice/stream");
        reqAdmin.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken);
        MockHttpServletResponse respAdmin = new MockHttpServletResponse();
        assertThat(interceptor.beforeHandshake(
                new ServletServerHttpRequest(reqAdmin), new ServletServerHttpResponse(respAdmin),
                dummyHandler, new HashMap<>()))
                .isFalse();
        assertThat(respAdmin.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());

        // 4、黑名单 Token 拒绝（401）
        tokenBlacklistStore.revoke(userToken, Instant.now().plusSeconds(300));
        MockHttpServletResponse respRevoked = new MockHttpServletResponse();
        assertThat(interceptor.beforeHandshake(
                new ServletServerHttpRequest(req1), new ServletServerHttpResponse(respRevoked),
                dummyHandler, new HashMap<>()))
                .isFalse();
        assertThat(respRevoked.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());

        // 5、流式开关关闭返回 503
        appProperties.getAi().setVoiceStreamEnabled(false);
        MockHttpServletResponse respOff = new MockHttpServletResponse();
        assertThat(interceptor.beforeHandshake(
                new ServletServerHttpRequest(req1), new ServletServerHttpResponse(respOff),
                dummyHandler, new HashMap<>()))
                .isFalse();
        assertThat(respOff.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
    }
}
