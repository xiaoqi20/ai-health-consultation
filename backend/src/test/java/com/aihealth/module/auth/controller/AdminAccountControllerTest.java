package com.aihealth.module.auth.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aihealth.common.exception.GlobalExceptionHandler;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.auth.service.AdminAccountService;
import com.aihealth.module.auth.vo.AdminAccountVO;
import com.aihealth.security.JwtAuthenticationFilter;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.SecurityConfig;
import com.aihealth.security.TokenBlacklistStore;
import java.util.List;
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
 * 管理端后台账号运营控制器切片测试（重点验证 SUPER_ADMIN 方法级权限隔离）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@WebMvcTest(controllers = AdminAccountController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AdminAccountControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private AdminAccountService adminAccountService;

    @Test
    @DisplayName("未登录 401/40100；患者 ROLE_USER 403/40300；内容管理员 CONTENT_ADMIN 访问账号接口应返回 403/40300")
    void shouldRejectUnauthenticatedPatientAndContentAdmin() throws Exception {
        mockMvc.perform(get("/api/admin/accounts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String patientToken = jwtTokenProvider.generateToken(1001L, "138****0000", "ROLE_USER");
        mockMvc.perform(get("/api/admin/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        String contentAdminToken = jwtTokenProvider.generateAdminToken(2L, "content_admin", "CONTENT_ADMIN");
        mockMvc.perform(get("/api/admin/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + contentAdminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("SUPER_ADMIN 应能正常查询、新增、修改管理员账号并重置密码")
    void shouldManageAccountsWithSuperAdminToken() throws Exception {
        String superAdminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "SUPER_ADMIN");
        AdminAccountVO sample = new AdminAccountVO(
                2L, "content_admin", "内容运营管理员", "CONTENT_ADMIN",
                "ACTIVE", null, "2026-12-06 10:00:00"
        );
        when(adminAccountService.pageAccounts(1L, null, null, null, 1, 10))
                .thenReturn(new PageVO<>(List.of(sample), 1L, 1L, 10L));
        when(adminAccountService.createAccount(eq(1L), any())).thenReturn(sample);
        when(adminAccountService.updateAccount(eq(1L), eq(2L), any())).thenReturn(sample);
        doNothing().when(adminAccountService).resetPassword(eq(1L), eq(2L), any());

        mockMvc.perform(get("/api/admin/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.list[0].username").value("content_admin"));

        String createBody = """
                {
                  "username": "ops_admin",
                  "password": "Password123",
                  "realName": "内容审核员",
                  "roleCode": "CONTENT_ADMIN",
                  "status": "ACTIVE"
                }
                """;
        mockMvc.perform(post("/api/admin/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        String updateBody = """
                {
                  "realName": "内容运营管理员",
                  "roleCode": "CONTENT_ADMIN",
                  "status": "ACTIVE"
                }
                """;
        mockMvc.perform(put("/api/admin/accounts/2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(put("/api/admin/accounts/2/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"ResetPass123\"}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }
}
