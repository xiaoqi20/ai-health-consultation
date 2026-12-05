package com.aihealth.module.knowledge.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aihealth.common.exception.GlobalExceptionHandler;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.knowledge.dto.CreateKnowledgeDocDTO;
import com.aihealth.module.knowledge.service.KnowledgeDocService;
import com.aihealth.module.knowledge.vo.RagKnowledgeDocVO;
import com.aihealth.security.JwtAuthenticationFilter;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.SecurityConfig;
import com.aihealth.security.TokenBlacklistStore;
import java.nio.charset.StandardCharsets;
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
 * 管理端 RAG 知识库控制器切片测试（校验双端角色隔离、Multipart 上传与 @Valid 表单校验、编辑校验与索引操作响应）
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@WebMvcTest(controllers = AdminKnowledgeDocController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AdminKnowledgeDocControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private KnowledgeDocService knowledgeDocService;

    @Test
    @DisplayName("未登录访问返回 401/40100；患者端 ROLE_USER 访问返回 403/40300")
    void shouldEnforceAdminAuthenticationAndRoleIsolation() throws Exception {
        mockMvc.perform(get("/api/admin/knowledge-docs"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String patientToken = jwtTokenProvider.generateToken(1001L, "138****0000", "ROLE_USER");
        mockMvc.perform(get("/api/admin/knowledge-docs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("管理员应能正常分页检索与查看知识库文档详情")
    void shouldPageAndGetDetailWithAdminToken() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "SUPER_ADMIN");
        RagKnowledgeDocVO sample = sampleVo(101L, "INDEXED", 14);
        when(knowledgeDocService.pageDocs("高血压", "慢病", "INDEXED", "APPROVED", 1, 10))
                .thenReturn(new PageVO<>(List.of(sample), 1L, 1L, 10L));
        when(knowledgeDocService.getDocDetail(101L)).thenReturn(sample);

        mockMvc.perform(get("/api/admin/knowledge-docs")
                        .param("keyword", "高血压")
                        .param("category", "慢病")
                        .param("indexStatus", "INDEXED")
                        .param("reviewStatus", "APPROVED")
                        .param("pageNum", "1")
                        .param("pageSize", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].title").value("成人高血压居家监测指南"));

        mockMvc.perform(get("/api/admin/knowledge-docs/101")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(101))
                .andExpect(jsonPath("$.data.chunkCount").value(14));
    }

    @Test
    @DisplayName("管理员上传文档标题为空时应由 @Valid @ModelAttribute 拦截并返回 code=40000")
    void shouldRejectBlankTitleOnMultipartCreate() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "CONTENT_ADMIN");
        MockMultipartFile file = new MockMultipartFile(
                "file", "fever.md", "text/markdown", "# 退热药".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/admin/knowledge-docs")
                        .file(file)
                        .param("title", "")
                        .param("category", "用药安全")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));
    }

    @Test
    @DisplayName("管理员上传文档、编辑校验、触发重建索引与删除应返回预期结构")
    void shouldCreateUpdateReindexAndDeleteKnowledgeDoc() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "CONTENT_ADMIN");
        RagKnowledgeDocVO createdVo = sampleVo(102L, "INDEXED", 9);
        when(knowledgeDocService.createDoc(eq(1L), any(), any(CreateKnowledgeDocDTO.class)))
                .thenReturn(createdVo);
        when(knowledgeDocService.updateDoc(eq(1L), eq(102L), any())).thenReturn(createdVo);
        when(knowledgeDocService.reindexDoc(102L)).thenReturn(createdVo);
        doNothing().when(knowledgeDocService).deleteDoc(102L);

        MockMultipartFile file = new MockMultipartFile(
                "file", "fever.md", "text/markdown", "# 退热药合理使用".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/admin/knowledge-docs")
                        .file(file)
                        .param("title", "退热药合理使用")
                        .param("category", "用药安全")
                        .param("source", "药学参考手册")
                        .param("version", "v1.0")
                        .param("reviewStatus", "APPROVED")
                        .param("autoIndex", "true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(102))
                .andExpect(jsonPath("$.data.indexStatus").value("INDEXED"));

        mockMvc.perform(put("/api/admin/knowledge-docs/102")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\",\"category\":\"用药安全\",\"version\":\"v1.0\",\"reviewStatus\":\"APPROVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));

        mockMvc.perform(put("/api/admin/knowledge-docs/102")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"退热药合理使用（修订）\",\"category\":\"用药安全\",\"source\":\"药学手册\",\"version\":\"v1.1\",\"reviewStatus\":\"APPROVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(102));

        mockMvc.perform(post("/api/admin/knowledge-docs/102/reindex")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.chunkCount").value(9));

        mockMvc.perform(delete("/api/admin/knowledge-docs/102")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    private RagKnowledgeDocVO sampleVo(Long id, String indexStatus, int chunkCount) {
        return new RagKnowledgeDocVO(
                id,
                "成人高血压居家监测指南",
                "慢病",
                "国家基层高血压防治管理指南",
                "v1.0",
                "hypertension.md",
                "md",
                chunkCount,
                indexStatus,
                "",
                "APPROVED",
                1L,
                "2026-12-05 09:00:00",
                "2026-12-05 08:30:00",
                "2026-12-05 09:00:00"
        );
    }
}
