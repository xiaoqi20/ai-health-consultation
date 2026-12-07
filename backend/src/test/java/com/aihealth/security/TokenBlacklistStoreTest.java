package com.aihealth.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.aihealth.config.AppProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/**
 * Token 黑名单存储单元测试（覆盖 SHA-256 摘要 Key 持久化、剩余 TTL 计算、降级内存拦截与开关控制）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class TokenBlacklistStoreTest {

    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private AtomicReference<Instant> currentTime;
    private Clock mutableClock;
    private AppProperties appProperties;
    private TokenBlacklistStore tokenBlacklistStore;

    @BeforeEach
    void setUp() {
        currentTime = new AtomicReference<>(Instant.parse("2026-12-06T10:00:00Z"));
        mutableClock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneId.of("Asia/Shanghai");
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return currentTime.get();
            }
        };

        appProperties = new AppProperties();
        appProperties.getCache().setRedisEnabled(true);
        lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        tokenBlacklistStore = new TokenBlacklistStore(stringRedisTemplate, appProperties, mutableClock);
    }

    @Test
    @DisplayName("拉黑未过期令牌时应以 SHA-256 摘要 Key 与精确剩余 TTL 写入 Redis")
    void shouldStoreHashedKeyWithRemainingTtlInRedis() {
        String rawToken = "header.payload.signature-secret-jwt";
        Instant expireAt = currentTime.get().plusSeconds(600);

        tokenBlacklistStore.revoke(rawToken, expireAt);

        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOperations).set(keyCaptor.capture(), eq("1"), eq(Duration.ofSeconds(600)));

        String redisKey = keyCaptor.getValue();
        assertThat(redisKey).startsWith(TokenBlacklistStore.KEY_PREFIX);
        assertThat(redisKey).doesNotContain(rawToken);
        assertThat(redisKey).isEqualTo(TokenBlacklistStore.KEY_PREFIX + TokenBlacklistStore.sha256Hex(rawToken));
    }

    @Test
    @DisplayName("已自然过期的令牌调用 revoke 时应直接忽略且不写入 Redis")
    void shouldIgnoreExpiredTokenOnRevoke() {
        String rawToken = "expired.jwt.token";
        Instant expiredAt = currentTime.get().minusSeconds(1);

        tokenBlacklistStore.revoke(rawToken, expiredAt);

        verifyNoInteractions(valueOperations);
        verify(stringRedisTemplate, never()).hasKey(anyString());
    }

    @Test
    @DisplayName("Redis 查询命中黑名单时返回 true，未命中时返回 false")
    void shouldCheckRevokedStatusFromRedis() {
        String rawToken = "valid.jwt.token";
        String expectedKey = TokenBlacklistStore.KEY_PREFIX + TokenBlacklistStore.sha256Hex(rawToken);

        when(stringRedisTemplate.hasKey(expectedKey)).thenReturn(true);
        assertThat(tokenBlacklistStore.isRevoked(rawToken)).isTrue();

        // 近缓存有效期为 5 秒，推进时间后重新查询 Redis 才能观察到状态切换
        currentTime.set(currentTime.get().plusSeconds(TokenBlacklistStore.LOCAL_CACHE_TTL_SECONDS + 1));
        when(stringRedisTemplate.hasKey(expectedKey)).thenReturn(false);
        assertThat(tokenBlacklistStore.isRevoked(rawToken)).isFalse();
    }

    @Test
    @DisplayName("撤销状态近缓存应避免 5 秒内重复查询 Redis")
    void shouldCacheRevocationStatusForShortWindow() {
        String rawToken = "hot.jwt.token";
        when(stringRedisTemplate.hasKey(anyString())).thenReturn(false);

        assertThat(tokenBlacklistStore.isRevoked(rawToken)).isFalse();
        assertThat(tokenBlacklistStore.isRevoked(rawToken)).isFalse();
        verify(stringRedisTemplate, times(1)).hasKey(anyString());

        currentTime.set(currentTime.get().plusSeconds(TokenBlacklistStore.LOCAL_CACHE_TTL_SECONDS + 1));
        assertThat(tokenBlacklistStore.isRevoked(rawToken)).isFalse();
        verify(stringRedisTemplate, times(2)).hasKey(anyString());
    }

    @Test
    @DisplayName("登出后同实例校验应立即命中近缓存而不查询 Redis")
    void shouldHitLocalCacheImmediatelyAfterRevoke() {
        String rawToken = "local.cache.jwt.token";

        tokenBlacklistStore.revoke(rawToken, currentTime.get().plusSeconds(600));

        assertThat(tokenBlacklistStore.isRevoked(rawToken)).isTrue();
        verify(stringRedisTemplate, never()).hasKey(anyString());
    }

    @Test
    @DisplayName("Redis 写入异常时应自动降级到本机内存并在有效期内持续拦截，过期后放行")
    void shouldFallbackToLocalMemoryWhenRedisWriteFails() {
        String rawToken = "fallback.jwt.token";
        Instant expireAt = currentTime.get().plusSeconds(120);
        doThrow(new QueryTimeoutException("Redis 写入超时"))
                .when(valueOperations).set(anyString(), anyString(), any(Duration.class));

        tokenBlacklistStore.revoke(rawToken, expireAt);

        assertThat(tokenBlacklistStore.isRevoked(rawToken)).isTrue();

        currentTime.set(currentTime.get().plusSeconds(121));
        when(stringRedisTemplate.hasKey(anyString())).thenReturn(false);
        assertThat(tokenBlacklistStore.isRevoked(rawToken)).isFalse();
    }

    @Test
    @DisplayName("Redis 查询异常时应降级返回 false 不阻断正常请求")
    void shouldReturnFalseWhenRedisQueryFails() {
        when(stringRedisTemplate.hasKey(anyString())).thenThrow(new QueryTimeoutException("Redis 查询超时"));

        assertThat(tokenBlacklistStore.isRevoked("any.jwt.token")).isFalse();
    }

    @Test
    @DisplayName("关闭 redis-enabled 开关时应完全走本机内存而不调用 Redis")
    void shouldUseLocalMemoryOnlyWhenRedisDisabled() {
        appProperties.getCache().setRedisEnabled(false);
        String rawToken = "local.only.token";

        tokenBlacklistStore.revoke(rawToken, currentTime.get().plusSeconds(60));

        assertThat(tokenBlacklistStore.isRevoked(rawToken)).isTrue();
        verifyNoInteractions(stringRedisTemplate);
    }
}