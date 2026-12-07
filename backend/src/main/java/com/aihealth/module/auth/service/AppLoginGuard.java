package com.aihealth.module.auth.service;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.util.PhoneMaskUtil;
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
 * 患者端密码登录防爆破守卫：按手机号统计连续密码错误次数，达到上限后锁定 15 分钟，优先使用 Redis 计数并在异常时自动降级本机内存
 *
 * @author xiaoqi
 * @date 2026-12-07
 */
@Slf4j
@Component
public class AppLoginGuard {

    /** Redis 登录失败计数键前缀 */
    static final String KEY_PREFIX = "aihealth:auth:app:login:fail:";

    /** 连续失败达到该次数后临时锁定账号 */
    static final int MAX_FAILURES = 5;

    /** 临时锁定时长（秒），默认 15 分钟 */
    static final long LOCK_SECONDS = 900L;

    /**
     * 失败计数原子 Lua 脚本：自增计数，首次写入时设置锁定窗口过期时间，返回自增后的次数
     */
    private static final DefaultRedisScript<Long> RECORD_SCRIPT = new DefaultRedisScript<>(
            """
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then
              redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
            end
            return count
            """,
            Long.class
    );

    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    private final StringRedisTemplate directRedisTemplate;
    private final ObjectProvider<AppProperties> appPropertiesProvider;
    private final AppProperties directAppProperties;
    private final Clock clock;

    /** 本机降级失败计数：键为手机号，值包含失败次数与锁定截止时间 */
    private final ConcurrentHashMap<String, FailWindow> fallbackFailures = new ConcurrentHashMap<>();

    /**
     * Spring 注入构造方法，使用系统默认时钟并在无 Redis 环境下平滑降级
     *
     * @param redisTemplateProvider StringRedisTemplate 延迟提供器
     * @param appPropertiesProvider 系统业务配置提供器
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Autowired
    public AppLoginGuard(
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
     * 纯本机内存降级构造方法，供服务层单元测试直接实例化使用
     *
     * @author xiaoqi
     * @date 2026-12-07
     */
    public AppLoginGuard() {
        this((StringRedisTemplate) null, null, Clock.systemDefaultZone());
    }

    /**
     * 测试专用构造方法，允许直接注入 Mock Redis 模板、配置对象与可控时钟
     *
     * @param redisTemplate Redis 字符串操作模板
     * @param appProperties 系统业务配置对象
     * @param clock         时间源
     * @author xiaoqi
     * @date 2026-12-07
     */
    AppLoginGuard(StringRedisTemplate redisTemplate, AppProperties appProperties, Clock clock) {
        this.redisTemplateProvider = null;
        this.directRedisTemplate = redisTemplate;
        this.appPropertiesProvider = null;
        this.directAppProperties = appProperties;
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
    }

    /**
     * 校验手机号当前是否因连续密码错误处于临时锁定状态，锁定中直接拒绝登录并告知剩余锁定分钟数
     *
     * @param phone 登录手机号
     * @author xiaoqi
     * @date 2026-12-07
     */
    public void assertNotLocked(String phone) {
        // 1、空手机号不参与锁定判断，交给后续参数校验处理
        if (phone == null || phone.isBlank()) {
            return;
        }
        Instant now = clock.instant();

        // 2、先检查本机降级计数，兼容写时 Redis 异常落本机、读时 Redis 恢复的场景
        purgeExpiredFallback(now);
        FailWindow localWindow = fallbackFailures.get(phone);
        if (localWindow != null && localWindow.expireAt().isAfter(now) && localWindow.count() >= MAX_FAILURES) {
            long remainMinutes = Math.max(1L, (localWindow.expireAt().getEpochSecond() - now.getEpochSecond() + 59) / 60);
            throw new BusinessException(
                    ErrorCode.BAD_REQUEST,
                    "密码连续输错次数过多，账号已临时锁定，请 " + remainMinutes + " 分钟后再试"
            );
        }

        // 3、再查询 Redis 中的失败次数与剩余过期时间
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                String key = KEY_PREFIX + phone;
                String rawCount = redisTemplate.opsForValue().get(key);
                if (rawCount != null && !rawCount.isBlank() && Integer.parseInt(rawCount.trim()) >= MAX_FAILURES) {
                    Long ttlSeconds = redisTemplate.getExpire(key);
                    long remainSeconds = ttlSeconds == null || ttlSeconds <= 0 ? LOCK_SECONDS : ttlSeconds;
                    long remainMinutes = Math.max(1L, (remainSeconds + 59) / 60);
                    throw new BusinessException(
                            ErrorCode.BAD_REQUEST,
                            "密码连续输错次数过多，账号已临时锁定，请 " + remainMinutes + " 分钟后再试"
                    );
                }
            } catch (BusinessException ex) {
                throw ex;
            } catch (Exception ex) {
                log.warn("读取 Redis 患者登录失败次数异常，已降级使用本机内存，phone={}，原因={}",
                        PhoneMaskUtil.mask(phone), ex.getMessage());
            }
        }
    }

    /**
     * 记录一次患者端密码登录失败次数，累计达到 5 次时提示已锁定 15 分钟
     *
     * @param phone 登录手机号
     * @return 本次累加后的连续失败次数
     * @author xiaoqi
     * @date 2026-12-07
     */
    public int recordFailure(String phone) {
        if (phone == null || phone.isBlank()) {
            return 0;
        }
        Instant now = clock.instant();

        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                Long count = redisTemplate.execute(
                        RECORD_SCRIPT,
                        List.of(KEY_PREFIX + phone),
                        String.valueOf(LOCK_SECONDS)
                );
                if (count != null) {
                    fallbackFailures.remove(phone);
                    return count.intValue();
                }
                log.warn("写入 Redis 患者登录失败次数返回空结果，已降级使用本机内存，phone={}",
                        PhoneMaskUtil.mask(phone));
            } catch (Exception ex) {
                log.warn("写入 Redis 患者登录失败次数失败，已降级使用本机内存，phone={}，原因={}",
                        PhoneMaskUtil.mask(phone), ex.getMessage());
            }
        }

        return recordFallbackFailure(phone, now);
    }

    /**
     * 登录成功或重置密码后立即清零失败计数并解除锁定
     *
     * @param phone 登录手机号
     * @author xiaoqi
     * @date 2026-12-07
     */
    public void reset(String phone) {
        if (phone == null || phone.isBlank()) {
            return;
        }
        fallbackFailures.remove(phone);
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                redisTemplate.delete(KEY_PREFIX + phone);
            } catch (Exception ex) {
                log.warn("清理 Redis 患者登录失败计数异常，已忽略，phone={}，原因={}",
                        PhoneMaskUtil.mask(phone), ex.getMessage());
            }
        }
    }

    /**
     * 在本机内存中累加失败次数并维持 15 分钟滑动窗口
     *
     * @param phone 登录手机号
     * @param now   当前时间
     * @return 更新后的失败次数
     * @author xiaoqi
     * @date 2026-12-07
     */
    private int recordFallbackFailure(String phone, Instant now) {
        synchronized (fallbackFailures) {
            purgeExpiredFallback(now);
            FailWindow existing = fallbackFailures.get(phone);
            if (existing == null || !existing.expireAt().isAfter(now)) {
                fallbackFailures.put(phone, new FailWindow(1, now.plusSeconds(LOCK_SECONDS)));
                return 1;
            }
            int nextCount = existing.count() + 1;
            fallbackFailures.put(phone, new FailWindow(nextCount, existing.expireAt()));
            return nextCount;
        }
    }

    private void purgeExpiredFallback(Instant now) {
        fallbackFailures.entrySet().removeIf(item -> !item.getValue().expireAt().isAfter(now));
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

    /**
     * 本机内存降级失败计数窗口
     *
     * @param count    窗口内连续失败次数
     * @param expireAt 窗口过期截止时间
     * @author xiaoqi
     * @date 2026-12-07
     */
    private record FailWindow(int count, Instant expireAt) {
    }
}
