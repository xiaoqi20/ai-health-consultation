package com.aihealth.security;

import com.aihealth.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

/**
 * JWT 令牌工具类，负责登录时发证、请求时验票（患者端和管理端共用这一套）
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Component
public class JwtTokenProvider {

    private static final String CLAIM_UID = "uid";
    private static final String CLAIM_ROLE = "role";

    private final AppProperties appProperties;
    private final SecretKey secretKey;

    /**
     * 初始化加密密钥，确保密钥长度满足 HS256 要求
     *
     * @param appProperties 自定义配置对象
     * @author xiaoqi
     * @date 2026-11-30
     */
    public JwtTokenProvider(AppProperties appProperties) {
        this.appProperties = appProperties;
        String secret = appProperties.getJwt().getSecret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("app.jwt.secret 长度不得少于 32 字节");
        }
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 给登录成功的用户生成一个新的 JWT 令牌
     *
     * @param userId  用户主键 ID
     * @param subject 展示账号（患者是打码手机号，管理员是账号名）
     * @param role    角色名称（ROLE_USER 或 ROLE_ADMIN）
     * @return 生成好的 JWT 字符串
     * @author xiaoqi
     * @date 2026-11-30
     */
    public String generateToken(Long userId, String subject, String role) {
        // 1、算好当前时间和过期时间
        Instant now = Instant.now();
        Instant expireAt = now.plusSeconds(appProperties.getJwt().getExpireSeconds());
        // 2、把用户 ID、角色和展示账号装进令牌里
        // 3、用配置好的密钥进行 HS256 签名并输出字符串
        return Jwts.builder()
                .setSubject(subject)
                .claim(CLAIM_UID, userId)
                .claim(CLAIM_ROLE, role)
                .setIssuedAt(Date.from(now))
                .setExpiration(Date.from(expireAt))
                .signWith(secretKey, SignatureAlgorithm.HS256)
                .compact();
    }

    /**
     * 校验并拆解 JWT 令牌，拿到里面的用户 ID 和角色
     *
     * @param token JWT 字符串
     * @return 解析成功返回 LoginUser，失败或过期返回空
     * @author xiaoqi
     * @date 2026-11-30
     */
    public Optional<LoginUser> parseToken(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            // 1、验签并解析令牌里的字段（过期或被篡改会进 catch）
            Claims claims = Jwts.parserBuilder()
                    .setSigningKey(secretKey)
                    .build()
                    .parseClaimsJws(token)
                    .getBody();
            // 2、取出用户 ID、角色和账号标识
            Object uidObj = claims.get(CLAIM_UID);
            String role = claims.get(CLAIM_ROLE, String.class);
            String subject = claims.getSubject();
            if (uidObj == null || role == null || role.isBlank()) {
                return Optional.empty();
            }
            // 3、封装成统一的 LoginUser 返回
            Long userId = uidObj instanceof Number num ? num.longValue() : Long.valueOf(uidObj.toString());
            return Optional.of(new LoginUser(userId, subject == null ? "" : subject, role));
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    /**
     * 读取令牌的过期时间，退出登录时用来确定黑名单要保留多久
     *
     * @param token JWT 字符串
     * @return 过期时间（无效令牌返回空）
     * @author xiaoqi
     * @date 2026-11-30
     */
    public Optional<Instant> getExpiration(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            // 1、解析令牌拿到过期时间字段
            Claims claims = Jwts.parserBuilder()
                    .setSigningKey(secretKey)
                    .build()
                    .parseClaimsJws(token)
                    .getBody();
            // 2、转成 Instant 返回
            Date exp = claims.getExpiration();
            return exp == null ? Optional.empty() : Optional.of(exp.toInstant());
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    /**
     * 获取配置的令牌有效秒数
     *
     * @return 有效秒数
     * @author xiaoqi
     * @date 2026-11-30
     */
    public long getExpireSeconds() {
        return appProperties.getJwt().getExpireSeconds();
    }
}
