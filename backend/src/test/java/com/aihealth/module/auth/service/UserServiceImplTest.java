package com.aihealth.module.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.oss.AliyunOssService;
import com.aihealth.config.AppProperties;
import com.aihealth.module.auth.dto.UpdatePasswordDTO;
import com.aihealth.module.auth.dto.UpdateUserProfileDTO;
import com.aihealth.module.auth.dto.WechatBindDTO;
import com.aihealth.module.auth.entity.SysUser;
import com.aihealth.module.auth.enums.SmsScene;
import com.aihealth.module.auth.mapper.SysUserMapper;
import com.aihealth.module.auth.service.impl.UserServiceImpl;
import com.aihealth.module.auth.vo.LibraryTagSummaryVO;
import com.aihealth.module.auth.vo.UserProfileVO;
import com.aihealth.module.library.service.HealthLibraryService;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.TokenBlacklistStore;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.ObjectMapper;

/**
 * 用户个人信息服务单元测试
 */
@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private AliyunOssService aliyunOssService;
    @Mock
    private HealthLibraryService healthLibraryService;

    private PasswordEncoder passwordEncoder;
    private SmsCodeStore smsCodeStore;
    private AppLoginGuard appLoginGuard;
    private TokenBlacklistStore tokenBlacklistStore;
    private JwtTokenProvider jwtTokenProvider;
    private WechatMiniProgramClient wechatMiniProgramClient;
    private UserServiceImpl userService;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties();
        properties.getJwt().setSecret("ai-health-unit-test-jwt-secret-key-at-least-32-bytes");
        properties.getJwt().setExpireSeconds(3600L);
        properties.getWechat().setMockEnabled(true);

        passwordEncoder = new BCryptPasswordEncoder();
        smsCodeStore = new SmsCodeStore(properties);
        appLoginGuard = new AppLoginGuard();
        tokenBlacklistStore = new TokenBlacklistStore();
        jwtTokenProvider = new JwtTokenProvider(properties);
        wechatMiniProgramClient = new WechatMiniProgramClient(properties, new ObjectMapper());
        userService = new UserServiceImpl(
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
    }

    @Test
    @DisplayName("获取当前用户资料应返回脱敏手机号与资料库统计标签")
    void shouldReturnMaskedUserProfile() {
        SysUser user = new SysUser();
        user.setId(10L);
        user.setPhone("13912345678");
        user.setNickname("健康测试用户");
        user.setAvatarUrl("");
        user.setMemberStatus("FREE");
        user.setPointsBalance(0);
        user.setStatus("ACTIVE");
        when(sysUserMapper.selectById(10L)).thenReturn(user);
        when(healthLibraryService.getUserLibraryTagSummary(10L)).thenReturn(List.of(
                new LibraryTagSummaryVO("OUTPATIENT", "门诊病历", 2L),
                new LibraryTagSummaryVO("INPATIENT", "住院病历", 0L),
                new LibraryTagSummaryVO("EXAM_REPORT", "检查报告", 1L),
                new LibraryTagSummaryVO("LAB_REPORT", "检验报告", 0L)
        ));

        UserProfileVO vo = userService.getCurrentUserProfile(10L);

        assertThat(vo.userId()).isEqualTo(10L);
        assertThat(vo.phoneMasked()).isEqualTo("139****5678");
        assertThat(vo.nickname()).isEqualTo("健康测试用户");
        assertThat(vo.libraryTags()).hasSize(4);
        assertThat(vo.libraryTags().get(0).count()).isEqualTo(2L);
    }

    @Test
    @DisplayName("更新本人昵称与头像应落库并返回最新视图")
    void shouldUpdateProfileFields() {
        SysUser user = new SysUser();
        user.setId(10L);
        user.setPhone("13912345678");
        user.setNickname("旧昵称");
        user.setAvatarUrl("");
        user.setMemberStatus("FREE");
        user.setPointsBalance(0);
        user.setStatus("ACTIVE");
        when(sysUserMapper.selectById(10L)).thenReturn(user);

        UserProfileVO updated = userService.updateCurrentUserProfile(
                10L, new UpdateUserProfileDTO("  新昵称  ", "https://example.com/a.png"));

        assertThat(updated.nickname()).isEqualTo("新昵称");
        assertThat(updated.avatarUrl()).isEqualTo("https://example.com/a.png");
        verify(sysUserMapper).updateById(user);
    }

    @Test
    @DisplayName("未传任何更新字段时应拒绝提交")
    void shouldRejectEmptyUpdatePayload() {
        SysUser user = new SysUser();
        user.setId(10L);
        user.setStatus("ACTIVE");
        when(sysUserMapper.selectById(10L)).thenReturn(user);

        assertThatThrownBy(() -> userService.updateCurrentUserProfile(10L, new UpdateUserProfileDTO(null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("至少提供");
    }

    @Test
    @DisplayName("上传头像到 OSS 成功后应更新用户头像字段并落库")
    void shouldUploadAvatarToOssAndUpdateUser() {
        SysUser user = new SysUser();
        user.setId(10L);
        user.setPhone("13912345678");
        user.setNickname("健康测试用户");
        user.setAvatarUrl("");
        user.setMemberStatus("FREE");
        user.setPointsBalance(0);
        user.setStatus("ACTIVE");
        when(sysUserMapper.selectById(10L)).thenReturn(user);

        MockMultipartFile file = new MockMultipartFile(
                "file", "avatar.png", "image/png", new byte[] {1, 2, 3, 4});
        String expectedUrl = "https://cdn.example.com/avatars/10/20261201/demo.png";
        when(aliyunOssService.uploadAvatar(10L, file)).thenReturn(expectedUrl);

        UserProfileVO updated = userService.uploadCurrentUserAvatar(10L, file);

        assertThat(updated.avatarUrl()).isEqualTo(expectedUrl);
        verify(sysUserMapper).updateById(user);
    }

    @Test
    @DisplayName("首次通过短信设密及原密码改密后应更新密码并立即吊销当前会话 Token")
    void shouldSetAndChangePasswordAndRevokeCurrentToken() {
        SysUser user = new SysUser();
        user.setId(10L);
        user.setPhone("13912345678");
        user.setStatus("ACTIVE");
        when(sysUserMapper.selectById(10L)).thenReturn(user);

        String smsCode = smsCodeStore.generateAndSave(SmsScene.CHANGE_PASSWORD, "13912345678", "127.0.0.1");
        String token1 = jwtTokenProvider.generateToken(10L, "139****5678", "ROLE_USER");
        userService.updateCurrentUserPassword(
                10L,
                new UpdatePasswordDTO("SET_BY_SMS", null, smsCode, "InitPass123"),
                "Bearer " + token1
        );
        assertThat(passwordEncoder.matches("InitPass123", user.getPasswordHash())).isTrue();
        assertThat(tokenBlacklistStore.isRevoked(token1)).isTrue();

        String token2 = jwtTokenProvider.generateToken(10L, "139****5678", "ROLE_USER");
        userService.updateCurrentUserPassword(
                10L,
                new UpdatePasswordDTO("CHANGE_BY_OLD", "InitPass123", null, "NextPass456"),
                "Bearer " + token2
        );
        assertThat(passwordEncoder.matches("NextPass456", user.getPasswordHash())).isTrue();
        assertThat(tokenBlacklistStore.isRevoked(token2)).isTrue();
    }

    @Test
    @DisplayName("已登录绑定微信与解绑微信应正确更新绑定状态且解绑走显式置空更新")
    void shouldBindAndUnbindWechatSafely() {
        SysUser user = new SysUser();
        user.setId(10L);
        user.setPhone("13912345678");
        user.setStatus("ACTIVE");
        when(sysUserMapper.selectById(10L)).thenReturn(user);
        when(sysUserMapper.selectOne(any())).thenReturn(null);

        UserProfileVO bound = userService.bindCurrentUserWechat(10L, new WechatBindDTO("wx_bind_code"));
        assertThat(bound.wxBound()).isTrue();
        assertThat(user.getWxOpenid()).startsWith("mock_openid_");

        UserProfileVO unbound = userService.unbindCurrentUserWechat(10L);
        assertThat(unbound.wxBound()).isFalse();
        verify(sysUserMapper).clearWxOpenidByUserId(10L);
    }

    @Test
    @DisplayName("已登录用户发送设置/修改密码短信验证码应自动读取本人手机号并生成 CHANGE_PASSWORD 场景码")
    void shouldSendChangePasswordSmsForCurrentUser() {
        SysUser user = new SysUser();
        user.setId(10L);
        user.setPhone("13912345678");
        user.setStatus("ACTIVE");
        when(sysUserMapper.selectById(10L)).thenReturn(user);

        var vo = userService.sendChangePasswordSmsCode(10L, "127.0.0.1");
        assertThat(vo.mockCode()).matches("^\\d{6}$");
        smsCodeStore.verifyAndConsume(SmsScene.CHANGE_PASSWORD, "13912345678", vo.mockCode());
    }
}
