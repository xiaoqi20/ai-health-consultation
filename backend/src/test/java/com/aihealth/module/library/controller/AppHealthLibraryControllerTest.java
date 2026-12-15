package com.aihealth.module.library.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aihealth.common.exception.GlobalExceptionHandler;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.library.service.HealthLibraryService;
import com.aihealth.module.library.vo.FileDownloadPayload;
import com.aihealth.module.library.vo.HealthDocDetailVO;
import com.aihealth.module.library.vo.HealthDocVO;
import com.aihealth.module.library.vo.HealthFileVO;
import com.aihealth.security.JwtAuthenticationFilter;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.SecurityConfig;
import com.aihealth.security.TokenBlacklistStore;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 患者端健康资料库控制层切片测试（验证鉴权、上传、DTO 校验、下载响应头与删除）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@WebMvcTest(controllers = AppHealthLibraryController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AppHealthLibraryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private HealthLibraryService healthLibraryService;

    @Test
    @DisplayName("未登录或管理端角色访问健康资料库接口应被拒绝")
    void shouldRejectUnauthorizedAndAdminRole() throws Exception {
        mockMvc.perform(get("/api/app/library/docs"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        mockMvc.perform(get("/api/app/library/files/1/download"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String adminToken = jwtTokenProvider.generateToken(1L, "admin", "ROLE_ADMIN");
        mockMvc.perform(get("/api/app/library/docs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("上传附件与新建资料 DTO 校验应正常工作")
    void shouldUploadFileAndCreateDocWithValidation() throws Exception {
        String userToken = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");
        HealthFileVO fileVO = new HealthFileVO(
                11L, "blood.png", "png", "image/png", 128L, "/api/app/library/files/11/download");
        when(healthLibraryService.uploadFile(eq(101L), any(), any())).thenReturn(fileVO);

        MockMultipartFile file = new MockMultipartFile(
                "file", "blood.png", "image/png", new byte[] {1, 2, 3});
        mockMvc.perform(multipart("/api/app/library/files/upload")
                        .file(file)
                        .param("originalName", "blood.png")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.fileId").value(11));

        HealthDocVO docVO = new HealthDocVO(
                22L, "门诊血常规", "LAB_REPORT", "检验报告", "2026-11-30", "空腹", "NONE",
                "2026-12-01 10:00:00", List.of(fileVO));
        when(healthLibraryService.createDoc(eq(101L), any())).thenReturn(docVO);

        mockMvc.perform(post("/api/app/library/docs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"docType\":\"LAB_REPORT\",\"visitDate\":\"2026-11-30\",\"title\":\"门诊血常规\",\"remark\":\"空腹\",\"fileIds\":[11]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(22));

        // 缺少附件列表触发 40000 校验
        mockMvc.perform(post("/api/app/library/docs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"docType\":\"LAB_REPORT\",\"visitDate\":\"2026-11-30\",\"fileIds\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));
    }

    @Test
    @DisplayName("列表检索、详情查看、受鉴权文件流下载及删除应正常响应")
    void shouldListDetailDownloadAndDelete() throws Exception {
        String userToken = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");
        HealthFileVO fileVO = new HealthFileVO(
                11L, "report.pdf", "pdf", "application/pdf", 12L, "/api/app/library/files/11/download");
        HealthDocVO docVO = new HealthDocVO(
                22L, "体检报告", "EXAM_REPORT", "检查报告", "2026-11-28", "", "NONE",
                "2026-12-01 10:00:00", List.of(fileVO));

        when(healthLibraryService.listDocs(101L, "体检", "EXAM_REPORT", 6, 1, 10))
                .thenReturn(new PageVO<>(List.of(docVO), 1L, 1L, 10L));
        when(healthLibraryService.getDocDetail(101L, 22L))
                .thenReturn(new HealthDocDetailVO(
                        22L, "体检报告", "EXAM_REPORT", "检查报告", "2026-11-28", "", "NONE",
                        "2026-12-01 10:00:00", List.of(fileVO), "", "仅供辅助参考"));

        byte[] contentBytes = "%PDF-1.4\n%ok".getBytes(StandardCharsets.UTF_8);
        when(healthLibraryService.downloadFile(101L, 11L))
                .thenReturn(new FileDownloadPayload(
                        new ByteArrayResource(contentBytes), "report.pdf", "application/pdf", contentBytes.length));

        mockMvc.perform(get("/api/app/library/docs")
                        .param("keyword", "体检")
                        .param("docType", "EXAM_REPORT")
                        .param("recentMonths", "6")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].id").value(22));

        mockMvc.perform(get("/api/app/library/docs/22")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.ocrDisclaimer").value("仅供辅助参考"));

        mockMvc.perform(get("/api/app/library/files/11/download")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, Matchers.containsString("no-store")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, Matchers.containsString("inline")))
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(content().bytes(contentBytes));

        mockMvc.perform(delete("/api/app/library/docs/22")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        verify(healthLibraryService).deleteDoc(101L, 22L);

        when(healthLibraryService.reparseDoc(101L, 22L))
                .thenReturn(new HealthDocDetailVO(
                        22L, "体检报告", "EXAM_REPORT", "检查报告", "2026-11-28", "", "PENDING",
                        "2026-12-01 10:00:00", List.of(fileVO), "", "仅供辅助参考"));

        mockMvc.perform(post("/api/app/library/docs/22/reparse")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.ocrStatus").value("PENDING"));
        verify(healthLibraryService).reparseDoc(101L, 22L);
    }
}
