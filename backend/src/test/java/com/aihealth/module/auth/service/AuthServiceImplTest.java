package com.aihealth.module.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.oss.AliyunOssService;
import com.aihealth.config.AppProperties;
import com.aihealth.module.auth.dto.SmsLoginDTO;
import com.aihealth.module.auth.entity.SysUser;
import com.aihealth.module.auth.entity.UserAgreementLog;
import com.aihealth.module.auth.mapper.SysUserMapper;
import com.aihealth.module.auth.mapper.UserAgreementLogMapper;
import com.aihealth.module.auth.service.impl.AuthServiceImpl;
import com.aihealth.module.auth.service.impl.UserServiceImpl;
import com.aihealth.module.auth.vo.LoginVO;
import com.aihealth.module.library.service.HealthLibraryService;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.TokenBlacklistStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 认证服务业务单元测试
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private UserAgreementLogMapper userAgreementLogMapper;
    @Mock
    private AliyunOssService aliyunOssService;
    @Mock
    private HealthLibraryService healthLibraryService;

    private SmsCodeStore smsCodeStore;
    private JwtTokenProvider jwtTokenProvider;
    private TokenBlacklistStore tokenBlacklistStore;
    private AuthServiceImpl authService;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties();
        properties.getJwt().setSecret("ai-health-unit-test-jwt-secret-key-at-least-32-bytes");
        properties.getJwt().setExpireSeconds(3600L);
        properties.getSms().setExpireSeconds(300);
        properties.getSms().setCooldownSeconds(60);
        properties.getSms().setMaxAttempts(5);

        smsCodeStore = new SmsCodeStore(properties);
        jwtTokenProvider = new JwtTokenProvider(properties);
        tokenBlacklistStore = new TokenBlacklistStore();
        UserService userService = new UserServiceImpl(sysUserMapper, aliyunOssService, healthLibraryService);

        authService = new AuthServiceImpl(
                smsCodeStore,
                sysUserMapper,
                userAgreementLogMapper,
                userService,
                jwtTokenProvider,
                tokenBlacklistStore,
                properties
        );
    }

    @Test
    @DisplayName("未同意用户协议时应拦截登录")
    void shouldRejectLoginWhenAgreementNotAccepted() {
        SmsLoginDTO dto = new SmsLoginDTO("13800138000", "123456", false, "v1.0");

        assertThatThrownBy(() -> authService.loginBySms(dto, "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("同意服务条款与隐私政策");

        verifyNoInteractions(sysUserMapper, userAgreementLogMapper);
    }

    @Test
    @DisplayName("新用户验证码登录成功时应自动建号、写入 3 类协议留痕并签发 JWT")
    void shouldCreateNewUserAndLogAgreementsOnFirstLogin() {
        String code = smsCodeStore.generateAndSave("13800138000");
        when(sysUserMapper.selectOne(any())).thenReturn(null);
        doAnswer(invocation -> {
            SysUser u = invocation.getArgument(0);
            u.setId(1001L);
            return 1;
        }).when(sysUserMapper).insert(any(SysUser.class));

        LoginVO result = authService.loginBySms(new SmsLoginDTO("13800138000", code, true, "v1.0"), "127.0.0.1");

        assertThat(result.isNewUser()).isTrue();
        assertThat(result.user().userId()).isEqualTo(1001L);
        assertThat(result.user().phoneMasked()).isEqualTo("138****8000");
        assertThat(result.token()).isNotBlank();
        assertThat(jwtTokenProvider.parseToken(result.token())).isPresent();
        verify(userAgreementLogMapper, times(3)).insert(any(UserAgreementLog.class));
    }

    @Test
    @DisplayName("被禁用老用户尝试登录时应拒绝并抛出 403 业务异常")
    void shouldRejectDisabledUserLogin() {
        String code = smsCodeStore.generateAndSave("13800138001");
        SysUser disabledUser = new SysUser();
        disabledUser.setId(2001L);
        disabledUser.setPhone("13800138001");
        disabledUser.setStatus("DISABLED");
        when(sysUserMapper.selectOne(any())).thenReturn(disabledUser);

        assertThatThrownBy(() -> authService.loginBySms(
                new SmsLoginDTO("13800138001", code, true, "v1.0"), "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已被禁用");
    }

    @Test
    @DisplayName("退出登录后应把当前有效 Token 加入黑名单")
    void shouldRevokeTokenOnLogout() {
        String token = jwtTokenProvider.generateToken(1001L, "138****8000", "ROLE_USER");
        authService.logout("Bearer " + token);

        assertThat(tokenBlacklistStore.isRevoked(token)).isTrue();
    }
}
