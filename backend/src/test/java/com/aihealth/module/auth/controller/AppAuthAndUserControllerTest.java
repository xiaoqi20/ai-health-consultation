package com.aihealth.module.auth.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aihealth.common.exception.GlobalExceptionHandler;
import com.aihealth.module.auth.service.AuthService;
import com.aihealth.module.auth.service.UserService;
import com.aihealth.module.auth.vo.LibraryTagSummaryVO;
import com.aihealth.module.auth.vo.SendSmsVO;
import com.aihealth.module.auth.vo.UserProfileVO;
import com.aihealth.security.JwtAuthenticationFilter;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.SecurityConfig;
import com.aihealth.security.TokenBlacklistStore;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 患者端认证与个人中心控制层切片测试（验证白名单放行、JWT 鉴权、角色隔离与黑名单吊销）
 */
@WebMvcTest(controllers = {AppAuthController.class, AppUserController.class})
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AppAuthAndUserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private TokenBlacklistStore tokenBlacklistStore;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private UserService userService;

    @Test
    @DisplayName("白名单发送验证码成功，非法手机号返回 code=40000")
    void shouldAllowSmsSendWhitelistAndValidatePhone() throws Exception {
        when(authService.sendSmsCode(any(), any())).thenReturn(new SendSmsVO(300, 60, "123456"));

        mockMvc.perform(post("/api/app/auth/sms/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"13800138000\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.mockCode").value("123456"));

        mockMvc.perform(post("/api/app/auth/sms/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"12345\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));
    }

    @Test
    @DisplayName("未登录访问 /api/app/user/me 应返回 HTTP 401 与 code=40100")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/app/user/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    @DisplayName("携带 ROLE_USER JWT 访问 /api/app/user/me 应成功返回用户资料")
    void shouldReturnUserProfileWithValidUserJwt() throws Exception {
        String token = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");
        when(userService.getCurrentUserProfile(101L)).thenReturn(new UserProfileVO(
                101L,
                "138****8000",
                "健康用户8000",
                "",
                "FREE",
                0,
                List.of(new LibraryTagSummaryVO("OUTPATIENT", "门诊病历", 0L))
        ));

        mockMvc.perform(get("/api/app/user/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.userId").value(101))
                .andExpect(jsonPath("$.data.phoneMasked").value("138****8000"));
    }

    @Test
    @DisplayName("携带 ROLE_ADMIN JWT 访问患者端接口应返回 HTTP 403 与 code=40300")
    void shouldReturn403WhenAdminAccessesAppEndpoint() throws Exception {
        String adminToken = jwtTokenProvider.generateToken(1L, "admin", "ROLE_ADMIN");

        mockMvc.perform(get("/api/app/user/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("Token 退出注销被拉黑后再次访问应返回 HTTP 401 与 code=40100")
    void shouldReturn401WhenTokenRevoked() throws Exception {
        String token = jwtTokenProvider.generateToken(202L, "138****9999", "ROLE_USER");
        tokenBlacklistStore.revoke(token, Instant.now().plusSeconds(600));

        mockMvc.perform(get("/api/app/user/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    @DisplayName("未登录上传头像访问 /api/app/user/avatar 应返回 HTTP 401 与 code=40100")
    void shouldReturn401WhenUploadingAvatarUnauthenticated() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "avatar.png", "image/png", new byte[] {1, 2, 3, 4});

        mockMvc.perform(multipart("/api/app/user/avatar").file(file))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    @DisplayName("携带 ROLE_USER JWT 上传头像应返回更新后的 OSS 头像地址")
    void shouldUploadAvatarWithValidUserJwt() throws Exception {
        String token = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");
        MockMultipartFile file = new MockMultipartFile(
                "file", "avatar.png", "image/png", new byte[] {1, 2, 3, 4});
        String expectedUrl = "https://cdn.example.com/avatars/101/20261201/demo.png";

        when(userService.uploadCurrentUserAvatar(eq(101L), any())).thenReturn(new UserProfileVO(
                101L,
                "138****8000",
                "健康用户8000",
                expectedUrl,
                "FREE",
                0,
                List.of(new LibraryTagSummaryVO("OUTPATIENT", "门诊病历", 0L))
        ));

        mockMvc.perform(multipart("/api/app/user/avatar")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.avatarUrl").value(expectedUrl));
    }

    @Test
    @DisplayName("Phase 3.3 扩展白名单接口与账号安全接口应正确鉴权与路由")
    void shouldExposePhase33AuthAndSecurityEndpoints() throws Exception {
        mockMvc.perform(post("/api/app/auth/login/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"13800138000\",\"password\":\"Health2026\",\"agreedTerms\":true,\"termsVersion\":\"v1.0\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(put("/api/app/user/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mode\":\"SET_BY_SMS\",\"smsCode\":\"123456\",\"newPassword\":\"Health2026\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String token = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");
        when(userService.sendChangePasswordSmsCode(eq(101L), any())).thenReturn(new SendSmsVO(300, 60, "654321"));
        mockMvc.perform(post("/api/app/user/password/sms/send")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.mockCode").value("654321"));

        when(userService.unbindCurrentUserWechat(101L)).thenReturn(new UserProfileVO(
                101L, "138****8000", "健康用户8000", "", "FREE", 0, List.of(), true, false
        ));
        mockMvc.perform(delete("/api/app/user/wechat/bind")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.wxBound").value(false));
    }
}
