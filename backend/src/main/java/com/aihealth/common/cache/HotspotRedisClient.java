package com.aihealth.common.cache;

import com.aihealth.config.AppProperties;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ObjectMapper;

/**
 * 热点配置 L2 Redis 访问与失效广播客户端（内置异常自动降级，保障 Redis 不可用时不阻断主业务）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Slf4j
@Component
public class HotspotRedisClient {

    /** 消息体中实例标识与缓存域名称的分隔符 */
    public static final String MESSAGE_DELIMITER = ":";

    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private final String instanceId;

    /**
     * 构造热点配置 Redis 客户端并生成本机唯一实例标识
     *
     * @param redisTemplateProvider StringRedisTemplate 延迟提供器（切片测试无 Redis 时可为空）
     * @param appProperties         系统业务配置属性
     * @param objectMapper          Jackson 3 JSON 序列化器
     * @author xiaoqi
     * @date 2026-12-06
     */
    public HotspotRedisClient(
            ObjectProvider<StringRedisTemplate> redisTemplateProvider,
            AppProperties appProperties,
            ObjectMapper objectMapper
    ) {
        this.redisTemplateProvider = redisTemplateProvider;
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
        this.instanceId = UUID.randomUUID().toString();
    }

    /**
     * 从 Redis 读取热点配置列表快照，未命中或 Redis 异常时安全返回空
     *
     * @param key      Redis 缓存键
     * @param listType 目标列表元素 Jackson 类型描述
     * @param <T>      目标列表元素类型
     * @return 反序列化后的只读列表（未命中或降级时返回 Optional.empty()）
     * @author xiaoqi
     * @date 2026-12-06
     */
    public <T> Optional<List<T>> getList(String key, JavaType listType) {
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate == null) {
            return Optional.empty();
        }
        try {
            String rawJson = redisTemplate.opsForValue().get(key);
            if (rawJson == null || rawJson.isBlank()) {
                return Optional.empty();
            }
            List<T> parsed = objectMapper.readValue(rawJson, listType);
            return parsed == null ? Optional.empty() : Optional.of(parsed);
        } catch (Exception ex) {
            log.warn("读取 Redis 热点缓存失败，已降级回源数据库，key={}，原因={}", key, ex.getMessage());
            return Optional.empty();
        }
    }

    /**
     * 将热点配置全量列表序列化写入 Redis，并附加随机抖动防止雪崩
     *
     * @param key  Redis 缓存键
     * @param data 待写入的列表数据（允许空列表以防缓存穿透）
     * @author xiaoqi
     * @date 2026-12-06
     */
    public void setList(String key, List<?> data) {
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate == null || data == null) {
            return;
        }
        try {
            String payload = objectMapper.writeValueAsString(data);
            long baseTtl = Math.max(1L, appProperties.getCache().getL2TtlSeconds());
            long jitterMax = Math.max(0L, appProperties.getCache().getL2TtlJitterSeconds());
            long jitter = jitterMax == 0L ? 0L : ThreadLocalRandom.current().nextLong(0L, jitterMax + 1L);
            redisTemplate.opsForValue().set(key, payload, Duration.ofSeconds(baseTtl + jitter));
        } catch (Exception ex) {
            log.warn("写入 Redis 热点缓存失败，已忽略并继续使用本地快照，key={}，原因={}", key, ex.getMessage());
        }
    }

    /**
     * 删除指定的 Redis 热点缓存键
     *
     * @param key Redis 缓存键
     * @author xiaoqi
     * @date 2026-12-06
     */
    public void deleteKey(String key) {
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate == null) {
            return;
        }
        try {
            redisTemplate.delete(key);
        } catch (Exception ex) {
            log.warn("删除 Redis 热点缓存失败，将等待 TTL 自动过期，key={}，原因={}", key, ex.getMessage());
        }
    }

    /**
     * 通过 Redis Pub/Sub 向集群其他实例广播热点缓存失效事件
     *
     * @param cacheName 缓存域名称
     * @author xiaoqi
     * @date 2026-12-06
     */
    public void publishEvict(String cacheName) {
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate == null || cacheName == null || cacheName.isBlank()) {
            return;
        }
        String channel = appProperties.getCache().getEvictChannel();
        if (channel == null || channel.isBlank()) {
            return;
        }
        try {
            String payload = instanceId + MESSAGE_DELIMITER + cacheName;
            redisTemplate.convertAndSend(channel, payload);
        } catch (Exception ex) {
            log.warn("发送 Redis 热点缓存失效广播失败，其他实例将依赖 L1 TTL 兜底，cacheName={}，原因={}",
                    cacheName, ex.getMessage());
        }
    }

    /**
     * 判断收到的广播消息发送方是否为当前应用实例
     *
     * @param senderInstanceId 消息携带的发送方实例标识
     * @return true 表示来自当前实例，可直接跳过重复清理
     * @author xiaoqi
     * @date 2026-12-06
     */
    public boolean isFromCurrentInstance(String senderInstanceId) {
        return instanceId.equals(senderInstanceId);
    }

    /**
     * 在事务提交后执行清理动作；若当前未开启事务则立即执行
     *
     * @param action 待执行的缓存清理回调
     * @author xiaoqi
     * @date 2026-12-06
     */
    public void runAfterCommitOrNow(Runnable action) {
        if (action == null) {
            return;
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
            return;
        }
        action.run();
    }

    /**
     * 获取当前可用且已启用的 StringRedisTemplate 实例
     *
     * @return 启用时返回模板实例，否则返回 null
     * @author xiaoqi
     * @date 2026-12-06
     */
    private StringRedisTemplate availableTemplate() {
        if (!appProperties.getCache().isRedisEnabled()) {
            return null;
        }
        return redisTemplateProvider.getIfAvailable();
    }
}
