package com.aihealth.module.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.config.AppProperties;
import com.aihealth.module.auth.dto.AdminLoginDTO;
import com.aihealth.module.auth.dto.ChangeAdminPasswordDTO;
import com.aihealth.module.auth.dto.UpdateAdminProfileDTO;
import com.aihealth.module.auth.entity.SysAdmin;
import com.aihealth.module.auth.mapper.SysAdminMapper;
import com.aihealth.module.auth.service.impl.AdminAuthServiceImpl;
import com.aihealth.module.auth.vo.AdminLoginVO;
import com.aihealth.module.auth.vo.AdminProfileVO;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.LoginUser;
import com.aihealth.security.TokenBlacklistStore;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * 管理端认证服务业务单元测试
 *
 * @author xiaoqi
 * @date 2026-12-04
 */
@ExtendWith(MockitoExtension.class)
class AdminAuthServiceImplTest {

    /** 种子账号统一使用的本地开发密码 */
    private static final String DEFAULT_PASSWORD = "Admin@123456";

    /** 种子超级管理员账号的 BCrypt 密码哈希 */
    private static final String DEFAULT_PASSWORD_HASH =
            "$2a$10$QDBK1ClAWSB6RGwTniZfwuZMcW5XYLS2GrA7GzmELAPaeQTWCfyJe";

    @Mock
    private SysAdminMapper sysAdminMapper;

    private JwtTokenProvider jwtTokenProvider;
    private TokenBlacklistStore tokenBlacklistStore;
    private AdminLoginGuard adminLoginGuard;
    private AdminAuthServiceImpl adminAuthService;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties();
        properties.getJwt().setSecret("ai-health-unit-test-jwt-secret-key-at-least-32-bytes");
        properties.getJwt().setExpireSeconds(3600L);
        jwtTokenProvider = new JwtTokenProvider(properties);
        tokenBlacklistStore = new TokenBlacklistStore();
        adminLoginGuard = new AdminLoginGuard();
        adminAuthService = new AdminAuthServiceImpl(
                sysAdminMapper,
                new BCryptPasswordEncoder(),
                jwtTokenProvider,
                tokenBlacklistStore,
                adminLoginGuard
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("账号密码正确时应更新最近登录时间并签发含 ROLE_ADMIN 与角色编码的令牌")
    void shouldLoginAndIssueTokenWithRoleCode() {
        SysAdmin admin = buildAdmin("SUPER_ADMIN", "ACTIVE");
        when(sysAdminMapper.selectOne(any())).thenReturn(admin);

        AdminLoginVO result = adminAuthService.login(new AdminLoginDTO(" admin ", DEFAULT_PASSWORD));

        assertThat(result.token()).isNotBlank();
        assertThat(result.expiresIn()).isEqualTo(3600L);
        assertThat(result.admin().adminId()).isEqualTo(1L);
        assertThat(result.admin().roleCode()).isEqualTo("SUPER_ADMIN");
        assertThat(result.admin().lastLoginAt()).isNotNull();
        // 令牌必须同时携带统一角色与细分角色编码
        assertThat(jwtTokenProvider.parseToken(result.token())).isPresent();
        assertThat(jwtTokenProvider.parseToken(result.token()).get().role()).isEqualTo("ROLE_ADMIN");
        assertThat(jwtTokenProvider.getRoleCode(result.token())).contains("SUPER_ADMIN");
        verify(sysAdminMapper).updateById(admin);
    }

    @Test
    @DisplayName("密码错误时应返回参数类业务异常且不更新登录时间")
    void shouldRejectWrongPassword() {
        SysAdmin admin = buildAdmin("SUPER_ADMIN", "ACTIVE");
        when(sysAdminMapper.selectOne(any())).thenReturn(admin);

        assertThatThrownBy(() -> adminAuthService.login(new AdminLoginDTO("admin", "wrong-password")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("账号或密码不正确");

        verify(sysAdminMapper, never()).updateById(any(SysAdmin.class));
    }

    @Test
    @DisplayName("账号不存在时应返回与密码错误一致的提示，避免账号被枚举")
    void shouldRejectUnknownAccount() {
        when(sysAdminMapper.selectOne(any())).thenReturn(null);

        assertThatThrownBy(() -> adminAuthService.login(new AdminLoginDTO("nobody", DEFAULT_PASSWORD)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("账号或密码不正确");
    }

    @Test
    @DisplayName("连续 5 次密码错误后应临时锁定，即使密码正确也拒绝登录")
    void shouldLockAccountAfterRepeatedFailures() {
        SysAdmin admin = buildAdmin("SUPER_ADMIN", "ACTIVE");
        when(sysAdminMapper.selectOne(any())).thenReturn(admin);

        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> adminAuthService.login(new AdminLoginDTO("admin", "wrong-password")))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("账号或密码不正确");
        }

        assertThatThrownBy(() -> adminAuthService.login(new AdminLoginDTO("admin", DEFAULT_PASSWORD)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("次数过多");

        verify(sysAdminMapper, never()).updateById(any(SysAdmin.class));
    }

    @Test
    @DisplayName("密码正确但账号被禁用时应拒绝登录")
    void shouldRejectDisabledAdmin() {
        SysAdmin admin = buildAdmin("CONTENT_ADMIN", "DISABLED");
        when(sysAdminMapper.selectOne(any())).thenReturn(admin);

        assertThatThrownBy(() -> adminAuthService.login(new AdminLoginDTO("content_admin", DEFAULT_PASSWORD)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已被禁用");

        verify(sysAdminMapper, never()).updateById(any(SysAdmin.class));
    }

    @Test
    @DisplayName("已登录管理员查询当前信息时应按安全上下文中的 ID 返回资料")
    void shouldReturnCurrentAdminProfile() {
        mockAdminLogin(1L);
        when(sysAdminMapper.selectById(1L)).thenReturn(buildAdmin("SUPER_ADMIN", "ACTIVE"));

        AdminProfileVO profile = adminAuthService.getCurrentAdmin();

        assertThat(profile.adminId()).isEqualTo(1L);
        assertThat(profile.username()).isEqualTo("admin");
        assertThat(profile.roleCode()).isEqualTo("SUPER_ADMIN");
    }

    @Test
    @DisplayName("账号被删除后查询当前信息应返回未登录业务异常")
    void shouldRejectCurrentAdminWhenAccountDeleted() {
        mockAdminLogin(1L);
        when(sysAdminMapper.selectById(1L)).thenReturn(null);

        assertThatThrownBy(() -> adminAuthService.getCurrentAdmin())
                .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.getCode()).isEqualTo(40100));
    }

    @Test
    @DisplayName("修改本人资料应按安全上下文中的管理员 ID 更新姓名并返回最新信息")
    void shouldUpdateOwnProfile() {
        mockAdminLogin(1L);
        SysAdmin admin = buildAdmin("SUPER_ADMIN", "ACTIVE");
        when(sysAdminMapper.selectById(1L)).thenReturn(admin);

        AdminProfileVO updated = adminAuthService.updateProfile(new UpdateAdminProfileDTO("  系统运营主管  "));

        assertThat(updated.realName()).isEqualTo("系统运营主管");
        verify(sysAdminMapper).updateById(admin);
    }

    @Test
    @DisplayName("原密码正确时应使用 BCrypt 更新密码哈希并拉黑当前令牌")
    void shouldChangePasswordAndRevokeCurrentToken() {
        mockAdminLogin(1L);
        SysAdmin admin = buildAdmin("SUPER_ADMIN", "ACTIVE");
        when(sysAdminMapper.selectById(1L)).thenReturn(admin);
        String token = jwtTokenProvider.generateAdminToken(1L, "admin", "SUPER_ADMIN");

        adminAuthService.changePassword(
                new ChangeAdminPasswordDTO(DEFAULT_PASSWORD, "NewAdmin@2026"),
                "Bearer " + token
        );

        assertThat(admin.getPasswordHash()).isNotEqualTo(DEFAULT_PASSWORD_HASH);
        assertThat(new BCryptPasswordEncoder().matches("NewAdmin@2026", admin.getPasswordHash())).isTrue();
        assertThat(tokenBlacklistStore.isRevoked(token)).isTrue();
        verify(sysAdminMapper).updateById(admin);
    }

    @Test
    @DisplayName("修改密码时若原密码不正确应拒绝且不更新数据库")
    void shouldRejectChangePasswordWithWrongOldPassword() {
        mockAdminLogin(1L);
        SysAdmin admin = buildAdmin("SUPER_ADMIN", "ACTIVE");
        when(sysAdminMapper.selectById(1L)).thenReturn(admin);

        assertThatThrownBy(() -> adminAuthService.changePassword(
                new ChangeAdminPasswordDTO("WrongPass123", "NewAdmin@2026"),
                ""
        ))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("原密码不正确");

        verify(sysAdminMapper, never()).updateById(any(SysAdmin.class));
    }

    @Test
    @DisplayName("修改密码时若新密码与原密码相同应拒绝")
    void shouldRejectSameNewPassword() {
        mockAdminLogin(1L);
        SysAdmin admin = buildAdmin("SUPER_ADMIN", "ACTIVE");
        when(sysAdminMapper.selectById(1L)).thenReturn(admin);

        assertThatThrownBy(() -> adminAuthService.changePassword(
                new ChangeAdminPasswordDTO(DEFAULT_PASSWORD, DEFAULT_PASSWORD),
                ""
        ))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("新密码不能与原密码相同");

        verify(sysAdminMapper, never()).updateById(any(SysAdmin.class));
    }

    /**
     * 构造一个可用的管理员实体
     *
     * @param roleCode 角色编码
     * @param status   账号状态
     * @return 管理员实体
     * @author xiaoqi
     * @date 2026-12-04
     */
    private SysAdmin buildAdmin(String roleCode, String status) {
        SysAdmin admin = new SysAdmin();
        admin.setId(1L);
        admin.setUsername("admin");
        admin.setPasswordHash(DEFAULT_PASSWORD_HASH);
        admin.setRealName("超级管理员");
        admin.setRoleCode(roleCode);
        admin.setStatus(status);
        return admin;
    }

    /**
     * 往安全上下文里放入一个已登录的管理员身份
     *
     * @param adminId 管理员 ID
     * @author xiaoqi
     * @date 2026-12-04
     */
    private void mockAdminLogin(Long adminId) {
        LoginUser loginUser = new LoginUser(adminId, "admin", "ROLE_ADMIN");
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                loginUser,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
        );
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
