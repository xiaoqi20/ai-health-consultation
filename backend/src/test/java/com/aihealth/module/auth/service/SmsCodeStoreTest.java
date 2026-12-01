package com.aihealth.module.auth.service;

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
 * 内存短信验证码存储单元测试（验证随机码生成、一次性消费、冷却限制、错误次数作废与 TTL 过期）
 */
class SmsCodeStoreTest {

    private AtomicReference<Instant> currentTime;
    private SmsCodeStore smsCodeStore;

    @BeforeEach
    void setUp() {
        currentTime = new AtomicReference<>(Instant.parse("2026-11-30T10:00:00Z"));
        Clock mutableClock = new Clock() {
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

        AppProperties properties = new AppProperties();
        properties.getSms().setExpireSeconds(300);
        properties.getSms().setCooldownSeconds(60);
        properties.getSms().setMaxAttempts(5);
        smsCodeStore = new SmsCodeStore(properties, mutableClock);
    }

    @Test
    @DisplayName("生成 6 位验证码后应可校验通过并立即一次性销毁")
    void shouldVerifyAndConsumeOnce() {
        String code = smsCodeStore.generateAndSave("13800138000");
        assertThat(code).matches("^\\d{6}$");

        smsCodeStore.verifyAndConsume("13800138000", code);

        assertThatThrownBy(() -> smsCodeStore.verifyAndConsume("13800138000", code))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不存在或已过期");
    }

    @Test
    @DisplayName("60 秒冷却期内重复发送应拒绝，冷却结束后允许重发")
    void shouldEnforceCooldown() {
        smsCodeStore.generateAndSave("13800138000");

        currentTime.set(currentTime.get().plusSeconds(30));
        assertThatThrownBy(() -> smsCodeStore.generateAndSave("13800138000"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("过于频繁");

        currentTime.set(currentTime.get().plusSeconds(31));
        String secondCode = smsCodeStore.generateAndSave("13800138000");
        assertThat(secondCode).matches("^\\d{6}$");
    }

    @Test
    @DisplayName("连续输错 5 次后应自动作废该验证码")
    void shouldInvalidateAfterMaxAttempts() {
        String code = smsCodeStore.generateAndSave("13800138000");
        String wrongCode = "000000".equals(code) ? "111111" : "000000";

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> smsCodeStore.verifyAndConsume("13800138000", wrongCode))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("不正确");
        }

        assertThatThrownBy(() -> smsCodeStore.verifyAndConsume("13800138000", wrongCode))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("错误次数过多");

        assertThatThrownBy(() -> smsCodeStore.verifyAndConsume("13800138000", code))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不存在或已过期");
    }

    @Test
    @DisplayName("超过 5 分钟 TTL 后校验应提示过期")
    void shouldExpireAfterTtl() {
        String code = smsCodeStore.generateAndSave("13800138000");
        currentTime.set(currentTime.get().plusSeconds(301));

        assertThatThrownBy(() -> smsCodeStore.verifyAndConsume("13800138000", code))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已过期");
    }
}
