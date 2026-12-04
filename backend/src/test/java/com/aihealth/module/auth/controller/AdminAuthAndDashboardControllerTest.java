package com.aihealth.module.auth.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aihealth.common.exception.GlobalExceptionHandler;
import com.aihealth.module.auth.service.AdminAuthService;
import com.aihealth.module.auth.vo.AdminLoginVO;
import com.aihealth.module.auth.vo.AdminProfileVO;
import com.aihealth.module.dashboard.controller.AdminDashboardController;
import com.aihealth.module.dashboard.service.DashboardService;
import com.aihealth.module.dashboard.vo.DashboardOverviewVO;
import com.aihealth.security.JwtAuthenticationFilter;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.SecurityConfig;
import com.aihealth.security.TokenBlacklistStore;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 管理端登录与工作台控制器切片测试（验证白名单、角色隔离与统一响应结构）
 *
 * @author xiaoqi
 * @date 2026-12-04
 */
@WebMvcTest(controllers = {AdminAuthController.class, AdminDashboardController.class})
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AdminAuthAndDashboardControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private AdminAuthService adminAuthService;

    @MockitoBean
    private DashboardService dashboardService;

    @Test
    @DisplayName("登录接口属于白名单，账号密码正确时返回 code=0 与管理员资料")
    void shouldLoginWithoutToken() throws Exception {
        when(adminAuthService.login(any())).thenReturn(new AdminLoginVO(
                "admin-jwt-token",
                604800L,
                new AdminProfileVO(1L, "admin", "超级管理员", "SUPER_ADMIN", "ACTIVE",
                        LocalDateTime.of(2026, 12, 4, 10, 0, 0))
        ));

        mockMvc.perform(post("/api/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"Admin@123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.token").value("admin-jwt-token"))
                .andExpect(jsonPath("$.data.expiresIn").value(604800))
                .andExpect(jsonPath("$.data.admin.roleCode").value("SUPER_ADMIN"));
    }

    @Test
    @DisplayName("登录参数为空时应返回 code=40000")
    void shouldRejectBlankLoginParams() throws Exception {
        mockMvc.perform(post("/api/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));
    }

    @Test
    @DisplayName("未登录访问 /api/admin/auth/me 应返回 HTTP 401 与 code=40100")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/admin/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    @DisplayName("携带 ROLE_USER JWT 访问管理端接口应返回 HTTP 403 与 code=40300")
    void shouldReturn403WhenPatientTokenAccessesAdminEndpoint() throws Exception {
        String userToken = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");

        mockMvc.perform(get("/api/admin/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("携带管理员 JWT 访问 /api/admin/auth/me 应成功返回当前管理员信息")
    void shouldReturnCurrentAdminWithAdminToken() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "SUPER_ADMIN");
        when(adminAuthService.getCurrentAdmin()).thenReturn(new AdminProfileVO(
                1L, "admin", "超级管理员", "SUPER_ADMIN", "ACTIVE", null));

        mockMvc.perform(get("/api/admin/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.adminId").value(1))
                .andExpect(jsonPath("$.data.username").value("admin"))
                .andExpect(jsonPath("$.data.roleCode").value("SUPER_ADMIN"));
    }

    @Test
    @DisplayName("管理员退出登录应返回 code=0")
    void shouldLogoutWithAdminToken() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "SUPER_ADMIN");

        mockMvc.perform(post("/api/admin/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    @DisplayName("工作台概览需要管理员身份，携带管理员 JWT 时返回统计结果")
    void shouldReturnDashboardOverviewForAdmin() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "SUPER_ADMIN");
        when(dashboardService.getOverview()).thenReturn(
                new DashboardOverviewVO(12L, 34L, 5L, 6L, 7L, 8L, 9L, 10L));

        mockMvc.perform(get("/api/admin/dashboard/overview")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.totalUsers").value(12))
                .andExpect(jsonPath("$.data.pendingFeedbackCount").value(5))
                .andExpect(jsonPath("$.data.enabledRuleCount").value(10));
    }

    @Test
    @DisplayName("未登录访问工作台概览应返回 HTTP 401 与 code=40100")
    void shouldRejectUnauthenticatedDashboardRequest() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard/overview"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    @DisplayName("患者端 JWT 访问工作台概览应返回 HTTP 403 与 code=40300")
    void shouldRejectPatientTokenForDashboard() throws Exception {
        String userToken = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");

        mockMvc.perform(get("/api/admin/dashboard/overview")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("管理员修改本人资料应返回 code=0 与最新姓名")
    void shouldUpdateAdminProfile() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "SUPER_ADMIN");
        when(adminAuthService.updateProfile(any())).thenReturn(new AdminProfileVO(
                1L, "admin", "运营主管", "SUPER_ADMIN", "ACTIVE", null));

        mockMvc.perform(put("/api/admin/auth/profile")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"realName\":\"运营主管\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.realName").value("运营主管"));
    }

    @Test
    @DisplayName("管理员修改本人密码应返回 code=0，患者端 Token 应被拒绝")
    void shouldChangePasswordWithAdminTokenOnly() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "SUPER_ADMIN");
        String userToken = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");

        mockMvc.perform(put("/api/admin/auth/password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"Admin@123456\",\"newPassword\":\"NewAdmin@2026\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(put("/api/admin/auth/password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"Admin@123456\",\"newPassword\":\"NewAdmin@2026\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }
}
