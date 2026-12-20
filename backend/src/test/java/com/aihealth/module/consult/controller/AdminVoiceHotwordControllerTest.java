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
import com.aihealth.module.consult.service.AdminVoiceHotwordService;
import com.aihealth.module.consult.vo.AdminVoiceHotwordVO;
import com.aihealth.module.consult.vo.VoiceHotwordImportVO;
import com.aihealth.module.consult.vo.VoiceHotwordSyncStateVO;
import com.aihealth.module.consult.vo.VoiceHotwordSyncVO;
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
 * 管理端语音医疗热词控制器切片测试（验证角色隔离、参数校验与 CRUD 接口响应）
 *
 * @author xiaoqi
 * @date 2026-12-18
 */
@WebMvcTest(controllers = AdminVoiceHotwordController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AdminVoiceHotwordControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private AdminVoiceHotwordService adminVoiceHotwordService;

    @Test
    @DisplayName("未登录访问返回 401/40100；患者端 ROLE_USER 访问返回 403/40300")
    void shouldEnforceAdminAuthenticationAndRoleIsolation() throws Exception {
        mockMvc.perform(get("/api/admin/voice-hotwords"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String patientToken = jwtTokenProvider.generateToken(1001L, "138****0000", "ROLE_USER");
        mockMvc.perform(get("/api/admin/voice-hotwords")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("管理员应能正常分页查询、增删改、批量导入、云端同步与查询同步状态")
    void shouldManageVoiceHotwordsWithAdminToken() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "SUPER_ADMIN");
        AdminVoiceHotwordVO sample = new AdminVoiceHotwordVO(
                1L, "二甲双胍", List.of("二甲双瓜", "二甲双刮"), "DRUG", 5, "ENABLED",
                1L, "2026-12-18 10:00:00", "2026-12-18 10:00:00"
        );
        when(adminVoiceHotwordService.pageHotwords("二甲", "DRUG", "ENABLED", 1, 10))
                .thenReturn(new PageVO<>(List.of(sample), 1L, 1L, 10L));
        when(adminVoiceHotwordService.createHotword(eq(1L), any())).thenReturn(sample);
        when(adminVoiceHotwordService.updateHotword(eq(1L), eq(1L), any())).thenReturn(sample);
        when(adminVoiceHotwordService.updateStatus(1L, 1L, "DISABLED")).thenReturn(sample);
        doNothing().when(adminVoiceHotwordService).deleteHotword(1L);
        when(adminVoiceHotwordService.importHotwords(eq(1L), any()))
                .thenReturn(new VoiceHotwordImportVO(2, 1, 3));
        when(adminVoiceHotwordService.syncCloudVocabulary())
                .thenReturn(new VoiceHotwordSyncVO(true, "vocab-aihealth-001", "dashscope", "已同步", 11, false,
                        "2026-12-18 10:05:00", 11));
        when(adminVoiceHotwordService.getSyncState())
                .thenReturn(new VoiceHotwordSyncStateVO("vocab-aihealth-001", "2026-12-18 10:05:00", 11));

        mockMvc.perform(get("/api/admin/voice-hotwords")
                        .param("keyword", "二甲")
                        .param("category", "DRUG")
                        .param("status", "ENABLED")
                        .param("pageNum", "1")
                        .param("pageSize", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].term").value("二甲双胍"))
                .andExpect(jsonPath("$.data.list[0].aliases[0]").value("二甲双瓜"));

        String saveBody = """
                {
                  "term": "二甲双胍",
                  "aliases": ["二甲双瓜", "二甲双刮"],
                  "category": "DRUG",
                  "weight": 5,
                  "status": "ENABLED"
                }
                """;
        mockMvc.perform(post("/api/admin/voice-hotwords")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(saveBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.term").value("二甲双胍"));

        mockMvc.perform(put("/api/admin/voice-hotwords/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(saveBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(put("/api/admin/voice-hotwords/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(delete("/api/admin/voice-hotwords/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        String importBody = """
                {
                  "items": [
                    {"term": "阿司匹林", "aliases": ["阿斯匹林"], "category": "DRUG", "weight": 5}
                  ]
                }
                """;
        mockMvc.perform(post("/api/admin/voice-hotwords/import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(importBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.created").value(2));

        mockMvc.perform(post("/api/admin/voice-hotwords/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.synced").value(true))
                .andExpect(jsonPath("$.data.vocabularyId").value("vocab-aihealth-001"));

        mockMvc.perform(get("/api/admin/voice-hotwords/sync-state")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.enabledCount").value(11));
    }

    @Test
    @DisplayName("参数校验失败应返回 40000 且拒绝空术语与越界权重")
    void shouldRejectInvalidPayload() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "SUPER_ADMIN");
        String invalidBody = """
                {
                  "term": "",
                  "aliases": ["二甲双瓜"],
                  "category": "DRUG",
                  "weight": 9
                }
                """;
        mockMvc.perform(post("/api/admin/voice-hotwords")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));
    }
}
