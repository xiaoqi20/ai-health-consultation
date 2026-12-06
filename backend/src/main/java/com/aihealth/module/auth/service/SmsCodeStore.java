package com.aihealth.module.auth.service;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.util.PhoneMaskUtil;
import com.aihealth.config.AppProperties;
import java.security.SecureRandom;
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
 * 短信验证码仓库（优先使用 Redis + Lua 原子脚本保障 5 分钟过期、60 秒发送冷却与错次作废，Redis 不可用时自动降级本机内存）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Slf4j
@Component
public class SmsCodeStore {

    /** Redis 冷却期标识键前缀 */
    static final String KEY_COOLDOWN_PREFIX = "aihealth:auth:sms:cooldown:";

    /** Redis 验证码哈希键前缀 */
    static final String KEY_CODE_PREFIX = "aihealth:auth:sms:code:";

    /**
     * 发送阶段原子 Lua 脚本：若仍在冷却期直接返回 0，否则同时写入冷却标记与验证码哈希并设置各自过期时间
     */
    private static final DefaultRedisScript<Long> SAVE_SCRIPT = new DefaultRedisScript<>(
            """
            if redis.call('EXISTS', KEYS[1]) == 1 then
              return 0
            end
            redis.call('SET', KEYS[1], '1', 'EX', tonumber(ARGV[1]))
            redis.call('HSET', KEYS[2], 'code', ARGV[2], 'attempts', '0')
            redis.call('EXPIRE', KEYS[2], tonumber(ARGV[3]))
            return 1
            """,
            Long.class
    );

    /**
     * 校验阶段原子 Lua 脚本：返回 1 表示校验通过并已消费，-1 表示不存在或已过期，0 表示错误但未超限，-2 表示错次超限已作废
     */
    private static final DefaultRedisScript<Long> VERIFY_SCRIPT = new DefaultRedisScript<>(
            """
            local storedCode = redis.call('HGET', KEYS[1], 'code')
            if not storedCode then
              return -1
            end
            if storedCode == ARGV[1] then
              redis.call('DEL', KEYS[1])
              return 1
            end
            local attempts = redis.call('HINCRBY', KEYS[1], 'attempts', 1)
            if attempts >= tonumber(ARGV[2]) then
              redis.call('DEL', KEYS[1])
              return -2
            end
            return 0
            """,
            Long.class
    );

    private final AppProperties appProperties;
    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    private final StringRedisTemplate directRedisTemplate;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();
    private final ConcurrentHashMap<String, SmsEntry> fallbackEntries = new ConcurrentHashMap<>();

    /**
     * Spring 注入构造方法，优先连接 Redis 并在异常或关闭开关时自动降级本机内存
     *
     * @param appProperties         系统业务配置对象
     * @param redisTemplateProvider StringRedisTemplate 延迟提供器
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Autowired
    public SmsCodeStore(
            AppProperties appProperties,
            ObjectProvider<StringRedisTemplate> redisTemplateProvider
    ) {
        this.appProperties = appProperties;
        this.redisTemplateProvider = redisTemplateProvider;
        this.directRedisTemplate = null;
        this.clock = Clock.systemDefaultZone();
    }

    /**
     * 纯本机内存构造方法，供既有业务单元测试直接实例化使用
     *
     * @param appProperties 自定义配置对象
     * @author xiaoqi
     * @date 2026-11-30
     */
    public SmsCodeStore(AppProperties appProperties) {
        this(appProperties, (StringRedisTemplate) null, Clock.systemDefaultZone());
    }

    /**
     * 带时钟参数的纯本机内存构造方法（方便单元测试控制时间流逝）
     *
     * @param appProperties 自定义配置对象
     * @param clock         时间源
     * @author xiaoqi
     * @date 2026-11-30
     */
    public SmsCodeStore(AppProperties appProperties, Clock clock) {
        this(appProperties, (StringRedisTemplate) null, clock);
    }

    /**
     * 测试专用构造方法，允许注入 Mock Redis 模板与可控时钟
     *
     * @param appProperties 系统业务配置对象
     * @param redisTemplate Redis 字符串操作模板（可为空，为空时走本机内存模式）
     * @param clock         时间源
     * @author xiaoqi
     * @date 2026-12-06
     */
    SmsCodeStore(AppProperties appProperties, StringRedisTemplate redisTemplate, Clock clock) {
        this.appProperties = appProperties;
        this.redisTemplateProvider = null;
        this.directRedisTemplate = redisTemplate;
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
    }

    /**
     * 生成 6 位随机验证码并保存（同一个手机号 60 秒内不能重复发）
     *
     * @param phone 手机号
     * @return 生成好的 6 位数字验证码
     * @author xiaoqi
     * @date 2026-12-06
     */
    public String generateAndSave(String phone) {
        Instant now = clock.instant();
        int expireSeconds = Math.max(1, appProperties.getSms().getExpireSeconds());
        int cooldownSeconds = Math.max(1, appProperties.getSms().getCooldownSeconds());

        // 1、先清理本机降级记录并校验本机侧是否仍在冷却期，兼容降级后 Redis 恢复的边界切换
        purgeExpiredFallback(now);
        SmsEntry fallbackExisting = fallbackEntries.get(phone);
        if (fallbackExisting != null && fallbackExisting.cooldownUntil().isAfter(now)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码发送过于频繁，请稍后再试");
        }

        // 2、随机生成一个 6 位数字验证码（严禁写死万能验证码）
        String code = String.format("%06d", secureRandom.nextInt(1_000_000));

        // 3、优先通过 Lua 脚本原子写入 Redis 冷却键与验证码哈希；冷却命中直接抛业务异常
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                Long result = redisTemplate.execute(
                        SAVE_SCRIPT,
                        List.of(KEY_COOLDOWN_PREFIX + phone, KEY_CODE_PREFIX + phone),
                        String.valueOf(cooldownSeconds),
                        code,
                        String.valueOf(expireSeconds)
                );
                if (Long.valueOf(0L).equals(result)) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码发送过于频繁，请稍后再试");
                }
                if (Long.valueOf(1L).equals(result)) {
                    fallbackEntries.remove(phone);
                    return code;
                }
                log.warn("写入 Redis 短信验证码返回空结果，已降级使用本机内存，phone={}", PhoneMaskUtil.mask(phone));
            } catch (BusinessException ex) {
                throw ex;
            } catch (Exception ex) {
                log.warn("写入 Redis 短信验证码失败，已降级使用本机内存，phone={}，原因={}",
                        PhoneMaskUtil.mask(phone), ex.getMessage());
            }
        }

        // 4、未启用 Redis 或发生异常时，写入本机内存作为安全降级兜底
        saveToFallback(phone, code, now, expireSeconds, cooldownSeconds);
        return code;
    }

    /**
     * 核对用户输入的验证码，对了就立刻删掉（保证只能用一次）
     *
     * @param phone 手机号
     * @param code  用户填写的 6 位验证码
     * @author xiaoqi
     * @date 2026-12-06
     */
    public void verifyAndConsume(String phone, String code) {
        String normalizedCode = code == null ? "" : code;
        int maxAttempts = Math.max(1, appProperties.getSms().getMaxAttempts());

        // 1、优先通过 Lua 脚本在 Redis 中原子完成核对、计数与一次性消费
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                Long result = redisTemplate.execute(
                        VERIFY_SCRIPT,
                        List.of(KEY_CODE_PREFIX + phone),
                        normalizedCode,
                        String.valueOf(maxAttempts)
                );
                if (Long.valueOf(1L).equals(result)) {
                    fallbackEntries.remove(phone);
                    return;
                }
                if (Long.valueOf(-2L).equals(result)) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码错误次数过多，请重新获取");
                }
                if (Long.valueOf(0L).equals(result)) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码不正确，请重新核对");
                }
                if (Long.valueOf(-1L).equals(result)) {
                    // 发送时若曾降级写在本机内存、校验时 Redis 恢复，则继续尝试核对本机降级记录
                    if (fallbackEntries.containsKey(phone)) {
                        verifyAndConsumeFallback(phone, normalizedCode);
                        return;
                    }
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码不存在或已过期，请重新获取");
                }
                log.warn("校验 Redis 短信验证码返回空结果，已降级核对本机内存，phone={}", PhoneMaskUtil.mask(phone));
            } catch (BusinessException ex) {
                throw ex;
            } catch (Exception ex) {
                log.warn("校验 Redis 短信验证码失败，已降级核对本机内存，phone={}，原因={}",
                        PhoneMaskUtil.mask(phone), ex.getMessage());
            }
        }

        // 2、未启用 Redis 或发生异常时，回退本机内存校验流程
        verifyAndConsumeFallback(phone, normalizedCode);
    }

    /**
     * 将验证码和冷却时间写入本机内存降级缓存
     *
     * @param phone           手机号
     * @param code            6 位验证码
     * @param now             当前时间
     * @param expireSeconds   有效时长（秒）
     * @param cooldownSeconds 冷却时长（秒）
     * @author xiaoqi
     * @date 2026-12-06
     */
    private void saveToFallback(
            String phone,
            String code,
            Instant now,
            int expireSeconds,
            int cooldownSeconds
    ) {
        fallbackEntries.put(phone, new SmsEntry(
                code,
                now.plusSeconds(expireSeconds),
                now.plusSeconds(cooldownSeconds),
                0
        ));
    }

    /**
     * 在本机内存降级缓存中执行验证码校验、错次累计与一次性销毁
     *
     * @param phone 手机号
     * @param code  用户填写的验证码
     * @author xiaoqi
     * @date 2026-12-06
     */
    private void verifyAndConsumeFallback(String phone, String code) {
        Instant now = clock.instant();
        SmsEntry entry = fallbackEntries.get(phone);
        if (entry == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码不存在或已过期，请重新获取");
        }
        if (entry.expireAt().isBefore(now)) {
            fallbackEntries.remove(phone);
            throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码已过期，请重新获取");
        }
        if (!entry.code().equals(code)) {
            int nextAttempts = entry.failedAttempts() + 1;
            int maxAttempts = Math.max(1, appProperties.getSms().getMaxAttempts());
            if (nextAttempts >= maxAttempts) {
                fallbackEntries.remove(phone);
                throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码错误次数过多，请重新获取");
            }
            fallbackEntries.put(phone, entry.withFailedAttempts(nextAttempts));
            throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码不正确，请重新核对");
        }
        fallbackEntries.remove(phone);
    }

    /**
     * 获取当前可用且已启用的 StringRedisTemplate 实例
     *
     * @return 可用时返回模板实例，否则返回 null
     * @author xiaoqi
     * @date 2026-12-06
     */
    private StringRedisTemplate availableTemplate() {
        if (!appProperties.getCache().isRedisEnabled()) {
            return null;
        }
        if (directRedisTemplate != null) {
            return directRedisTemplate;
        }
        return redisTemplateProvider == null ? null : redisTemplateProvider.getIfAvailable();
    }

    /**
     * 清理已经过期的本机降级记录，避免长期占用内存
     *
     * @param now 当前时间
     * @author xiaoqi
     * @date 2026-11-30
     */
    private void purgeExpiredFallback(Instant now) {
        fallbackEntries.entrySet().removeIf(item -> item.getValue().expireAt().isBefore(now));
    }

    /**
     * 本机内存降级使用的验证码记录
     *
     * @param code           6 位验证码文本
     * @param expireAt       过期截止时间
     * @param cooldownUntil  重发冷却截止时间
     * @param failedAttempts 累计输错次数
     * @author xiaoqi
     * @date 2026-12-06
     */
    private record SmsEntry(String code, Instant expireAt, Instant cooldownUntil, int failedAttempts) {
        private SmsEntry withFailedAttempts(int nextAttempts) {
            return new SmsEntry(code, expireAt, cooldownUntil, nextAttempts);
        }
    }
}
