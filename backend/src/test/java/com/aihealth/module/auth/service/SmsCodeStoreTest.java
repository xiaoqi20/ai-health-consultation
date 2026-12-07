package com.aihealth.module.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.config.AppProperties;
import com.aihealth.module.auth.enums.SmsScene;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * 短信验证码存储单元测试（覆盖本机内存模式、Redis Lua 原子脚本分支及 Redis 异常降级场景）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
class SmsCodeStoreTest {

    private AtomicReference<Instant> currentTime;
    private Clock mutableClock;
    private AppProperties properties;
    private SmsCodeStore smsCodeStore;

    @BeforeEach
    void setUp() {
        currentTime = new AtomicReference<>(Instant.parse("2026-11-30T10:00:00Z"));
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

        properties = new AppProperties();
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

    @Test
    @DisplayName("Redis 启用时应通过 Lua 脚本写入冷却键与验证码并在校验后一次性消费")
    @SuppressWarnings("unchecked")
    void shouldSaveAndConsumeViaRedisLuaScripts() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        List<String> expectedSaveKeys = List.of(
                SmsCodeStore.KEY_COOLDOWN_PREFIX + "13800138000",
                SmsCodeStore.KEY_CODE_PREFIX + "LOGIN:13800138000",
                SmsCodeStore.KEY_RATE_PHONE_HOUR_PREFIX + "13800138000",
                SmsCodeStore.KEY_RATE_PHONE_DAY_PREFIX + "13800138000",
                SmsCodeStore.KEY_RATE_IP_HOUR_PREFIX,
                SmsCodeStore.KEY_RATE_IP_DAY_PREFIX
        );
        List<String> expectedVerifyKeys = List.of(SmsCodeStore.KEY_CODE_PREFIX + "LOGIN:13800138000");

        when(redisTemplate.execute(any(RedisScript.class), eq(expectedSaveKeys),
                eq("60"), anyString(), eq("300"), eq("5"), eq("10"), eq("20"), eq("50"))).thenReturn(1L);
        when(redisTemplate.execute(any(RedisScript.class), eq(expectedVerifyKeys),
                anyString(), eq("5"))).thenReturn(1L);

        SmsCodeStore redisStore = new SmsCodeStore(properties, redisTemplate, mutableClock);
        String code = redisStore.generateAndSave("13800138000");

        assertThat(code).matches("^\\d{6}$");
        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(redisTemplate).execute(any(RedisScript.class), eq(expectedSaveKeys),
                eq("60"), codeCaptor.capture(), eq("300"), eq("5"), eq("10"), eq("20"), eq("50"));
        assertThat(codeCaptor.getValue()).isEqualTo(code);

        redisStore.verifyAndConsume("13800138000", code);
        verify(redisTemplate).execute(any(RedisScript.class), eq(expectedVerifyKeys),
                eq(code), eq("5"));
    }

    @Test
    @DisplayName("Redis 冷却脚本返回 0 时应直接拒绝重复发送")
    @SuppressWarnings("unchecked")
    void shouldRejectWhenRedisCooldownActive() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        List<String> expectedSaveKeys = List.of(
                SmsCodeStore.KEY_COOLDOWN_PREFIX + "13800138000",
                SmsCodeStore.KEY_CODE_PREFIX + "LOGIN:13800138000",
                SmsCodeStore.KEY_RATE_PHONE_HOUR_PREFIX + "13800138000",
                SmsCodeStore.KEY_RATE_PHONE_DAY_PREFIX + "13800138000",
                SmsCodeStore.KEY_RATE_IP_HOUR_PREFIX,
                SmsCodeStore.KEY_RATE_IP_DAY_PREFIX
        );
        when(redisTemplate.execute(any(RedisScript.class), eq(expectedSaveKeys),
                eq("60"), anyString(), eq("300"), eq("5"), eq("10"), eq("20"), eq("50"))).thenReturn(0L);

        SmsCodeStore redisStore = new SmsCodeStore(properties, redisTemplate, mutableClock);

        assertThatThrownBy(() -> redisStore.generateAndSave("13800138000"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("过于频繁");
    }

    @Test
    @DisplayName("Redis 校验脚本返回不同错误码时应映射为对应的业务异常")
    @SuppressWarnings("unchecked")
    void shouldMapRedisVerifyScriptStatusCodes() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        List<String> expectedVerifyKeys = List.of(SmsCodeStore.KEY_CODE_PREFIX + "LOGIN:13800138000");
        SmsCodeStore redisStore = new SmsCodeStore(properties, redisTemplate, mutableClock);

        when(redisTemplate.execute(any(RedisScript.class), eq(expectedVerifyKeys),
                eq("111111"), eq("5"))).thenReturn(0L);
        assertThatThrownBy(() -> redisStore.verifyAndConsume("13800138000", "111111"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不正确");

        when(redisTemplate.execute(any(RedisScript.class), eq(expectedVerifyKeys),
                eq("222222"), eq("5"))).thenReturn(-2L);
        assertThatThrownBy(() -> redisStore.verifyAndConsume("13800138000", "222222"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("错误次数过多");

        when(redisTemplate.execute(any(RedisScript.class), eq(expectedVerifyKeys),
                eq("333333"), eq("5"))).thenReturn(-1L);
        assertThatThrownBy(() -> redisStore.verifyAndConsume("13800138000", "333333"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不存在或已过期");
    }

    @Test
    @DisplayName("发送时 Redis 异常自动降级写本机内存，校验时即便 Redis 恢复也仍能完成消费")
    @SuppressWarnings("unchecked")
    void shouldFallbackToMemoryAndVerifyEvenIfRedisRecovers() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        List<String> expectedSaveKeys = List.of(
                SmsCodeStore.KEY_COOLDOWN_PREFIX + "13800138000",
                SmsCodeStore.KEY_CODE_PREFIX + "LOGIN:13800138000",
                SmsCodeStore.KEY_RATE_PHONE_HOUR_PREFIX + "13800138000",
                SmsCodeStore.KEY_RATE_PHONE_DAY_PREFIX + "13800138000",
                SmsCodeStore.KEY_RATE_IP_HOUR_PREFIX,
                SmsCodeStore.KEY_RATE_IP_DAY_PREFIX
        );
        List<String> expectedVerifyKeys = List.of(SmsCodeStore.KEY_CODE_PREFIX + "LOGIN:13800138000");

        when(redisTemplate.execute(any(RedisScript.class), eq(expectedSaveKeys),
                eq("60"), anyString(), eq("300"), eq("5"), eq("10"), eq("20"), eq("50")))
                .thenThrow(new QueryTimeoutException("Redis 连接超时"));
        // 模拟校验阶段 Redis 已恢复，但 Redis 中没有刚才降级写入本机的验证码
        when(redisTemplate.execute(any(RedisScript.class), eq(expectedVerifyKeys),
                anyString(), eq("5")))
                .thenReturn(-1L);

        SmsCodeStore redisStore = new SmsCodeStore(properties, redisTemplate, mutableClock);
        String code = redisStore.generateAndSave("13800138000");
        assertThat(code).matches("^\\d{6}$");

        redisStore.verifyAndConsume("13800138000", code);

        assertThatThrownBy(() -> redisStore.verifyAndConsume("13800138000", code))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不存在或已过期");
    }

    @Test
    @DisplayName("关闭 redis-enabled 开关时不应访问 Redis")
    void shouldNotCallRedisWhenDisabled() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        properties.getCache().setRedisEnabled(false);

        SmsCodeStore disabledRedisStore = new SmsCodeStore(properties, redisTemplate, mutableClock);
        String code = disabledRedisStore.generateAndSave("13800138000");
        disabledRedisStore.verifyAndConsume("13800138000", code);

        verifyNoInteractions(redisTemplate);
    }

    @Test
    @DisplayName("本机内存模式下同一手机号小时发送次数超限应拒绝")
    void shouldEnforcePhoneHourLimitInFallback() {
        properties.getSms().setPhoneHourLimit(2);
        String phone = "13800138000";
        smsCodeStore.generateAndSave(phone, "10.0.0.1");
        currentTime.set(currentTime.get().plusSeconds(61));
        smsCodeStore.generateAndSave(phone, "10.0.0.1");
        currentTime.set(currentTime.get().plusSeconds(61));

        assertThatThrownBy(() -> smsCodeStore.generateAndSave(phone, "10.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("该手机号获取验证码过于频繁");
    }

    @Test
    @DisplayName("本机内存模式下同一手机号天发送次数超限应拒绝")
    void shouldEnforcePhoneDayLimitInFallback() {
        properties.getSms().setPhoneDayLimit(1);
        String phone = "13800138000";
        smsCodeStore.generateAndSave(phone, "10.0.0.1");
        currentTime.set(currentTime.get().plusSeconds(61));

        assertThatThrownBy(() -> smsCodeStore.generateAndSave(phone, "10.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("今日获取验证码次数已达上限");
    }

    @Test
    @DisplayName("本机内存模式下同一 IP 小时发送次数超限应拒绝")
    void shouldEnforceIpHourLimitInFallback() {
        properties.getSms().setIpHourLimit(2);
        smsCodeStore.generateAndSave("13800138001", "10.0.0.9");
        smsCodeStore.generateAndSave("13800138002", "10.0.0.9");

        assertThatThrownBy(() -> smsCodeStore.generateAndSave("13800138003", "10.0.0.9"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("当前网络获取验证码过于频繁");
    }

    @Test
    @DisplayName("Redis 发送脚本返回频次超限状态码时应映射为对应业务异常")
    @SuppressWarnings("unchecked")
    void shouldMapRedisSaveScriptRateLimitStatusCodes() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        List<String> expectedSaveKeys = List.of(
                SmsCodeStore.KEY_COOLDOWN_PREFIX + "13800138000",
                SmsCodeStore.KEY_CODE_PREFIX + "LOGIN:13800138000",
                SmsCodeStore.KEY_RATE_PHONE_HOUR_PREFIX + "13800138000",
                SmsCodeStore.KEY_RATE_PHONE_DAY_PREFIX + "13800138000",
                SmsCodeStore.KEY_RATE_IP_HOUR_PREFIX,
                SmsCodeStore.KEY_RATE_IP_DAY_PREFIX
        );
        SmsCodeStore redisStore = new SmsCodeStore(properties, redisTemplate, mutableClock);

        when(redisTemplate.execute(any(RedisScript.class), eq(expectedSaveKeys),
                eq("60"), anyString(), eq("300"), eq("5"), eq("10"), eq("20"), eq("50"))).thenReturn(11L);
        assertThatThrownBy(() -> redisStore.generateAndSave("13800138000"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("该手机号获取验证码过于频繁");

        when(redisTemplate.execute(any(RedisScript.class), eq(expectedSaveKeys),
                eq("60"), anyString(), eq("300"), eq("5"), eq("10"), eq("20"), eq("50"))).thenReturn(14L);
        assertThatThrownBy(() -> redisStore.generateAndSave("13800138000"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("当前网络今日获取验证码次数已达上限");
    }

    @Test
    @DisplayName("本机降级模式下跨场景不可混用验证码且仍受统一 60 秒冷却约束")
    void shouldIsolateCodeBySceneAndShareCooldownInFallback() {
        String registerCode = smsCodeStore.generateAndSave(SmsScene.REGISTER, "13800138088", "10.0.0.1");

        assertThatThrownBy(() -> smsCodeStore.generateAndSave(SmsScene.LOGIN, "13800138088", "10.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("过于频繁");

        assertThatThrownBy(() -> smsCodeStore.verifyAndConsume(SmsScene.LOGIN, "13800138088", registerCode))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不存在或已过期");

        smsCodeStore.verifyAndConsume(SmsScene.REGISTER, "13800138088", registerCode);
    }
}
