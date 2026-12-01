package com.aihealth.security;

import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * 退出登录后的 Token 黑名单（存在本机内存里，保证退出后旧 Token 立刻失效，不用额外装 Redis）
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Component
public class TokenBlacklistStore {

    /** 存放已退出但还没自然过期的 Token：键是 Token 字符串，值是它的过期时间 */
    private final ConcurrentHashMap<String, Instant> revokedTokens = new ConcurrentHashMap<>();

    /**
     * 把某个 Token 拉入黑名单
     *
     * @param token    要作废的 JWT 字符串
     * @param expireAt 这个 Token 本身什么时候过期
     * @author xiaoqi
     * @date 2026-11-30
     */
    public void revoke(String token, Instant expireAt) {
        // 1、空值直接跳过
        if (token == null || token.isBlank() || expireAt == null) {
            return;
        }
        // 2、顺手清掉早就自然过期的旧记录，省得越攒越多
        purgeExpired();
        // 3、如果这会儿还没过期，就记进黑名单拦截它
        if (expireAt.isAfter(Instant.now())) {
            revokedTokens.put(token, expireAt);
        }
    }

    /**
     * 检查一个 Token 是不是已经在黑名单里
     *
     * @param token JWT 字符串
     * @return true 表示已经退出作废了，不能再用
     * @author xiaoqi
     * @date 2026-11-30
     */
    public boolean isRevoked(String token) {
        // 1、空值默认不算在黑名单里
        if (token == null || token.isBlank()) {
            return false;
        }
        Instant expireAt = revokedTokens.get(token);
        if (expireAt == null) {
            return false;
        }
        // 2、如果记录已经过了自然过期时间，删掉并返回未在黑名单
        if (expireAt.isBefore(Instant.now())) {
            revokedTokens.remove(token);
            return false;
        }
        // 3、还在有效期内且查到了，说明已经被主动注销
        return true;
    }

    /**
     * 清理已经过期的黑名单记录，避免内存占用一直涨
     *
     * @author xiaoqi
     * @date 2026-11-30
     */
    private void purgeExpired() {
        Instant now = Instant.now();
        revokedTokens.entrySet().removeIf(entry -> entry.getValue().isBefore(now));
    }
}
