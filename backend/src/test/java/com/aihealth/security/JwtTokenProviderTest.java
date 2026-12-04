package com.aihealth.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.aihealth.config.AppProperties;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * JWT 令牌签发与解析单元测试
 */
class JwtTokenProviderTest {

    private JwtTokenProvider jwtTokenProvider;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties();
        properties.getJwt().setSecret("ai-health-unit-test-jwt-secret-key-at-least-32-bytes");
        properties.getJwt().setExpireSeconds(3600L);
        jwtTokenProvider = new JwtTokenProvider(properties);
    }

    @Test
    @DisplayName("签发的 ROLE_USER 与 ROLE_ADMIN 令牌应能正确解析出用户 ID 与角色")
    void shouldGenerateAndParseUserAndAdminTokens() {
        String userToken = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");
        Optional<LoginUser> parsedUser = jwtTokenProvider.parseToken(userToken);

        assertThat(parsedUser).isPresent();
        assertThat(parsedUser.get().userId()).isEqualTo(101L);
        assertThat(parsedUser.get().subject()).isEqualTo("138****8000");
        assertThat(parsedUser.get().role()).isEqualTo("ROLE_USER");

        String adminToken = jwtTokenProvider.generateToken(1L, "admin", "ROLE_ADMIN");
        Optional<LoginUser> parsedAdmin = jwtTokenProvider.parseToken(adminToken);

        assertThat(parsedAdmin).isPresent();
        assertThat(parsedAdmin.get().userId()).isEqualTo(1L);
        assertThat(parsedAdmin.get().role()).isEqualTo("ROLE_ADMIN");
    }

    @Test
    @DisplayName("管理端令牌应携带细分角色编码，患者端令牌不应携带")
    void shouldExposeRoleCodeOnlyForAdminToken() {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "CONTENT_ADMIN");
        assertThat(jwtTokenProvider.getRoleCode(adminToken)).contains("CONTENT_ADMIN");
        assertThat(jwtTokenProvider.parseToken(adminToken)).isPresent();
        assertThat(jwtTokenProvider.parseToken(adminToken).get().role()).isEqualTo("ROLE_ADMIN");

        String userToken = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");
        assertThat(jwtTokenProvider.getRoleCode(userToken)).isEmpty();
    }

    @Test
    @DisplayName("篡改或非法的 JWT 字符串应返回空结果")
    void shouldRejectTamperedOrMalformedToken() {
        String token = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");
        String tampered = token + "x";

        assertThat(jwtTokenProvider.parseToken(tampered)).isEmpty();
        assertThat(jwtTokenProvider.parseToken("not-a-jwt")).isEmpty();
        assertThat(jwtTokenProvider.parseToken("")).isEmpty();
    }
}
