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
import com.aihealth.module.auth.dto.PasswordLoginDTO;
import com.aihealth.module.auth.dto.RegisterDTO;
import com.aihealth.module.auth.dto.ResetPasswordDTO;
import com.aihealth.module.auth.dto.SendSmsDTO;
import com.aihealth.module.auth.dto.SmsLoginDTO;
import com.aihealth.module.auth.dto.VerifyResetPasswordDTO;
import com.aihealth.module.auth.dto.WechatBindLoginDTO;
import com.aihealth.module.auth.dto.WechatLoginDTO;
import com.aihealth.module.auth.entity.SysUser;
import com.aihealth.module.auth.entity.UserAgreementLog;
import com.aihealth.module.auth.enums.SmsScene;
import com.aihealth.module.auth.mapper.SysUserMapper;
import com.aihealth.module.auth.mapper.UserAgreementLogMapper;
import com.aihealth.module.auth.service.impl.AuthServiceImpl;
import com.aihealth.module.auth.service.impl.UserServiceImpl;
import com.aihealth.module.auth.vo.LoginVO;
import com.aihealth.module.auth.vo.VerifyResetPasswordVO;
import com.aihealth.module.auth.vo.WechatLoginVO;
import com.aihealth.module.library.service.HealthLibraryService;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.TokenBlacklistStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.ObjectMapper;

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
    private PasswordEncoder passwordEncoder;
    private AppLoginGuard appLoginGuard;
    private AuthTicketStore authTicketStore;
    private WechatMiniProgramClient wechatMiniProgramClient;
    private AuthServiceImpl authService;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties();
        properties.getJwt().setSecret("ai-health-unit-test-jwt-secret-key-at-least-32-bytes");
        properties.getJwt().setExpireSeconds(3600L);
        properties.getSms().setExpireSeconds(300);
        properties.getSms().setCooldownSeconds(60);
        properties.getSms().setMaxAttempts(5);
        properties.getWechat().setMockEnabled(true);

        smsCodeStore = new SmsCodeStore(properties);
        jwtTokenProvider = new JwtTokenProvider(properties);
        tokenBlacklistStore = new TokenBlacklistStore();
        passwordEncoder = new BCryptPasswordEncoder();
        appLoginGuard = new AppLoginGuard();
        authTicketStore = new AuthTicketStore();
        wechatMiniProgramClient = new WechatMiniProgramClient(properties, new ObjectMapper());
        UserService userService = new UserServiceImpl(
                sysUserMapper,
                aliyunOssService,
                healthLibraryService,
                passwordEncoder,
                smsCodeStore,
                appLoginGuard,
                tokenBlacklistStore,
                jwtTokenProvider,
                wechatMiniProgramClient,
                properties
        );

        authService = new AuthServiceImpl(
                smsCodeStore,
                sysUserMapper,
                userAgreementLogMapper,
                userService,
                jwtTokenProvider,
                tokenBlacklistStore,
                properties,
                passwordEncoder,
                appLoginGuard,
                authTicketStore,
                wechatMiniProgramClient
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

    @Test
    @DisplayName("短信验证码按场景隔离：REGISTER 验证码不能用于 LOGIN 登录")
    void shouldIsolateSmsCodeByScene() {
        when(sysUserMapper.selectOne(any())).thenReturn(null);
        String registerCode = authService.sendSmsCode(new SendSmsDTO("13800138099", "REGISTER"), "127.0.0.1").mockCode();

        assertThatThrownBy(() -> authService.loginBySms(
                new SmsLoginDTO("13800138099", registerCode, true, "v1.0"), "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不存在或已过期");
    }

    @Test
    @DisplayName("手机号注册成功应加密保存密码且返回新用户态，已注册手机号拦截注册")
    void shouldRegisterWithPasswordAndRejectDuplicatePhone() {
        when(sysUserMapper.selectOne(any())).thenReturn(null);
        String code = authService.sendSmsCode(new SendSmsDTO("13800138011", "REGISTER"), "127.0.0.1").mockCode();
        doAnswer(invocation -> {
            SysUser u = invocation.getArgument(0);
            u.setId(3001L);
            return 1;
        }).when(sysUserMapper).insert(any(SysUser.class));

        LoginVO registered = authService.registerByPhone(
                new RegisterDTO("13800138011", code, "Health2026", true, "v1.0"),
                "127.0.0.1"
        );
        assertThat(registered.isNewUser()).isTrue();
        assertThat(registered.user().hasPassword()).isTrue();

        SysUser existing = new SysUser();
        existing.setId(3001L);
        existing.setPhone("13800138011");
        when(sysUserMapper.selectOne(any())).thenReturn(existing);
        assertThatThrownBy(() -> authService.sendSmsCode(new SendSmsDTO("13800138011", "REGISTER"), "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已注册");
    }

    @Test
    @DisplayName("无密码账号密码登录应返回明确引导提示，连续输错 5 次触发 15 分钟锁定并在重置密码后解除")
    void shouldGuideUnsetPasswordAndLockAfterFiveFailuresThenUnlockOnReset() {
        SysUser noPwdUser = new SysUser();
        noPwdUser.setId(4001L);
        noPwdUser.setPhone("13800138022");
        noPwdUser.setStatus("ACTIVE");
        noPwdUser.setPasswordHash(null);
        when(sysUserMapper.selectOne(any())).thenReturn(noPwdUser);

        assertThatThrownBy(() -> authService.loginByPassword(
                new PasswordLoginDTO("13800138022", "Health2026", true, "v1.0"), "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("尚未设置密码");

        SysUser pwdUser = new SysUser();
        pwdUser.setId(4002L);
        pwdUser.setPhone("13800138033");
        pwdUser.setStatus("ACTIVE");
        pwdUser.setPasswordHash(passwordEncoder.encode("Correct123"));
        when(sysUserMapper.selectOne(any())).thenReturn(pwdUser);

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> authService.loginByPassword(
                    new PasswordLoginDTO("13800138033", "WrongPass1", true, "v1.0"), "127.0.0.1"))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("不正确");
        }
        assertThatThrownBy(() -> authService.loginByPassword(
                new PasswordLoginDTO("13800138033", "WrongPass1", true, "v1.0"), "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已临时锁定");

        // 即使第 6 次输入正确密码也处于锁定拦截期
        assertThatThrownBy(() -> authService.loginByPassword(
                new PasswordLoginDTO("13800138033", "Correct123", true, "v1.0"), "127.0.0.1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("临时锁定");

        // 走找回密码流程重置后解除锁定并可用新密码登录
        String resetCode = smsCodeStore.generateAndSave(SmsScene.RESET_PASSWORD, "13800138033", "127.0.0.1");
        VerifyResetPasswordVO verifyVO = authService.verifyResetPasswordCode(
                new VerifyResetPasswordDTO("13800138033", resetCode));
        authService.resetPassword(new ResetPasswordDTO("13800138033", verifyVO.resetTicket(), "NewPass456"));

        LoginVO loginVO = authService.loginByPassword(
                new PasswordLoginDTO("13800138033", "NewPass456", true, "v1.0"), "127.0.0.1");
        assertThat(loginVO.token()).isNotBlank();
    }

    @Test
    @DisplayName("微信快捷登录首次需绑定手机号（支持新建/合并，拒绝覆盖已绑他号）且二次登录直通")
    void shouldHandleWechatLoginAndBindPhoneRules() {
        when(sysUserMapper.selectOne(any())).thenReturn(null);
        WechatLoginVO first = authService.loginByWechat(new WechatLoginDTO("wx_mock_code_1", true, "v1.0"), "127.0.0.1");
        assertThat(first.needBindPhone()).isTrue();
        assertThat(first.bindTicket()).isNotBlank();

        // 已绑其他微信账号的手机号拒绝覆盖
        String bindCode = smsCodeStore.generateAndSave(SmsScene.WECHAT_BIND, "13800138044", "127.0.0.1");
        SysUser otherWxUser = new SysUser();
        otherWxUser.setId(5001L);
        otherWxUser.setPhone("13800138044");
        otherWxUser.setStatus("ACTIVE");
        otherWxUser.setWxOpenid("mock_openid_other_account");
        when(sysUserMapper.selectOne(any())).thenReturn(null, otherWxUser);

        assertThatThrownBy(() -> authService.bindPhoneAndLoginByWechat(
                new WechatBindLoginDTO(first.bindTicket(), "13800138044", bindCode, true, "v1.0"),
                "127.0.0.1"
        ))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已绑定其他微信账号");

        // 重新发 bindTicket 绑定未注册手机号应自动建号成功
        when(sysUserMapper.selectOne(any())).thenReturn(null);
        WechatLoginVO second = authService.loginByWechat(new WechatLoginDTO("wx_mock_code_2", true, "v1.0"), "127.0.0.1");
        assertThat(second.needBindPhone()).isTrue();
        String bindCode2 = smsCodeStore.generateAndSave(SmsScene.WECHAT_BIND, "13800138055", "127.0.0.1");
        doAnswer(invocation -> {
            SysUser u = invocation.getArgument(0);
            u.setId(5002L);
            return 1;
        }).when(sysUserMapper).insert(any(SysUser.class));

        LoginVO boundLogin = authService.bindPhoneAndLoginByWechat(
                new WechatBindLoginDTO(second.bindTicket(), "13800138055", bindCode2, true, "v1.0"),
                "127.0.0.1"
        );
        assertThat(boundLogin.isNewUser()).isTrue();
        assertThat(boundLogin.user().wxBound()).isTrue();
    }
}
