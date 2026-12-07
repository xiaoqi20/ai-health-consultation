package com.aihealth.module.auth.service;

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
 * 管理端登录防爆破守卫：按登录账号统计连续密码错误次数，达到上限后临时锁定，优先使用 Redis 计数并在异常时降级本机内存
 *
 * @author xiaoqi
 * @date 2026-12-07
 */
@Slf4j
@Component
public class AdminLoginGuard {

    /** Redis 登录失败计数键前缀 */
    static final String KEY_PREFIX = "aihealth:auth:admin:login:fail:";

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

    /** 本机降级失败计数：键为登录账号，值包含失败次数与锁定截止时间 */
    private final ConcurrentHashMap<String, FailWindow> fallbackFailures = new ConcurrentHashMap<>();

    /**
     * Spring 注入构造方法，使用系统默认时钟并在无 Redis 环境下平滑降级
     *
     * @param redisTemplateProvider StringRedisTemplate 延迟提供器（切片测试无 Redis 时可为空）
     * @param appPropertiesProvider 系统业务配置提供器
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Autowired
    public AdminLoginGuard(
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
    public AdminLoginGuard() {
        this((StringRedisTemplate) null, null, Clock.systemDefaultZone());
    }

    /**
     * 测试专用构造方法，允许直接注入 Mock Redis 模板、配置对象与可控时钟
     *
     * @param redisTemplate Redis 字符串操作模板（可为空，为空时走本机内存降级）
     * @param appProperties 系统业务配置对象（可为空，默认视为启用 Redis）
     * @param clock         时间源
     * @author xiaoqi
     * @date 2026-12-07
     */
    AdminLoginGuard(StringRedisTemplate redisTemplate, AppProperties appProperties, Clock clock) {
        this.redisTemplateProvider = null;
        this.directRedisTemplate = redisTemplate;
        this.appPropertiesProvider = null;
        this.directAppProperties = appProperties;
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
    }

    /**
     * 校验账号当前是否因连续密码错误处于临时锁定状态，锁定中直接拒绝登录
     *
     * @param username 登录账号
     * @author xiaoqi
     * @date 2026-12-07
     */
    public void assertNotLocked(String username) {
        // 1、空账号不参与锁定判断，交给后续参数校验处理
        if (username == null || username.isBlank()) {
            return;
        }
        Instant now = clock.instant();

        // 2、先检查本机降级计数，兼容退出时 Redis 异常写本机、后续请求 Redis 恢复的场景
        FailWindow fallback = fallbackFailures.get(username);
        if (fallback != null) {
            if (!fallback.expireAt().isAfter(now)) {
                fallbackFailures.remove(username);
            } else if (fallback.failures() >= MAX_FAILURES) {
                throw lockedException();
            }
        }

        // 3、再查询 Redis 分布式计数；查询异常时仅记录日志并按本机结果放行，避免阻断正常登录
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                String count = redisTemplate.opsForValue().get(KEY_PREFIX + username);
                if (count != null && Integer.parseInt(count) >= MAX_FAILURES) {
                    throw lockedException();
                }
            } catch (BusinessException ex) {
                throw ex;
            } catch (Exception ex) {
                log.warn("查询 Redis 管理端登录失败计数异常，已回退本机判断，账号长度={}，原因={}",
                        username.length(), ex.getMessage());
            }
        }
    }

    /**
     * 记录一次密码错误；达到上限后账号在锁定窗口内无法登录（成功登录后需调用重置）
     *
     * @param username 登录账号
     * @author xiaoqi
     * @date 2026-12-07
     */
    public void recordFailure(String username) {
        if (username == null || username.isBlank()) {
            return;
        }
        Instant now = clock.instant();

        // 1、优先通过 Lua 脚本在 Redis 中原子自增并按首次失败时间设置锁定窗口
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                redisTemplate.execute(RECORD_SCRIPT, List.of(KEY_PREFIX + username), String.valueOf(LOCK_SECONDS));
                return;
            } catch (Exception ex) {
                log.warn("写入 Redis 管理端登录失败计数失败，已降级使用本机内存，账号长度={}，原因={}",
                        username.length(), ex.getMessage());
            }
        }

        // 2、Redis 不可用时写入本机内存降级计数
        synchronized (fallbackFailures) {
            fallbackFailures.entrySet().removeIf(item -> !item.getValue().expireAt().isAfter(now));
            FailWindow existing = fallbackFailures.get(username);
            if (existing == null || !existing.expireAt().isAfter(now)) {
                fallbackFailures.put(username, new FailWindow(1, now.plusSeconds(LOCK_SECONDS)));
            } else {
                fallbackFailures.put(username, new FailWindow(existing.failures() + 1, existing.expireAt()));
            }
        }
    }

    /**
     * 登录成功后清零该账号的连续失败计数
     *
     * @param username 登录账号
     * @author xiaoqi
     * @date 2026-12-07
     */
    public void reset(String username) {
        if (username == null || username.isBlank()) {
            return;
        }
        fallbackFailures.remove(username);
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                redisTemplate.delete(KEY_PREFIX + username);
            } catch (Exception ex) {
                log.warn("清理 Redis 管理端登录失败计数失败，账号长度={}，原因={}", username.length(), ex.getMessage());
            }
        }
    }

    /**
     * 构造统一的账号临时锁定业务异常
     *
     * @return 业务异常
     * @author xiaoqi
     * @date 2026-12-07
     */
    private BusinessException lockedException() {
        return new BusinessException(ErrorCode.BAD_REQUEST, "账号或密码错误次数过多，请 15 分钟后再试");
    }

    /**
     * 获取当前可用且已开启开关的 StringRedisTemplate
     *
     * @return Redis 可用且已启用时返回模板实例，否则返回 null
     * @author xiaoqi
     * @date 2026-12-07
     */
    private StringRedisTemplate availableTemplate() {
        if (!isRedisEnabled()) {
            return null;
        }
        if (directRedisTemplate != null) {
            return directRedisTemplate;
        }
        return redisTemplateProvider == null ? null : redisTemplateProvider.getIfAvailable();
    }

    /**
     * 判断当前是否允许使用 Redis（未显式注入业务配置时默认允许）
     *
     * @return true 表示允许使用 Redis
     * @author xiaoqi
     * @date 2026-12-07
     */
    private boolean isRedisEnabled() {
        AppProperties props = directAppProperties != null
                ? directAppProperties
                : (appPropertiesProvider == null ? null : appPropertiesProvider.getIfAvailable());
        return props == null || props.getCache().isRedisEnabled();
    }

    /**
     * 本机降级模式下的失败计数窗口
     *
     * @param failures 窗口内连续失败次数
     * @param expireAt 窗口过期截止时间
     * @author xiaoqi
     * @date 2026-12-07
     */
    private record FailWindow(int failures, Instant expireAt) {
    }
}
