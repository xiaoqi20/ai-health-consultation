package com.aihealth.module.auth.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * 管理端登录防爆破守卫单元测试（覆盖本机内存降级、锁定到期自动解除及 Redis 计数分支）
 *
 * @author xiaoqi
 * @date 2026-12-07
 */
class AdminLoginGuardTest {

    private AtomicReference<Instant> currentTime;
    private Clock mutableClock;
    private AdminLoginGuard guard;

    @BeforeEach
    void setUp() {
        currentTime = new AtomicReference<>(Instant.parse("2026-12-07T02:00:00Z"));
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
        guard = new AdminLoginGuard(null, null, mutableClock);
    }

    @Test
    @DisplayName("连续 4 次失败未达阈值时仍可继续登录")
    void shouldAllowLoginBelowMaxFailures() {
        for (int i = 0; i < 4; i++) {
            guard.recordFailure("admin");
        }

        assertThatCode(() -> guard.assertNotLocked("admin")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("连续 5 次失败后账号应被临时锁定")
    void shouldLockAfterMaxFailures() {
        for (int i = 0; i < 5; i++) {
            guard.recordFailure("admin");
        }

        assertThatThrownBy(() -> guard.assertNotLocked("admin"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("15 分钟");
    }

    @Test
    @DisplayName("登录成功后清零失败计数")
    void shouldResetFailuresAfterSuccess() {
        for (int i = 0; i < 5; i++) {
            guard.recordFailure("admin");
        }
        guard.reset("admin");

        assertThatCode(() -> guard.assertNotLocked("admin")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("锁定 15 分钟后应自动解除并可重新尝试")
    void shouldUnlockAfterWindowExpired() {
        for (int i = 0; i < 5; i++) {
            guard.recordFailure("admin");
        }
        currentTime.set(currentTime.get().plusSeconds(901));

        assertThatCode(() -> guard.assertNotLocked("admin")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("锁定窗口过期后重新失败应从 1 次开始计数")
    void shouldRestartCountingAfterWindowExpired() {
        for (int i = 0; i < 4; i++) {
            guard.recordFailure("admin");
        }
        currentTime.set(currentTime.get().plusSeconds(901));
        guard.recordFailure("admin");

        assertThatCode(() -> guard.assertNotLocked("admin")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Redis 中失败次数达到阈值时应拒绝登录")
    @SuppressWarnings("unchecked")
    void shouldRejectWhenRedisCounterReachedLimit() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOperations = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(AdminLoginGuard.KEY_PREFIX + "admin")).thenReturn("5");

        AdminLoginGuard redisGuard = new AdminLoginGuard(redisTemplate, null, mutableClock);

        assertThatThrownBy(() -> redisGuard.assertNotLocked("admin"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("次数过多");
    }

    @Test
    @DisplayName("Redis 分支应通过 Lua 脚本自增失败计数，成功后删除计数键")
    @SuppressWarnings("unchecked")
    void shouldRecordAndResetViaRedis() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        when(redisTemplate.execute(any(RedisScript.class),
                eq(List.of(AdminLoginGuard.KEY_PREFIX + "admin")),
                eq(String.valueOf(AdminLoginGuard.LOCK_SECONDS)))).thenReturn(1L);

        AdminLoginGuard redisGuard = new AdminLoginGuard(redisTemplate, null, mutableClock);
        redisGuard.recordFailure("admin");
        redisGuard.reset("admin");

        verify(redisTemplate).execute(any(RedisScript.class),
                eq(List.of(AdminLoginGuard.KEY_PREFIX + "admin")),
                eq(String.valueOf(AdminLoginGuard.LOCK_SECONDS)));
        verify(redisTemplate).delete(AdminLoginGuard.KEY_PREFIX + "admin");
    }
}
