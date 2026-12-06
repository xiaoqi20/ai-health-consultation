package com.aihealth.common.cache;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.config.AppProperties;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.connection.DefaultMessage;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * Redis Pub/Sub 热点缓存失效订阅处理器单元测试
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class HotspotCacheEvictSubscriberTest {

    @Mock
    private ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    @Mock
    private HotspotCacheEvictHandler warningRuleHandler;
    @Mock
    private HotspotCacheEvictHandler dailyTipHandler;

    private HotspotRedisClient hotspotRedisClient;
    private HotspotCacheEvictSubscriber subscriber;

    @BeforeEach
    void setUp() {
        when(warningRuleHandler.cacheName()).thenReturn("warning-rules");
        when(dailyTipHandler.cacheName()).thenReturn("daily-tips");
        hotspotRedisClient = new HotspotRedisClient(redisTemplateProvider, new AppProperties(), new ObjectMapper(), Runnable::run);
        subscriber = new HotspotCacheEvictSubscriber(
                hotspotRedisClient,
                List.of(warningRuleHandler, dailyTipHandler)
        );
    }

    @Test
    @DisplayName("收到其他实例广播时应精准清理目标缓存的本地快照")
    void shouldEvictTargetCacheWhenMessageFromOtherInstance() {
        DefaultMessage msg = new DefaultMessage(
                "aihealth:hotspot:evict".getBytes(StandardCharsets.UTF_8),
                "other-instance-id:warning-rules".getBytes(StandardCharsets.UTF_8)
        );

        subscriber.onMessage(msg, null);

        verify(warningRuleHandler).evictLocalOnly();
        verify(dailyTipHandler, never()).evictLocalOnly();
    }

    @Test
    @DisplayName("收到当前实例自身发出的广播消息或无效消息时应安全跳过")
    void shouldIgnoreSelfBroadcastAndMalformedMessage() {
        HotspotRedisClient spiedClient = mock(HotspotRedisClient.class);
        when(spiedClient.isFromCurrentInstance("self-id")).thenReturn(true);
        HotspotCacheEvictSubscriber selfAwareSubscriber = new HotspotCacheEvictSubscriber(
                spiedClient, List.of(warningRuleHandler));

        DefaultMessage selfMsg = new DefaultMessage(
                "aihealth:hotspot:evict".getBytes(StandardCharsets.UTF_8),
                "self-id:warning-rules".getBytes(StandardCharsets.UTF_8)
        );
        DefaultMessage badMsg = new DefaultMessage(
                "aihealth:hotspot:evict".getBytes(StandardCharsets.UTF_8),
                "malformed-payload".getBytes(StandardCharsets.UTF_8)
        );
        DefaultMessage unknownCacheMsg = new DefaultMessage(
                "aihealth:hotspot:evict".getBytes(StandardCharsets.UTF_8),
                "other-id:unknown-cache".getBytes(StandardCharsets.UTF_8)
        );

        selfAwareSubscriber.onMessage(selfMsg, null);
        subscriber.onMessage(badMsg, null);
        subscriber.onMessage(unknownCacheMsg, null);
        subscriber.onMessage(null, null);

        verify(warningRuleHandler, never()).evictLocalOnly();
    }
}
