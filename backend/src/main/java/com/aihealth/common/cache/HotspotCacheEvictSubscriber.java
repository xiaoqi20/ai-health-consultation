package com.aihealth.common.cache;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;

/**
 * Redis Pub/Sub 热点缓存失效广播订阅处理器（多实例环境下同步淘汰本地 L1 快照）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Slf4j
@Component
public class HotspotCacheEvictSubscriber implements MessageListener {

    private final HotspotRedisClient hotspotRedisClient;
    private final Map<String, HotspotCacheEvictHandler> handlerMap;

    /**
     * 构造订阅器并按缓存域名称注册全部本地失效处理器
     *
     * @param hotspotRedisClient 热点缓存 Redis 客户端
     * @param handlers           各业务域注册的本地快照失效处理器列表
     * @author xiaoqi
     * @date 2026-12-06
     */
    public HotspotCacheEvictSubscriber(
            HotspotRedisClient hotspotRedisClient,
            List<HotspotCacheEvictHandler> handlers
    ) {
        this.hotspotRedisClient = hotspotRedisClient;
        this.handlerMap = handlers == null
                ? Map.of()
                : handlers.stream().collect(Collectors.toUnmodifiableMap(
                        HotspotCacheEvictHandler::cacheName,
                        Function.identity(),
                        (first, second) -> first
                ));
    }

    /**
     * 接收并处理 Redis Pub/Sub 推送的热点缓存失效消息
     *
     * @param message 收到的 Redis 消息体
     * @param pattern 匹配的频道模式字节数组
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public void onMessage(Message message, byte[] pattern) {
        if (message == null || message.getBody() == null) {
            return;
        }
        try {
            String payload = new String(message.getBody(), StandardCharsets.UTF_8);
            int separatorIndex = payload.indexOf(HotspotRedisClient.MESSAGE_DELIMITER);
            if (separatorIndex <= 0 || separatorIndex >= payload.length() - 1) {
                log.debug("忽略格式无效的热点缓存失效广播消息: {}", payload);
                return;
            }
            String senderInstanceId = payload.substring(0, separatorIndex);
            String cacheName = payload.substring(separatorIndex + 1);
            if (hotspotRedisClient.isFromCurrentInstance(senderInstanceId)) {
                return;
            }
            HotspotCacheEvictHandler handler = handlerMap.get(cacheName);
            if (handler == null) {
                log.debug("未找到对应的热点缓存处理器，忽略广播: {}", cacheName);
                return;
            }
            handler.evictLocalOnly();
            log.info("收到其他实例广播的热点缓存失效通知，已清空本地快照，cacheName={}", cacheName);
        } catch (Exception ex) {
            log.warn("处理热点缓存失效广播异常，将依赖本地 TTL 自动过期: {}", ex.getMessage());
        }
    }
}
