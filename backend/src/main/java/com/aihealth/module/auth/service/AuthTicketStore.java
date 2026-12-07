package com.aihealth.module.auth.service;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.config.AppProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * 一次性认证短时凭证仓库：用于存储找回密码校验后的 resetTicket（5 分钟）与首次微信登录绑定手机号的 bindTicket（5 分钟）
 *
 * @author xiaoqi
 * @date 2026-12-07
 */
@Slf4j
@Component
public class AuthTicketStore {

    /** 找回密码一次性凭证有效时长（秒） */
    public static final int TICKET_TTL_SECONDS = 300;

    /** Redis 找回密码凭证键前缀 */
    static final String KEY_RESET_PREFIX = "aihealth:auth:ticket:reset:";

    /** Redis 微信绑定凭证键前缀 */
    static final String KEY_WECHAT_BIND_PREFIX = "aihealth:auth:ticket:wxbind:";

    /**
     * 原子读取并按期望值校验后消费凭证的 Lua 脚本：
     * - 返回 "OK" 表示校验通过或直接消费成功（值为空校验参数时直接返回存储值）
     */
    private static final DefaultRedisScript<String> GET_AND_DEL_SCRIPT = new DefaultRedisScript<>(
            """
            local val = redis.call('GET', KEYS[1])
            if not val then
              return nil
            end
            redis.call('DEL', KEYS[1])
            return val
            """,
            String.class
    );

    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    private final StringRedisTemplate directRedisTemplate;
    private final ObjectProvider<AppProperties> appPropertiesProvider;
    private final AppProperties directAppProperties;
    private final Clock clock;

    /** 本机内存降级存储 */
    private final ConcurrentHashMap<String, TicketEntry> fallbackTickets = new ConcurrentHashMap<>();

    /**
     * Spring 注入构造方法
     *
     * @param redisTemplateProvider Redis 模板提供器
     * @param appPropertiesProvider 业务配置提供器
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Autowired
    public AuthTicketStore(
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
     * 纯本机内存构造方法，供单元测试直接实例化
     *
     * @author xiaoqi
     * @date 2026-12-07
     */
    public AuthTicketStore() {
        this((StringRedisTemplate) null, null, Clock.systemDefaultZone());
    }

    AuthTicketStore(StringRedisTemplate redisTemplate, AppProperties appProperties, Clock clock) {
        this.redisTemplateProvider = null;
        this.directRedisTemplate = redisTemplate;
        this.appPropertiesProvider = null;
        this.directAppProperties = appProperties;
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
    }

    /**
     * 签发找回密码一次性凭证，绑定校验通过的手机号
     *
     * @param phone 已通过短信验证码核验的手机号
     * @return 一次性 resetTicket
     * @author xiaoqi
     * @date 2026-12-07
     */
    public String issueResetTicket(String phone) {
        String ticket = UUID.randomUUID().toString().replace("-", "");
        save(KEY_RESET_PREFIX + ticket, phone);
        return ticket;
    }

    /**
     * 核验并消费找回密码一次性凭证，确保与提交重置的手机号一致
     *
     * @param ticket        客户端提交的 resetTicket
     * @param expectedPhone 期望对应的手机号
     * @author xiaoqi
     * @date 2026-12-07
     */
    public void consumeResetTicket(String ticket, String expectedPhone) {
        if (ticket == null || ticket.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "重置凭证无效或已过期，请重新验证手机号");
        }
        String storedPhone = consume(KEY_RESET_PREFIX + ticket.trim());
        if (storedPhone == null || !storedPhone.equals(expectedPhone)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "重置凭证无效或已过期，请重新验证手机号");
        }
    }

    /**
     * 签发微信首次登录绑定手机号的一次性凭证
     *
     * @param wxOpenid 微信用户唯一标识
     * @return 一次性 bindTicket
     * @author xiaoqi
     * @date 2026-12-07
     */
    public String issueWechatBindTicket(String wxOpenid) {
        String ticket = UUID.randomUUID().toString().replace("-", "");
        save(KEY_WECHAT_BIND_PREFIX + ticket, wxOpenid);
        return ticket;
    }

    /**
     * 消费微信绑定手机号的一次性凭证并返回绑定的微信 OpenID
     *
     * @param ticket 客户端提交的 bindTicket
     * @return 对应的微信 OpenID
     * @author xiaoqi
     * @date 2026-12-07
     */
    public String consumeWechatBindTicket(String ticket) {
        if (ticket == null || ticket.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "微信绑定会话已过期，请重新点击微信快捷登录");
        }
        String openid = consume(KEY_WECHAT_BIND_PREFIX + ticket.trim());
        if (openid == null || openid.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "微信绑定会话已过期，请重新点击微信快捷登录");
        }
        return openid;
    }

    /**
     * 只读检查微信绑定凭证是否仍然有效，避免短信验证码填错提前作废凭证
     *
     * @param ticket 客户端提交的 bindTicket
     * @author xiaoqi
     * @date 2026-12-07
     */
    public void assertWechatBindTicketValid(String ticket) {
        if (ticket == null || ticket.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "微信绑定会话已过期，请重新点击微信快捷登录");
        }
        String key = KEY_WECHAT_BIND_PREFIX + ticket.trim();
        Instant now = clock.instant();
        purgeExpiredFallback(now);
        TicketEntry local = fallbackTickets.get(key);
        if (local != null && local.expireAt().isAfter(now)) {
            return;
        }
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                String value = redisTemplate.opsForValue().get(key);
                if (value != null && !value.isBlank()) {
                    return;
                }
            } catch (Exception ex) {
                log.warn("校验 Redis 微信绑定凭证异常，原因={}", ex.getMessage());
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "微信绑定会话已过期，请重新点击微信快捷登录");
    }

    private void save(String fullKey, String value) {
        Instant now = clock.instant();
        purgeExpiredFallback(now);
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().set(fullKey, value, TICKET_TTL_SECONDS, TimeUnit.SECONDS);
                fallbackTickets.remove(fullKey);
                return;
            } catch (Exception ex) {
                log.warn("写入 Redis 认证凭证失败，已降级本机内存，原因={}", ex.getMessage());
            }
        }
        fallbackTickets.put(fullKey, new TicketEntry(value, now.plusSeconds(TICKET_TTL_SECONDS)));
    }

    private String consume(String fullKey) {
        Instant now = clock.instant();
        purgeExpiredFallback(now);
        StringRedisTemplate redisTemplate = availableTemplate();
        if (redisTemplate != null) {
            try {
                String val = redisTemplate.execute(GET_AND_DEL_SCRIPT, List.of(fullKey));
                if (val != null) {
                    fallbackTickets.remove(fullKey);
                    return val;
                }
            } catch (Exception ex) {
                log.warn("读取并消费 Redis 认证凭证异常，已降级本机内存，原因={}", ex.getMessage());
            }
        }
        TicketEntry entry = fallbackTickets.remove(fullKey);
        if (entry == null || !entry.expireAt().isAfter(now)) {
            return null;
        }
        return entry.value();
    }

    private void purgeExpiredFallback(Instant now) {
        fallbackTickets.entrySet().removeIf(item -> !item.getValue().expireAt().isAfter(now));
    }

    private StringRedisTemplate availableTemplate() {
        AppProperties props = directAppProperties != null
                ? directAppProperties
                : (appPropertiesProvider == null ? null : appPropertiesProvider.getIfAvailable());
        if (props != null && !props.getCache().isRedisEnabled()) {
            return null;
        }
        if (directRedisTemplate != null) {
            return directRedisTemplate;
        }
        return redisTemplateProvider == null ? null : redisTemplateProvider.getIfAvailable();
    }

    /**
     * 本机内存凭证条目
     *
     * @param value    凭证绑定的业务值
     * @param expireAt 过期时间
     * @author xiaoqi
     * @date 2026-12-07
     */
    private record TicketEntry(String value, Instant expireAt) {
    }
}
