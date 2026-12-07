package com.aihealth.module.consult.ws;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

/**
 * AI 问诊流式语音 WebSocket 端点注册与缓冲区配置
 *
 * @author xiaoqi
 * @date 2026-12-07
 */
@Configuration
@EnableWebSocket
public class VoiceStreamWebSocketConfig implements WebSocketConfigurer {

    private final VoiceStreamProxyHandler voiceStreamProxyHandler;
    private final VoiceStreamHandshakeInterceptor voiceStreamHandshakeInterceptor;

    public VoiceStreamWebSocketConfig(
            VoiceStreamProxyHandler voiceStreamProxyHandler,
            VoiceStreamHandshakeInterceptor voiceStreamHandshakeInterceptor
    ) {
        this.voiceStreamProxyHandler = voiceStreamProxyHandler;
        this.voiceStreamHandshakeInterceptor = voiceStreamHandshakeInterceptor;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(voiceStreamProxyHandler, "/ws/app/consult/voice/stream")
                .addInterceptors(voiceStreamHandshakeInterceptor)
                .setAllowedOriginPatterns("*");
    }

    /**
     * 配置 WebSocket 容器单帧最大缓冲区为 64KB，满足微信小程序 PCM 音频帧分片接收需求
     *
     * @return 容器缓冲区配置 Bean
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Bean
    public ServletServerContainerFactoryBean createWebSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(64 * 1024);
        container.setMaxBinaryMessageBufferSize(64 * 1024);
        return container;
    }
}
