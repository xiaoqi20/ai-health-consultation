package com.aihealth.security;

import com.aihealth.config.AppProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 退出登录后的 Token 黑名单仓库（优先写入 Redis 并保留精确剩余过期时间，异常时自动降级本机内存；
 * 查询侧带短时近缓存，避免每个请求都访问一次 Redis）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Slf4j
@Component
public class TokenBlacklistStore {

    /** Redis 黑名单键前缀（键名拼接 Token 摘要，避免保存明文凭证） */
    static final String KEY_PREFIX = "aihealth:auth:token:blacklist:";

    /** 撤销状态近缓存有效秒数（多实例间登出最多延迟该时长生效，本实例登出立即生效） */
    static final long LOCAL_CACHE_TTL_SECONDS = 5L;

    /** Redis 黑名单占位值 */
    private static final String REVOKED_VALUE = "1";

    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    private final StringRedisTemplate directRedisTemplate;
    private final ObjectProvider<AppProperties> appPropertiesProvider;
    private final AppProperties directAppProperties;
    private final Clock clock;

    /** 本机内存降级黑名单：键为 Token 的 SHA-256 摘要，值为令牌自然过期时间 */
    private final ConcurrentHashMap<String, Instant> fallbackRevokedTokens = new ConcurrentHashMap<>();

    /** 撤销状态近缓存：键为 Token 的 SHA-256 摘要，值包含是否已撤销与本次检查时间 */
    private final ConcurrentHashMap<String, CachedRevocation> localRevocationCache = new ConcurrentHashMap<>();

    /**
     * Spring 注入构造方法，使用系统默认时钟并在无 Redis 环境下平滑降级
     *
     * @param redisTemplateProvider StringRedisTemplate 延迟提供器（切片测试无 Redis 时可为空）
     * @param appPropertiesProvider 系统业务配置提供器
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Autowired
    public TokenBlacklistStore(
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
     * 纯本机内存降级构造方法，供既有服务层单元测试直接实例化使用
     *
     * @author xiaoqi
     * @date 2026-12-06
     */
    public TokenBlacklistStore() {
        this((StringRedisTemplate) null, null, Clock.systemDefaultZone());
    }

    /**
     * 测试专用构造方法，允许直接注入 Mock Redis 模板、配置对象与可控时钟
     *
     * @param redisTemplate Redis 字符串操作模板（可为空，为空时走本机内存降级）
     * @param appProperties 系统业务配置对象（可为空，默认视为启用 Redis）
     * @param clock         时间源
     * @author xiaoqi
     * @date 2026-12-06
     */
    TokenBlacklistStore(StringRedisTemplate redisTemplate, AppProperties appProperties, Clock clock) {
        this.redisTemplateProvider = null;
        this.directRedisTemplate = redisTemplate;
        this.appPropertiesProvider = null;
        this.directAppProperties = appProperties;
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
    }

    /**
     * 把指定令牌拉入黑名单，按令牌剩余有效时长自动过期
     *
     * @param token    要作废的 JWT 字符串
     * @param expireAt 该令牌自身的自然过期时间
     * @author xiaoqi
     * @date 2026-12-06
     */
    public void revoke(String token, Instant expireAt) {
        // 1、空值直接跳过
        if (token == null || token.isBlank() || expireAt == null) {
            return;
        }
        // 2、已自然过期的令牌无需写入黑名单，减少无效存储开销
        Instant now = clock.instant();
        long remainingMillis = Duration.between(now, expireAt).toMillis();
        if (remainingMillis <= 0L) {
            return;
        }
        String tokenHash = sha256Hex(token);

        // 3、先写入本机近缓存，保证当前实例登出立即生效
        localRevocationCache.put(tokenHash, new CachedRevocation(true, now));

        // 4、优先写入 Redis 并设置精确剩余过期时间；失败时降级写入本机内存
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().set(
                        KEY_PREFIX + tokenHash,
                        REVOKED_VALUE,
                        Duration.ofMillis(remainingMillis)
                );
                return;
            } catch (Exception ex) {
                log.warn("写入 Redis Token 黑名单失败，已降级使用本机内存，hashPrefix={}，原因={}",
                        shortHash(tokenHash), ex.getMessage());
            }
        }

        // 5、未启用 Redis 或写入异常时写入本机内存黑名单，并顺手清理已过期条目
        purgeExpiredFallback(now);
        fallbackRevokedTokens.put(tokenHash, expireAt);
    }

    /**
     * 检查指定令牌是否已被主动注销拉黑
     *
     * @param token JWT 字符串
     * @return true 表示已注销作废，不能继续访问受保护接口
     * @author xiaoqi
     * @date 2026-12-06
     */
    public boolean isRevoked(String token) {
        // 1、空值默认未在黑名单中
        if (token == null || token.isBlank()) {
            return false;
        }
        String tokenHash = sha256Hex(token);
        Instant now = clock.instant();

        // 2、先检查本机降级黑名单（兼容退出时 Redis 异常写本机、后续请求 Redis 恢复的场景）
        Instant fallbackExpireAt = fallbackRevokedTokens.get(tokenHash);
        if (fallbackExpireAt != null) {
            if (!fallbackExpireAt.isBefore(now)) {
                return true;
            }
            fallbackRevokedTokens.remove(tokenHash);
        }

        // 3、再查短时近缓存，命中即返回，避免每个请求都访问一次 Redis
        CachedRevocation cached = localRevocationCache.get(tokenHash);
        if (cached != null) {
            if (cached.checkedAt().plusSeconds(LOCAL_CACHE_TTL_SECONDS).isAfter(now)) {
                return cached.revoked();
            }
            localRevocationCache.remove(tokenHash);
        }

        // 4、缓存未命中时查询 Redis；查询异常仅记录摘要日志并按原有策略放行，且不写入缓存以免放大故障窗口
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate == null) {
            return false;
        }
        boolean revoked;
        try {
            revoked = Boolean.TRUE.equals(redisTemplate.hasKey(KEY_PREFIX + tokenHash));
        } catch (Exception ex) {
            log.warn("查询 Redis Token 黑名单失败，已放行本机兜底判断，hashPrefix={}，原因={}",
                    shortHash(tokenHash), ex.getMessage());
            return false;
        }

        // 5、查询成功后写入近缓存（含未撤销结果），供 TTL 窗口内的后续请求直接复用
        purgeLocalCacheIfNeeded(now);
        localRevocationCache.put(tokenHash, new CachedRevocation(revoked, now));
        return revoked;
    }

    /**
     * 获取当前可用且已开启开关的 StringRedisTemplate
     *
     * @return Redis 可用且已启用时返回模板实例，否则返回 null
     * @author xiaoqi
     * @date 2026-12-06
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
     * @date 2026-12-06
     */
    private boolean isRedisEnabled() {
        AppProperties props = directAppProperties != null
                ? directAppProperties
                : (appPropertiesProvider == null ? null : appPropertiesProvider.getIfAvailable());
        return props == null || props.getCache().isRedisEnabled();
    }

    /**
     * 清理本机降级黑名单中已自然过期的记录，防止内存占用持续增长
     *
     * @param now 当前时间
     * @author xiaoqi
     * @date 2026-12-06
     */
    private void purgeExpiredFallback(Instant now) {
        fallbackRevokedTokens.entrySet().removeIf(entry -> entry.getValue().isBefore(now));
    }

    /**
     * 近缓存条目过多时清理已过期记录，避免长期占用内存（阈值内依赖读取时的惰性过期判断）
     *
     * @param now 当前时间
     * @author xiaoqi
     * @date 2026-12-07
     */
    private void purgeLocalCacheIfNeeded(Instant now) {
        if (localRevocationCache.size() < 10_000) {
            return;
        }
        localRevocationCache.entrySet().removeIf(
                entry -> !entry.getValue().checkedAt().plusSeconds(LOCAL_CACHE_TTL_SECONDS).isAfter(now)
        );
    }

    /**
     * 近缓存的撤销状态检查结果
     *
     * @param revoked   是否已撤销
     * @param checkedAt 本次检查时间
     * @author xiaoqi
     * @date 2026-12-07
     */
    private record CachedRevocation(boolean revoked, Instant checkedAt) {
    }

    /**
     * 计算令牌的 SHA-256 十六进制摘要，用于安全构造 Redis Key
     *
     * @param token JWT 原始字符串
     * @return 64 位小写十六进制摘要
     * @author xiaoqi
     * @date 2026-12-06
     */
    static String sha256Hex(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("当前 JVM 缺少 SHA-256 摘要算法", ex);
        }
    }

    /**
     * 截取摘要前 8 位用于告警日志排障，严禁记录任何令牌明文
     *
     * @param tokenHash SHA-256 摘要字符串
     * @return 前 8 位安全前缀
     * @author xiaoqi
     * @date 2026-12-06
     */
    private static String shortHash(String tokenHash) {
        return tokenHash.length() <= 8 ? tokenHash : tokenHash.substring(0, 8);
    }
}
