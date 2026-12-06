package com.aihealth.module.expert.controller;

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
import com.aihealth.module.expert.service.AdminExpertService;
import com.aihealth.module.expert.vo.AdminExpertVO;
import com.aihealth.security.JwtAuthenticationFilter;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.SecurityConfig;
import com.aihealth.security.TokenBlacklistStore;
import java.math.BigDecimal;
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
 * 管理端在线专家控制器切片测试
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@WebMvcTest(controllers = AdminExpertController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AdminExpertControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private AdminExpertService adminExpertService;

    @Test
    @DisplayName("未登录访问返回 401/40100；患者端 ROLE_USER 访问返回 403/40300")
    void shouldEnforceRoleIsolation() throws Exception {
        mockMvc.perform(get("/api/admin/experts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String patientToken = jwtTokenProvider.generateToken(1001L, "138****0000", "ROLE_USER");
        mockMvc.perform(get("/api/admin/experts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("管理员应能正常完成在线专家分页、详情、新增、编辑、切状态与删除")
    void shouldManageExpertsWithAdminToken() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "CONTENT_ADMIN");
        AdminExpertVO sample = sampleExpertVo(1L, "ONLINE");
        when(adminExpertService.pageExperts("张", "心内科", "北京市", "ONLINE", 1, 10))
                .thenReturn(new PageVO<>(List.of(sample), 1L, 1L, 10L));
        when(adminExpertService.getExpertDetail(1L)).thenReturn(sample);
        when(adminExpertService.createExpert(any())).thenReturn(sample);
        when(adminExpertService.updateExpert(eq(1L), any())).thenReturn(sample);
        when(adminExpertService.updateExpertStatus(1L, "OFFLINE")).thenReturn(sampleExpertVo(1L, "OFFLINE"));
        doNothing().when(adminExpertService).deleteExpert(1L);

        mockMvc.perform(get("/api/admin/experts")
                        .param("keyword", "张")
                        .param("department", "心内科")
                        .param("city", "北京市")
                        .param("status", "ONLINE")
                        .param("pageNum", "1")
                        .param("pageSize", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].name").value("张明远"));

        mockMvc.perform(get("/api/admin/experts/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(1));

        String saveBody = """
                {
                  "name": "张明远",
                  "avatarUrl": "",
                  "title": "主任医师",
                  "department": "心内科",
                  "hospitalName": "北京协和医院",
                  "province": "北京",
                  "city": "北京市",
                  "specialtyTags": ["高血压管理"],
                  "bio": "心血管慢病健康管理专家",
                  "textConsultPoints": 10,
                  "voiceEnabled": true,
                  "videoEnabled": false,
                  "status": "ONLINE"
                }
                """;
        mockMvc.perform(post("/api/admin/experts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(saveBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(put("/api/admin/experts/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(saveBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(put("/api/admin/experts/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"OFFLINE\"}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("OFFLINE"));

        mockMvc.perform(delete("/api/admin/experts/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    @DisplayName("请求参数缺少必填项时应返回 40000 校验错误")
    void shouldRejectInvalidPayload() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "SUPER_ADMIN");
        mockMvc.perform(post("/api/admin/experts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"specialtyTags\":[],\"textConsultPoints\":-1}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));
    }

    private AdminExpertVO sampleExpertVo(Long id, String status) {
        return new AdminExpertVO(
                id,
                "张明远",
                "",
                "主任医师",
                "心内科",
                "北京协和医院",
                "北京",
                "北京市",
                new BigDecimal("4.95"),
                128,
                List.of("高血压管理"),
                "心血管慢病健康管理专家",
                10,
                true,
                false,
                status,
                "2026-12-06 10:00:00",
                "2026-12-06 10:00:00"
        );
    }
}
