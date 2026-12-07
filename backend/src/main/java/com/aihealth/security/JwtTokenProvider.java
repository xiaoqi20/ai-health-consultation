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
    private static final String CLAIM_ROLE_CODE = "roleCode";
    private static final String ROLE_ADMIN = "ROLE_ADMIN";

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
        // 密钥必须由部署环境注入，严禁使用仓库内置默认值，否则任何拿到源码的人都能伪造令牌
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("未配置 JWT 签名密钥，请通过环境变量 JWT_SECRET 注入至少 32 字节的随机密钥");
        }
        if (secret.getBytes(StandardCharsets.UTF_8).length < 32) {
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
        return buildToken(userId, subject, role, null);
    }

    /**
     * 给登录成功的管理员生成令牌，除统一角色 ROLE_ADMIN 外再携带具体角色编码
     *
     * @param adminId  管理员主键 ID
     * @param username 管理员登录账号
     * @param roleCode 管理员角色编码（SUPER_ADMIN 或 CONTENT_ADMIN）
     * @return 生成好的 JWT 字符串
     * @author xiaoqi
     * @date 2026-12-04
     */
    public String generateAdminToken(Long adminId, String username, String roleCode) {
        return buildToken(adminId, username, ROLE_ADMIN, roleCode);
    }

    /**
     * 统一组装并签名 JWT，患者端不带角色编码，管理端额外写入角色编码声明
     *
     * @param userId   用户或管理员主键 ID
     * @param subject  账号展示标识
     * @param role     统一角色（ROLE_USER 或 ROLE_ADMIN）
     * @param roleCode 细分角色编码（患者端为 null）
     * @return 生成好的 JWT 字符串
     * @author xiaoqi
     * @date 2026-12-04
     */
    private String buildToken(Long userId, String subject, String role, String roleCode) {
        // 1、算好当前时间和过期时间
        Instant now = Instant.now();
        Instant expireAt = now.plusSeconds(appProperties.getJwt().getExpireSeconds());
        // 2、把用户 ID、角色和展示账号装进令牌里
        var builder = Jwts.builder()
                .setSubject(subject)
                .claim(CLAIM_UID, userId)
                .claim(CLAIM_ROLE, role)
                .setIssuedAt(Date.from(now))
                .setExpiration(Date.from(expireAt));
        // 3、管理端令牌额外携带细分角色编码，方便后续超级管理员权限判断
        if (roleCode != null && !roleCode.isBlank()) {
            builder.claim(CLAIM_ROLE_CODE, roleCode);
        }
        // 4、用配置好的密钥进行 HS256 签名并输出字符串
        return builder.signWith(secretKey, SignatureAlgorithm.HS256).compact();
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
        // 1、验签并解析令牌里的字段（过期或被篡改会解析失败）
        Optional<Claims> parsedClaims = parseClaims(token);
        if (parsedClaims.isEmpty()) {
            return Optional.empty();
        }
        Claims claims = parsedClaims.get();
        // 2、取出用户 ID、角色、细分角色编码和账号标识
        Object uidObj = claims.get(CLAIM_UID);
        String role = claims.get(CLAIM_ROLE, String.class);
        String roleCode = claims.get(CLAIM_ROLE_CODE, String.class);
        String normalizedRoleCode = (roleCode == null || roleCode.isBlank()) ? null : roleCode.trim();
        String subject = claims.getSubject();
        if (uidObj == null || role == null || role.isBlank()) {
            return Optional.empty();
        }
        // 3、封装成统一的 LoginUser 返回
        Long userId = uidObj instanceof Number num ? num.longValue() : Long.valueOf(uidObj.toString());
        return Optional.of(new LoginUser(userId, subject == null ? "" : subject, role, normalizedRoleCode));
    }

    /**
     * 读取管理端令牌里的细分角色编码（患者端令牌没有这个声明，返回空）
     *
     * @param token JWT 字符串
     * @return 角色编码（SUPER_ADMIN / CONTENT_ADMIN），无声明或无效令牌返回空
     * @author xiaoqi
     * @date 2026-12-04
     */
    public Optional<String> getRoleCode(String token) {
        Optional<Claims> parsedClaims = parseClaims(token);
        if (parsedClaims.isEmpty()) {
            return Optional.empty();
        }
        String roleCode = parsedClaims.get().get(CLAIM_ROLE_CODE, String.class);
        return roleCode == null || roleCode.isBlank() ? Optional.empty() : Optional.of(roleCode);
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
        // 1、解析令牌拿到过期时间字段
        return parseClaims(token)
                .map(Claims::getExpiration)
                .map(Date::toInstant);
    }

    /**
     * 统一验签并解析 JWT 声明，非法或过期令牌返回空，避免各调用方重复写解析代码
     *
     * @param token JWT 字符串
     * @return 解析成功返回声明集合，失败或过期返回空
     * @author xiaoqi
     * @date 2026-12-04
     */
    private Optional<Claims> parseClaims(String token) {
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
            return Optional.of(claims);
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
