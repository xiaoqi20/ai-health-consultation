package com.aihealth.module.consult.ws;

import com.aihealth.config.AppProperties;
import com.aihealth.security.JwtAuthenticationFilter;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.LoginUser;
import com.aihealth.security.TokenBlacklistStore;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 流式语音 WebSocket 握手鉴权拦截器：优先从 Authorization 头读取 JWT，兜底从查询参数读取，严禁打印完整查询参数与令牌
 *
 * @author xiaoqi
 * @date 2026-12-07
 */
@Slf4j
@Component
public class VoiceStreamHandshakeInterceptor implements HandshakeInterceptor {

    /** 握手属性键：当前认证通过的患者用户 ID */
    public static final String ATTR_USER_ID = "userId";

    private static final String ROLE_USER = "ROLE_USER";

    private final AppProperties appProperties;
    private final JwtTokenProvider jwtTokenProvider;
    private final TokenBlacklistStore tokenBlacklistStore;

    public VoiceStreamHandshakeInterceptor(
            AppProperties appProperties,
            JwtTokenProvider jwtTokenProvider,
            TokenBlacklistStore tokenBlacklistStore
    ) {
        this.appProperties = appProperties;
        this.jwtTokenProvider = jwtTokenProvider;
        this.tokenBlacklistStore = tokenBlacklistStore;
    }

    /**
     * 握手前校验流式语音开关、患者 JWT 有效性及黑名单吊销状态
     *
     * @param request    HTTP 握手请求
     * @param response   HTTP 握手响应
     * @param wsHandler  目标 WebSocket 处理器
     * @param attributes 会话属性容器
     * @return 校验通过返回 true，否则设置拒绝状态码并返回 false
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Override
    public boolean beforeHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Map<String, Object> attributes
    ) {
        // 1、流式开关关闭时拒绝握手，引导客户端回退整段转写
        if (!appProperties.getAi().isVoiceStreamEnabled()) {
            response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
            return false;
        }

        // 2、优先解析 Authorization: Bearer 头，缺失时以 URL token 查询参数兜底（不记明文）
        String token = JwtAuthenticationFilter.resolveBearerToken(
                request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION)
        );
        if (token == null) {
            String queryToken = UriComponentsBuilder.fromUri(request.getURI())
                    .build()
                    .getQueryParams()
                    .getFirst("token");
            if (queryToken != null && !queryToken.isBlank()) {
                token = queryToken.trim();
            }
        }
        if (token == null) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }

        // 3、验证 JWT 签名、黑名单撤销态与患者角色归属
        Optional<LoginUser> parsed = jwtTokenProvider.parseToken(token);
        if (parsed.isEmpty() || tokenBlacklistStore.isRevoked(token)) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }

        LoginUser loginUser = parsed.get();
        if (!ROLE_USER.equals(loginUser.role()) || loginUser.userId() == null) {
            response.setStatusCode(HttpStatus.FORBIDDEN);
            return false;
        }

        attributes.put(ATTR_USER_ID, loginUser.userId());
        return true;
    }

    @Override
    public void afterHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Exception exception
    ) {
        // 握手后无需额外处理
    }
}
