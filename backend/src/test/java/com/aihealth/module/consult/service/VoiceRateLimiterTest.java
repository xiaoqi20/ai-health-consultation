package com.aihealth.module.consult.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.config.AppProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 语音识别限流与并发 1 路槽位守卫测试
 *
 * @author xiaoqi
 * @date 2026-12-07
 */
class VoiceRateLimiterTest {

    private AtomicReference<Instant> currentTime;
    private VoiceRateLimiter limiter;

    @BeforeEach
    void setUp() {
        currentTime = new AtomicReference<>(Instant.parse("2026-12-07T10:00:00Z"));
        Clock clock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneId.of("UTC");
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
        AppProperties properties = new AppProperties();
        properties.getCache().setRedisEnabled(false);
        limiter = new VoiceRateLimiter(null, properties, clock);
    }

    @Test
    @DisplayName("单用户每分钟最多发起 10 次语音转写，超出后拦截并在下一分钟恢复")
    void shouldLimitTenRequestsPerMinute() {
        for (int i = 0; i < VoiceRateLimiter.MAX_REQUESTS_PER_MINUTE; i++) {
            limiter.checkAndConsumeMinuteQuota(101L);
        }
        assertThatThrownBy(() -> limiter.checkAndConsumeMinuteQuota(101L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("过于频繁");

        currentTime.set(currentTime.get().plusSeconds(61));
        limiter.checkAndConsumeMinuteQuota(101L);
    }

    @Test
    @DisplayName("单用户同一时刻仅允许 1 路并发流式会话，释放后允许新会话且旧释放不误删新会话")
    void shouldAllowOnlyOneConcurrentStreamSlotPerUser() {
        assertThat(limiter.tryAcquireStreamSlot(101L, "slot-1")).isTrue();
        assertThat(limiter.tryAcquireStreamSlot(101L, "slot-2")).isFalse();

        limiter.releaseStreamSlot(101L, "slot-1");
        assertThat(limiter.tryAcquireStreamSlot(101L, "slot-2")).isTrue();

        // 传入旧 slot-1 释放不应误删新 slot-2
        limiter.releaseStreamSlot(101L, "slot-1");
        assertThat(limiter.tryAcquireStreamSlot(101L, "slot-3")).isFalse();
    }
}
