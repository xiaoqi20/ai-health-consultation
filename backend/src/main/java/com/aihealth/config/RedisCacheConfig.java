package com.aihealth.config;

import com.aihealth.common.cache.HotspotCacheEvictSubscriber;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/**
 * Redis 热点缓存 Pub/Sub 失效订阅容器配置（无 Redis 或关闭开关时自动跳过装配）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Slf4j
@Configuration
public class RedisCacheConfig {

    /** 订阅连接异常重连间隔（毫秒），适当拉长避免本地未启 Redis 时高频告警刷屏 */
    private static final long RECOVERY_INTERVAL_MS = 30_000L;

    /**
     * 注册热点缓存失效广播消息监听容器
     *
     * @param connectionFactory Redis 连接工厂
     * @param evictSubscriber   热点缓存失效订阅处理器
     * @param appProperties     系统业务配置属性
     * @return 配置完成的消息监听容器
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Bean
    @ConditionalOnBean(RedisConnectionFactory.class)
    @ConditionalOnProperty(prefix = "app.cache", name = "redis-enabled", havingValue = "true", matchIfMissing = true)
    public RedisMessageListenerContainer hotspotCacheMessageListenerContainer(
            RedisConnectionFactory connectionFactory,
            HotspotCacheEvictSubscriber evictSubscriber,
            AppProperties appProperties
    ) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(
                evictSubscriber,
                new ChannelTopic(appProperties.getCache().getEvictChannel())
        );
        container.setRecoveryInterval(RECOVERY_INTERVAL_MS);
        container.setErrorHandler(ex ->
                log.warn("Redis 热点缓存失效订阅通道异常，将依赖 L1 TTL 自动兜底: {}", ex.getMessage()));
        return container;
    }
}
