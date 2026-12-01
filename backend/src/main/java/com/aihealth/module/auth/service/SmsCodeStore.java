package com.aihealth.module.auth.service;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.config.AppProperties;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 短信验证码内存仓库（本地开发用，带有效期、重发冷却和错次作废，不用装 Redis）
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Component
public class SmsCodeStore {

    private final AppProperties appProperties;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();
    private final ConcurrentHashMap<String, SmsEntry> entries = new ConcurrentHashMap<>();

    /**
     * 默认构造方法，使用系统当前时钟
     *
     * @param appProperties 自定义配置对象
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Autowired
    public SmsCodeStore(AppProperties appProperties) {
        this(appProperties, Clock.systemDefaultZone());
    }

    /**
     * 带时钟参数的构造方法（方便单元测试控制时间流逝）
     *
     * @param appProperties 自定义配置对象
     * @param clock         时间源
     * @author xiaoqi
     * @date 2026-11-30
     */
    public SmsCodeStore(AppProperties appProperties, Clock clock) {
        this.appProperties = appProperties;
        this.clock = clock;
    }

    /**
     * 生成 6 位随机验证码并存进内存（同一个手机号 60 秒内不能重复发）
     *
     * @param phone 手机号
     * @return 生成好的 6 位数字验证码
     * @author xiaoqi
     * @date 2026-11-30
     */
    public String generateAndSave(String phone) {
        Instant now = clock.instant();
        // 1、先顺手清掉已经过期的旧验证码，释放内存
        purgeExpired(now);

        // 2、检查这个手机号是不是还在 60 秒冷却期内
        SmsEntry existing = entries.get(phone);
        if (existing != null && existing.cooldownUntil().isAfter(now)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码发送过于频繁，请稍后再试");
        }

        // 3、随机生成一个 6 位数字验证码（不写死万能验证码）
        String code = String.format("%06d", secureRandom.nextInt(1_000_000));

        // 4、算好过期时间和冷却时间，存进内存里
        int expireSeconds = appProperties.getSms().getExpireSeconds();
        int cooldownSeconds = appProperties.getSms().getCooldownSeconds();
        entries.put(phone, new SmsEntry(
                code,
                now.plusSeconds(expireSeconds),
                now.plusSeconds(cooldownSeconds),
                0
        ));
        return code;
    }

    /**
     * 核对用户输入的验证码，对了就立刻删掉（保证只能用一次）
     *
     * @param phone 手机号
     * @param code  用户填写的 6 位验证码
     * @author xiaoqi
     * @date 2026-11-30
     */
    public void verifyAndConsume(String phone, String code) {
        Instant now = clock.instant();
        // 1、查一下这个手机号有没有发过验证码
        SmsEntry entry = entries.get(phone);
        if (entry == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码不存在或已过期，请重新获取");
        }
        // 2、如果已经超过 5 分钟有效期，直接删掉并提示重新获取
        if (entry.expireAt().isBefore(now)) {
            entries.remove(phone);
            throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码已过期，请重新获取");
        }
        // 3、比对验证码对不对，错太多次就直接作废
        if (!entry.code().equals(code)) {
            int nextAttempts = entry.failedAttempts() + 1;
            int maxAttempts = appProperties.getSms().getMaxAttempts();
            if (nextAttempts >= maxAttempts) {
                entries.remove(phone);
                throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码错误次数过多，请重新获取");
            }
            entries.put(phone, entry.withFailedAttempts(nextAttempts));
            throw new BusinessException(ErrorCode.BAD_REQUEST, "验证码不正确，请重新核对");
        }
        // 4、验证通过后马上删掉，防止同一个验证码重复用来登录
        entries.remove(phone);
    }

    /**
     * 清理已经过期的内存记录
     *
     * @param now 当前时间
     * @author xiaoqi
     * @date 2026-11-30
     */
    private void purgeExpired(Instant now) {
        entries.entrySet().removeIf(item -> item.getValue().expireAt().isBefore(now));
    }

    private record SmsEntry(String code, Instant expireAt, Instant cooldownUntil, int failedAttempts) {
        private SmsEntry withFailedAttempts(int nextAttempts) {
            return new SmsEntry(code, expireAt, cooldownUntil, nextAttempts);
        }
    }
}
