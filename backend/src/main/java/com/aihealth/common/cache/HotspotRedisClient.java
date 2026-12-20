package com.aihealth.common.cache;

import com.aihealth.config.AppProperties;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadLocalRandom;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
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

    /** 原子校验令牌并释放互斥锁的 Lua 脚本 */
    private static final DefaultRedisScript<Long> RELEASE_LOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class
    );

    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private final Executor hotspotEvictExecutor;
    private final String instanceId;

    /**
     * 构造热点配置 Redis 客户端并生成本机唯一实例标识
     *
     * @param redisTemplateProvider StringRedisTemplate 延迟提供器（切片测试无 Redis 时可为空）
     * @param appProperties         系统业务配置属性
     * @param objectMapper          Jackson 3 JSON 序列化器
     * @param hotspotEvictExecutor  热点缓存失效异步执行器
     * @author xiaoqi
     * @date 2026-12-06
     */
    public HotspotRedisClient(
            ObjectProvider<StringRedisTemplate> redisTemplateProvider,
            AppProperties appProperties,
            ObjectMapper objectMapper,
            @Qualifier("hotspotEvictExecutor") Executor hotspotEvictExecutor
    ) {
        this.redisTemplateProvider = redisTemplateProvider;
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
        this.hotspotEvictExecutor = hotspotEvictExecutor;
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
     * 从 Redis 读取普通字符串值，未启用或异常时安全返回空
     *
     * @param key Redis 键名
     * @return 字符串值（未命中或降级时返回 Optional.empty()）
     * @author xiaoqi
     * @date 2026-12-18
     */
    public Optional<String> getString(String key) {
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate == null || key == null || key.isBlank()) {
            return Optional.empty();
        }
        try {
            String value = redisTemplate.opsForValue().get(key);
            return value == null ? Optional.empty() : Optional.of(value);
        } catch (Exception ex) {
            log.warn("读取 Redis 字符串键失败，已降级使用本地状态，key={}，原因={}", key, ex.getMessage());
            return Optional.empty();
        }
    }

    /**
     * 向 Redis 写入普通字符串值（持久保留，不带过期时间），失败时自动忽略
     *
     * @param key   Redis 键名
     * @param value 待写入字符串值
     * @author xiaoqi
     * @date 2026-12-18
     */
    public void setString(String key, String value) {
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate == null || key == null || key.isBlank() || value == null) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(key, value);
        } catch (Exception ex) {
            log.warn("写入 Redis 字符串键失败，已保留本地状态，key={}，原因={}", key, ex.getMessage());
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
     * 在事务提交后异步执行清理动作；若当前未开启事务则立即提交异步执行
     *
     * @param action 待执行的缓存清理回调
     * @author xiaoqi
     * @date 2026-12-06
     */
    public void runAfterCommitOrNow(Runnable action) {
        if (action == null) {
            return;
        }
        Runnable safeAction = () -> {
            try {
                action.run();
            } catch (Exception ex) {
                log.warn("热点缓存失效任务执行异常，将依赖 TTL 自动兜底，原因={}", ex.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    submitEvictTask(safeAction);
                }
            });
            return;
        }
        submitEvictTask(safeAction);
    }

    /**
     * 将缓存失效任务提交到专用线程池，提交失败时回退为当前线程同步执行
     *
     * @param task 待执行的安全包装后的清理任务
     * @author xiaoqi
     * @date 2026-12-06
     */
    private void submitEvictTask(Runnable task) {
        try {
            hotspotEvictExecutor.execute(task);
        } catch (RuntimeException ex) {
            log.warn("提交热点缓存失效任务失败，已回退同步执行，原因={}", ex.getMessage());
            task.run();
        }
    }

    /**
     * 基于 SET NX PX 语义尝试获取轻量分布式互斥锁，Redis 不可用或异常时自动降级
     *
     * @param lockKey 互斥锁键名
     * @param token   本次持锁请求唯一令牌（用于安全释放）
     * @param ttl     锁自动过期时长
     * @return 抢锁结果（成功、已被占用或降级放行）
     * @author xiaoqi
     * @date 2026-12-06
     */
    public LockAcquireResult tryAcquireLock(String lockKey, String token, Duration ttl) {
        if (lockKey == null || lockKey.isBlank() || token == null || token.isBlank()
                || ttl == null || ttl.isZero() || ttl.isNegative()) {
            return LockAcquireResult.DEGRADED;
        }
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate == null) {
            return LockAcquireResult.DEGRADED;
        }
        try {
            Boolean acquired = redisTemplate.opsForValue().setIfAbsent(lockKey, token, ttl);
            return Boolean.TRUE.equals(acquired)
                    ? LockAcquireResult.ACQUIRED
                    : LockAcquireResult.ALREADY_LOCKED;
        } catch (Exception ex) {
            log.warn("获取 Redis 互斥锁失败，已降级交由数据库唯一约束兜底，key={}，原因={}", lockKey, ex.getMessage());
            return LockAcquireResult.DEGRADED;
        }
    }

    /**
     * 通过 Lua 脚本原子校验令牌后释放互斥锁，防止租约过期后误删其他请求持有的锁
     *
     * @param lockKey 互斥锁键名
     * @param token   抢锁时生成的唯一令牌
     * @author xiaoqi
     * @date 2026-12-06
     */
    public void releaseLock(String lockKey, String token) {
        if (lockKey == null || lockKey.isBlank() || token == null || token.isBlank()) {
            return;
        }
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate == null) {
            return;
        }
        try {
            redisTemplate.execute(RELEASE_LOCK_SCRIPT, Collections.singletonList(lockKey), token);
        } catch (Exception ex) {
            log.warn("释放 Redis 互斥锁失败，将等待租约自动过期，key={}，原因={}", lockKey, ex.getMessage());
        }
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

    /**
     * 分布式互斥锁抢占状态枚举
     *
     * @author xiaoqi
     * @date 2026-12-06
     */
    public enum LockAcquireResult {
        /** 成功获取互斥锁 */
        ACQUIRED,
        /** 互斥锁已被其他并发请求占用 */
        ALREADY_LOCKED,
        /** Redis 未启用或执行异常，已降级放行由数据库唯一约束兜底 */
        DEGRADED
    }
}
