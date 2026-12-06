package com.aihealth.module.consult.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aihealth.common.exception.GlobalExceptionHandler;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.consult.service.AdminDailyTipService;
import com.aihealth.module.consult.vo.AdminDailyTipVO;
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
 * 管理端每日小常识与推荐提问控制器切片测试（验证角色隔离、@Valid 校验与 CRUD 接口响应）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@WebMvcTest(controllers = AdminDailyTipController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AdminDailyTipControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private AdminDailyTipService adminDailyTipService;

    @Test
    @DisplayName("未登录访问返回 401/40100；患者端 ROLE_USER 访问返回 403/40300")
    void shouldEnforceAdminAuthenticationAndRoleIsolation() throws Exception {
        mockMvc.perform(get("/api/admin/daily-tips"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String patientToken = jwtTokenProvider.generateToken(1001L, "138****0000", "ROLE_USER");
        mockMvc.perform(get("/api/admin/daily-tips")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("管理员应能正常分页查询、新增、编辑、切换状态与删除运营内容")
    void shouldManageDailyTipsWithAdminToken() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "SUPER_ADMIN");
        AdminDailyTipVO sample = sampleTipVo(1L, "ENABLED");
        when(adminDailyTipService.pageTips("退热", "DAILY_TIP", "ENABLED", 1, 10))
                .thenReturn(new PageVO<>(List.of(sample), 1L, 1L, 10L));
        when(adminDailyTipService.createTip(eq(1L), any())).thenReturn(sample);
        when(adminDailyTipService.updateTip(eq(1L), eq(1L), any())).thenReturn(sample);
        when(adminDailyTipService.updateStatus(1L, "DISABLED")).thenReturn(sampleTipVo(1L, "DISABLED"));
        doNothing().when(adminDailyTipService).deleteTip(1L);

        mockMvc.perform(get("/api/admin/daily-tips")
                        .param("keyword", "退热")
                        .param("tipType", "DAILY_TIP")
                        .param("status", "ENABLED")
                        .param("pageNum", "1")
                        .param("pageSize", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].title").value("合理用药小贴士"));

        String saveBody = """
                {
                  "tipType": "DAILY_TIP",
                  "title": "合理用药小贴士",
                  "content": "服用复方感冒药前请仔细核对成分表，避免叠加用药。",
                  "source": "科普资料库（健康参考）",
                  "publishDate": "2026-12-06",
                  "sortOrder": 1,
                  "status": "ENABLED"
                }
                """;
        mockMvc.perform(post("/api/admin/daily-tips")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(saveBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(1));

        mockMvc.perform(put("/api/admin/daily-tips/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(saveBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.publishDate").value("2026-12-06"));

        mockMvc.perform(put("/api/admin/daily-tips/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("DISABLED"));

        mockMvc.perform(delete("/api/admin/daily-tips/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    @DisplayName("新增或编辑内容标题为空或排序越界时应由 @Valid 拦截并返回 code=40000")
    void shouldRejectInvalidDailyTipPayload() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(2L, "content_admin", "CONTENT_ADMIN");
        String invalidBody = """
                {
                  "tipType": "DAILY_TIP",
                  "title": "",
                  "content": "正文内容",
                  "sortOrder": -1
                }
                """;
        mockMvc.perform(post("/api/admin/daily-tips")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));
    }

    private AdminDailyTipVO sampleTipVo(Long id, String status) {
        return new AdminDailyTipVO(
                id,
                "DAILY_TIP",
                "合理用药小贴士",
                "服用复方感冒药前请仔细核对成分表，避免叠加用药。",
                "科普资料库（健康参考）",
                "2026-12-06",
                1,
                status,
                1L,
                "2026-12-06 08:30:00",
                "2026-12-06 08:30:00"
        );
    }
}
