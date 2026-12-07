package com.aihealth.module.auth.service;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.util.PhoneMaskUtil;
import com.aihealth.config.AppProperties;
import com.aihealth.module.auth.enums.SmsScene;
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
 * 短信验证码仓库（优先使用 Redis + Lua 原子脚本保障 5 分钟过期、60 秒发送冷却、手机号与 IP 的小时/天级频次上限及错次作废，Redis 不可用时自动降级本机内存）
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

    /** Redis 手机号小时级发送计数键前缀 */
    static final String KEY_RATE_PHONE_HOUR_PREFIX = "aihealth:auth:sms:rate:phone:hour:";

    /** Redis 手机号天级发送计数键前缀 */
    static final String KEY_RATE_PHONE_DAY_PREFIX = "aihealth:auth:sms:rate:phone:day:";

    /** Redis 客户端 IP 小时级发送计数键前缀 */
    static final String KEY_RATE_IP_HOUR_PREFIX = "aihealth:auth:sms:rate:ip:hour:";

    /** Redis 客户端 IP 天级发送计数键前缀 */
    static final String KEY_RATE_IP_DAY_PREFIX = "aihealth:auth:sms:rate:ip:day:";

    /**
     * 发送阶段原子 Lua 脚本：先校验 60 秒冷却，再校验手机号与 IP 的小时级、天级发送频次，
     * 全部通过后才写入冷却标记、验证码哈希并统一计数；任一步超限都不会产生副作用。
     * 返回 0 表示冷却中，11/12 表示手机号小时/天级超限，13/14 表示 IP 小时/天级超限，1 表示成功
     */
    private static final DefaultRedisScript<Long> SAVE_SCRIPT = new DefaultRedisScript<>(
            """
            if redis.call('EXISTS', KEYS[1]) == 1 then
              return 0
            end
            local limits = {tonumber(ARGV[4]), tonumber(ARGV[5]), tonumber(ARGV[6]), tonumber(ARGV[7])}
            local windows = {3600, 86400, 3600, 86400}
            for i = 1, 4 do
              local current = tonumber(redis.call('GET', KEYS[i + 2]) or '0')
              if current >= limits[i] then
                return 10 + i
              end
            end
            redis.call('SET', KEYS[1], '1', 'EX', tonumber(ARGV[1]))
            redis.call('HSET', KEYS[2], 'code', ARGV[2], 'attempts', '0')
            redis.call('EXPIRE', KEYS[2], tonumber(ARGV[3]))
            for i = 1, 4 do
              local current = redis.call('INCR', KEYS[i + 2])
              if current == 1 then
                redis.call('EXPIRE', KEYS[i + 2], windows[i])
              end
            end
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

    /** 本机降级存储的发送冷却截止时间（键为手机号，防止切换场景绕过冷却） */
    private final ConcurrentHashMap<String, Instant> fallbackCooldowns = new ConcurrentHashMap<>();

    /** 本机降级发送频次窗口计数：键为“维度:手机号或IP”，值包含窗口内次数与过期时间 */
    private final ConcurrentHashMap<String, RateWindow> fallbackRateWindows = new ConcurrentHashMap<>();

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
     * 生成 6 位随机验证码并保存（默认登录场景，同一个手机号 60 秒内不能重复发）
     *
     * @param phone 手机号
     * @return 生成好的 6 位数字验证码
     * @author xiaoqi
     * @date 2026-12-06
     */
    public String generateAndSave(String phone) {
        return generateAndSave(SmsScene.LOGIN, phone, "");
    }

    /**
     * 生成 6 位随机验证码并保存（默认登录场景），同时按手机号和客户端 IP 校验小时级、天级发送频次上限
     *
     * @param phone    手机号
     * @param clientIp 客户端 IP（用于 IP 维度限频，允许为空）
     * @return 生成好的 6 位数字验证码
     * @author xiaoqi
     * @date 2026-12-07
     */
    public String generateAndSave(String phone, String clientIp) {
        return generateAndSave(SmsScene.LOGIN, phone, clientIp);
    }

    /**
     * 按业务场景生成 6 位随机验证码并隔离保存，同时按手机号和客户端 IP 校验 60 秒冷却与频次上限
     *
     * @param scene    业务场景枚举（为空时默认登录场景）
     * @param phone    手机号
     * @param clientIp 客户端 IP（用于 IP 维度限频，允许为空）
     * @return 生成好的 6 位数字验证码
     * @author xiaoqi
     * @date 2026-12-07
     */
    public String generateAndSave(SmsScene scene, String phone, String clientIp) {
        SmsScene resolvedScene = scene == null ? SmsScene.LOGIN : scene;
        String scopedKey = buildScopedKey(resolvedScene, phone);
        Instant now = clock.instant();
        int expireSeconds = Math.max(1, appProperties.getSms().getExpireSeconds());
        int cooldownSeconds = Math.max(1, appProperties.getSms().getCooldownSeconds());
        String normalizedIp = clientIp == null ? "" : clientIp.trim();

        // 1、先清理本机降级记录并校验本机侧是否仍在冷却期，兼容降级后 Redis 恢复的边界切换
        purgeExpiredFallback(now);
        Instant fallbackCooldown = fallbackCooldowns.get(phone);
        if (fallbackCooldown != null && fallbackCooldown.isAfter(now)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码发送过于频繁，请稍后再试");
        }

        // 2、随机生成一个 6 位数字验证码（严禁写死万能验证码）
        String code = String.format("%06d", secureRandom.nextInt(1_000_000));

        // 3、优先通过 Lua 脚本原子完成冷却校验、频次校验与按场景隔离写入，任一环节超限都不会产生副作用
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                Long result = redisTemplate.execute(
                        SAVE_SCRIPT,
                        List.of(
                                KEY_COOLDOWN_PREFIX + phone,
                                KEY_CODE_PREFIX + scopedKey,
                                KEY_RATE_PHONE_HOUR_PREFIX + phone,
                                KEY_RATE_PHONE_DAY_PREFIX + phone,
                                KEY_RATE_IP_HOUR_PREFIX + normalizedIp,
                                KEY_RATE_IP_DAY_PREFIX + normalizedIp
                        ),
                        String.valueOf(cooldownSeconds),
                        code,
                        String.valueOf(expireSeconds),
                        String.valueOf(appProperties.getSms().getPhoneHourLimit()),
                        String.valueOf(appProperties.getSms().getPhoneDayLimit()),
                        String.valueOf(appProperties.getSms().getIpHourLimit()),
                        String.valueOf(appProperties.getSms().getIpDayLimit())
                );
                if (Long.valueOf(0L).equals(result)) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码发送过于频繁，请稍后再试");
                }
                if (Long.valueOf(1L).equals(result)) {
                    fallbackEntries.remove(scopedKey);
                    fallbackCooldowns.remove(phone);
                    return code;
                }
                if (Long.valueOf(11L).equals(result)) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "该手机号获取验证码过于频繁，请稍后再试");
                }
                if (Long.valueOf(12L).equals(result)) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "该手机号今日获取验证码次数已达上限，请明天再试");
                }
                if (Long.valueOf(13L).equals(result)) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "当前网络获取验证码过于频繁，请稍后再试");
                }
                if (Long.valueOf(14L).equals(result)) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "当前网络今日获取验证码次数已达上限，请明天再试");
                }
                log.warn("写入 Redis 短信验证码返回空结果，已降级使用本机内存，phone={}", PhoneMaskUtil.mask(phone));
            } catch (BusinessException ex) {
                throw ex;
            } catch (Exception ex) {
                log.warn("写入 Redis 短信验证码失败，已降级使用本机内存，phone={}，原因={}",
                        PhoneMaskUtil.mask(phone), ex.getMessage());
            }
        }

        // 4、未启用 Redis 或发生异常时，执行本机维度的频次校验并写入本机内存作为安全降级兜底
        checkFallbackRateLimits(phone, normalizedIp, now);
        saveToFallback(scopedKey, phone, code, now, expireSeconds, cooldownSeconds);
        return code;
    }

    /**
     * 核对用户输入的验证码（默认登录场景），对了就立刻删掉（保证只能用一次）
     *
     * @param phone 手机号
     * @param code  用户填写的 6 位验证码
     * @author xiaoqi
     * @date 2026-12-06
     */
    public void verifyAndConsume(String phone, String code) {
        verifyAndConsume(SmsScene.LOGIN, phone, code);
    }

    /**
     * 按业务场景核对用户输入的验证码，核对成功后立即消费销毁，严禁跨场景混用
     *
     * @param scene 业务场景枚举
     * @param phone 手机号
     * @param code  用户填写的 6 位验证码
     * @author xiaoqi
     * @date 2026-12-07
     */
    public void verifyAndConsume(SmsScene scene, String phone, String code) {
        SmsScene resolvedScene = scene == null ? SmsScene.LOGIN : scene;
        String scopedKey = buildScopedKey(resolvedScene, phone);
        String normalizedCode = code == null ? "" : code;
        int maxAttempts = Math.max(1, appProperties.getSms().getMaxAttempts());

        // 1、优先通过 Lua 脚本在 Redis 中原子完成核对、计数与一次性消费
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                Long result = redisTemplate.execute(
                        VERIFY_SCRIPT,
                        List.of(KEY_CODE_PREFIX + scopedKey),
                        normalizedCode,
                        String.valueOf(maxAttempts)
                );
                if (Long.valueOf(1L).equals(result)) {
                    fallbackEntries.remove(scopedKey);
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
                    if (fallbackEntries.containsKey(scopedKey)) {
                        verifyAndConsumeFallback(scopedKey, normalizedCode);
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
        verifyAndConsumeFallback(scopedKey, normalizedCode);
    }

    private String buildScopedKey(SmsScene scene, String phone) {
        return scene.name() + ":" + phone;
    }

    /**
     * 将验证码和冷却时间写入本机内存降级缓存
     *
     * @param scopedKey       场景与手机号组合键
     * @param phone           手机号（用于维护统一冷却期）
     * @param code            6 位验证码
     * @param now             当前时间
     * @param expireSeconds   有效时长（秒）
     * @param cooldownSeconds 冷却时长（秒）
     * @author xiaoqi
     * @date 2026-12-06
     */
    private void saveToFallback(
            String scopedKey,
            String phone,
            String code,
            Instant now,
            int expireSeconds,
            int cooldownSeconds
    ) {
        Instant cooldownUntil = now.plusSeconds(cooldownSeconds);
        fallbackEntries.put(scopedKey, new SmsEntry(
                code,
                now.plusSeconds(expireSeconds),
                cooldownUntil,
                0
        ));
        fallbackCooldowns.put(phone, cooldownUntil);
    }

    /**
     * 在本机内存降级缓存中执行验证码校验、错次累计与一次性销毁
     *
     * @param scopedKey 场景与手机号组合键
     * @param code      用户填写的验证码
     * @author xiaoqi
     * @date 2026-12-06
     */
    private void verifyAndConsumeFallback(String scopedKey, String code) {
        Instant now = clock.instant();
        SmsEntry entry = fallbackEntries.get(scopedKey);
        if (entry == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码不存在或已过期，请重新获取");
        }
        if (entry.expireAt().isBefore(now)) {
            fallbackEntries.remove(scopedKey);
            throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码已过期，请重新获取");
        }
        if (!entry.code().equals(code)) {
            int nextAttempts = entry.failedAttempts() + 1;
            int maxAttempts = Math.max(1, appProperties.getSms().getMaxAttempts());
            if (nextAttempts >= maxAttempts) {
                fallbackEntries.remove(scopedKey);
                throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码错误次数过多，请重新获取");
            }
            fallbackEntries.put(scopedKey, entry.withFailedAttempts(nextAttempts));
            throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码不正确，请重新核对");
        }
        fallbackEntries.remove(scopedKey);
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
        fallbackCooldowns.entrySet().removeIf(item -> !item.getValue().isAfter(now));
    }

    /**
     * 在本机降级模式下校验手机号与 IP 的小时级、天级发送频次，超限直接拒绝，全部通过后统一计数
     *
     * @param phone    手机号
     * @param clientIp 客户端 IP
     * @param now      当前时间
     * @author xiaoqi
     * @date 2026-12-07
     */
    private void checkFallbackRateLimits(String phone, String clientIp, Instant now) {
        AppProperties.Sms sms = appProperties.getSms();
        List<RateCheck> checks = List.of(
                new RateCheck("phone-hour:" + phone, sms.getPhoneHourLimit(), 3600L, "该手机号获取验证码过于频繁，请稍后再试"),
                new RateCheck("phone-day:" + phone, sms.getPhoneDayLimit(), 86400L, "该手机号今日获取验证码次数已达上限，请明天再试"),
                new RateCheck("ip-hour:" + clientIp, sms.getIpHourLimit(), 3600L, "当前网络获取验证码过于频繁，请稍后再试"),
                new RateCheck("ip-day:" + clientIp, sms.getIpDayLimit(), 86400L, "当前网络今日获取验证码次数已达上限，请明天再试")
        );
        // 降级模式为单机内存，统一加锁保证“先全部校验、再全部计数”的原子性
        synchronized (fallbackRateWindows) {
            fallbackRateWindows.entrySet().removeIf(item -> !item.getValue().expireAt().isAfter(now));
            RateWindow[] nextWindows = new RateWindow[checks.size()];
            for (int i = 0; i < checks.size(); i++) {
                RateCheck check = checks.get(i);
                RateWindow existing = fallbackRateWindows.get(check.key());
                int count = 0;
                Instant expireAt = now.plusSeconds(check.windowSeconds());
                if (existing != null && existing.expireAt().isAfter(now)) {
                    count = existing.count();
                    expireAt = existing.expireAt();
                }
                if (count >= Math.max(1, check.limit())) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, check.message());
                }
                nextWindows[i] = new RateWindow(count + 1, expireAt);
            }
            for (int i = 0; i < checks.size(); i++) {
                fallbackRateWindows.put(checks.get(i).key(), nextWindows[i]);
            }
        }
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

    /**
     * 单条发送频次校验规则
     *
     * @param key           频次维度键（维度名称与手机号或 IP 组合）
     * @param limit         窗口内允许的最大发送次数
     * @param windowSeconds 窗口时长（秒）
     * @param message       超限时返回给用户的提示
     * @author xiaoqi
     * @date 2026-12-07
     */
    private record RateCheck(String key, int limit, long windowSeconds, String message) {
    }

    /**
     * 本机降级模式下的频次窗口计数
     *
     * @param count    当前窗口内已发送次数
     * @param expireAt 窗口过期截止时间
     * @author xiaoqi
     * @date 2026-12-07
     */
    private record RateWindow(int count, Instant expireAt) {
    }
}
