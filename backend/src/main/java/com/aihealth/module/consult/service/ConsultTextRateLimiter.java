package com.aihealth.module.consult.service;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.config.AppProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * AI 文本问诊限流与并发守卫：单用户每分钟最多 10 次、同时仅 1 路流式提问（与语音分开计量）
 *
 * @author xiaoqi
 * @date 2026-12-16
 */
@Slf4j
@Component
public class ConsultTextRateLimiter {

    /** 单用户每分钟最大文本提问次数 */
    static final int MAX_REQUESTS_PER_MINUTE = 10;

    /** 限流统计窗口秒数 */
    static final long MINUTE_WINDOW_SECONDS = 60L;

    /** 单路流式提问并发占位自动过期秒数（覆盖排队与生成预算） */
    static final long STREAM_SLOT_TTL_SECONDS = 210L;

    /** Redis 分钟频次键前缀 */
    static final String KEY_RATE_PREFIX = "aihealth:consult:text:rate:";

    /** Redis 活跃流式提问占位键前缀 */
    static final String KEY_ACTIVE_PREFIX = "aihealth:consult:text:active:";

    private static final DefaultRedisScript<Long> MINUTE_QUOTA_SCRIPT = new DefaultRedisScript<>(
            """
            local current = tonumber(redis.call('GET', KEYS[1]) or '0')
            if current >= tonumber(ARGV[1]) then
              return 0
            end
            local nextVal = redis.call('INCR', KEYS[1])
            if nextVal == 1 then
              redis.call('EXPIRE', KEYS[1], tonumber(ARGV[2]))
            end
            return 1
            """,
            Long.class
    );

    private static final DefaultRedisScript<Long> ACQUIRE_SLOT_SCRIPT = new DefaultRedisScript<>(
            """
            if redis.call('SET', KEYS[1], ARGV[1], 'NX', 'EX', tonumber(ARGV[2])) then
              return 1
            end
            return 0
            """,
            Long.class
    );

    private static final DefaultRedisScript<Long> RELEASE_SLOT_SCRIPT = new DefaultRedisScript<>(
            """
            if redis.call('GET', KEYS[1]) == ARGV[1] then
              return redis.call('DEL', KEYS[1])
            end
            return 0
            """,
            Long.class
    );

    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    private final StringRedisTemplate directRedisTemplate;
    private final ObjectProvider<AppProperties> appPropertiesProvider;
    private final AppProperties directAppProperties;
    private final Clock clock;

    private final ConcurrentHashMap<Long, QuotaWindow> fallbackQuotas = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, ActiveSlot> fallbackSlots = new ConcurrentHashMap<>();

    /**
     * Spring 注入构造方法
     *
     * @param redisTemplateProvider Redis 模板提供器
     * @param appPropertiesProvider 系统配置提供器
     * @author xiaoqi
     * @date 2026-12-16
     */
    @Autowired
    public ConsultTextRateLimiter(
            ObjectProvider<StringRedisTemplate> redisTemplateProvider,
            ObjectProvider<AppProperties> appPropertiesProvider
    ) {
        this.redisTemplateProvider = redisTemplateProvider;
        this.directRedisTemplate = null;
        this.appPropertiesProvider = appPropertiesProvider;
        this.directAppProperties = null;
        this.clock = Clock.systemDefaultZone();
    }

    /**
     * 纯本机内存降级构造方法，供单元测试使用
     *
     * @author xiaoqi
     * @date 2026-12-16
     */
    public ConsultTextRateLimiter() {
        this((StringRedisTemplate) null, null, Clock.systemDefaultZone());
    }

    ConsultTextRateLimiter(StringRedisTemplate redisTemplate, AppProperties appProperties, Clock clock) {
        this.redisTemplateProvider = null;
        this.directRedisTemplate = redisTemplate;
        this.appPropertiesProvider = null;
        this.directAppProperties = appProperties;
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
    }

    /**
     * 校验并扣减单用户每分钟 10 次文本提问配额，超限直接抛出业务异常
     *
     * @param userId 当前登录用户 ID
     * @author xiaoqi
     * @date 2026-12-16
     */
    public void checkAndConsumeMinuteQuota(Long userId) {
        if (userId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "请先登录后再提问");
        }
        Instant now = clock.instant();
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                Long allowed = redisTemplate.execute(
                        MINUTE_QUOTA_SCRIPT,
                        List.of(KEY_RATE_PREFIX + userId),
                        String.valueOf(MAX_REQUESTS_PER_MINUTE),
                        String.valueOf(MINUTE_WINDOW_SECONDS)
                );
                if (Long.valueOf(1L).equals(allowed)) {
                    return;
                }
                if (Long.valueOf(0L).equals(allowed)) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "提问过于频繁，请稍后再试");
                }
            } catch (BusinessException ex) {
                throw ex;
            } catch (Exception ex) {
                log.warn("校验 Redis 文本频控失败，已降级本机内存，userId={}，原因={}", userId, ex.getMessage());
            }
        }

        synchronized (fallbackQuotas) {
            fallbackQuotas.entrySet().removeIf(item -> !item.getValue().expireAt().isAfter(now));
            QuotaWindow current = fallbackQuotas.get(userId);
            if (current == null || !current.expireAt().isAfter(now)) {
                fallbackQuotas.put(userId, new QuotaWindow(1, now.plusSeconds(MINUTE_WINDOW_SECONDS)));
                return;
            }
            if (current.count() >= MAX_REQUESTS_PER_MINUTE) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "提问过于频繁，请稍后再试");
            }
            fallbackQuotas.put(userId, new QuotaWindow(current.count() + 1, current.expireAt()));
        }
    }

    /**
     * 尝试申请单用户流式提问并发槽位（同一用户同一时刻最多 1 路）
     *
     * @param userId 当前登录用户 ID
     * @param slotId 本次请求尝试占位标识
     * @return 申请成功返回 true，已有活跃请求返回 false
     * @author xiaoqi
     * @date 2026-12-16
     */
    public boolean tryAcquireStreamSlot(Long userId, String slotId) {
        if (userId == null || slotId == null || slotId.isBlank()) {
            return false;
        }
        Instant now = clock.instant();
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                Long acquired = redisTemplate.execute(
                        ACQUIRE_SLOT_SCRIPT,
                        List.of(KEY_ACTIVE_PREFIX + userId),
                        slotId,
                        String.valueOf(STREAM_SLOT_TTL_SECONDS)
                );
                if (acquired != null) {
                    return Long.valueOf(1L).equals(acquired);
                }
            } catch (Exception ex) {
                log.warn("申请 Redis 文本问诊槽位异常，已降级本机内存，userId={}，原因={}", userId, ex.getMessage());
            }
        }

        synchronized (fallbackSlots) {
            fallbackSlots.entrySet().removeIf(item -> !item.getValue().expireAt().isAfter(now));
            ActiveSlot existing = fallbackSlots.get(userId);
            if (existing != null && existing.expireAt().isAfter(now)) {
                return false;
            }
            fallbackSlots.put(userId, new ActiveSlot(slotId, now.plusSeconds(STREAM_SLOT_TTL_SECONDS)));
            return true;
        }
    }

    /**
     * 释放指定请求持有的并发槽位（校验占位标识一致后释放，避免误删新请求）
     *
     * @param userId 当前登录用户 ID
     * @param slotId 本次请求尝试占位标识
     * @author xiaoqi
     * @date 2026-12-16
     */
    public void releaseStreamSlot(Long userId, String slotId) {
        if (userId == null || slotId == null || slotId.isBlank()) {
            return;
        }
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                redisTemplate.execute(RELEASE_SLOT_SCRIPT, List.of(KEY_ACTIVE_PREFIX + userId), slotId);
            } catch (Exception ex) {
                log.warn("释放 Redis 文本问诊槽位异常，已忽略，userId={}，原因={}", userId, ex.getMessage());
            }
        }

        synchronized (fallbackSlots) {
            ActiveSlot existing = fallbackSlots.get(userId);
            if (existing != null && slotId.equals(existing.slotId())) {
                fallbackSlots.remove(userId);
            }
        }
    }

    private StringRedisTemplate availableTemplate() {
        AppProperties props = directAppProperties != null
                ? directAppProperties
                : (appPropertiesProvider == null ? null : appPropertiesProvider.getIfAvailable());
        if (props != null && !props.getCache().isRedisEnabled()) {
            return null;
        }
        if (directRedisTemplate != null) {
            return directRedisTemplate;
        }
        return redisTemplateProvider == null ? null : redisTemplateProvider.getIfAvailable();
    }

    private record QuotaWindow(int count, Instant expireAt) {
    }

    private record ActiveSlot(String slotId, Instant expireAt) {
    }
}
