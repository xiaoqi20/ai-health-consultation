package com.aihealth.module.feedback.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aihealth.common.exception.GlobalExceptionHandler;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.feedback.service.AdminFeedbackService;
import com.aihealth.module.feedback.vo.AdminFeedbackVO;
import com.aihealth.module.library.vo.FileDownloadPayload;
import com.aihealth.security.JwtAuthenticationFilter;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.SecurityConfig;
import com.aihealth.security.TokenBlacklistStore;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 管理端用户意见反馈控制器切片测试
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@WebMvcTest(controllers = AdminFeedbackController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AdminFeedbackControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private AdminFeedbackService adminFeedbackService;

    @Test
    @DisplayName("未登录或患者令牌访问反馈接口与图片预览均应被拦截")
    void shouldEnforceRoleIsolation() throws Exception {
        mockMvc.perform(get("/api/admin/feedbacks/files/1/preview"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String patientToken = jwtTokenProvider.generateToken(1001L, "138****0000", "ROLE_USER");
        mockMvc.perform(get("/api/admin/feedbacks")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("管理员应能分页查询、查看详情、预览安全响应头图片流并回复处理反馈")
    void shouldManageFeedbacksAndPreviewImages() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(2L, "content_admin", "CONTENT_ADMIN");
        AdminFeedbackVO sample = new AdminFeedbackVO(
                10L, 101L, "138****5678", "建议优化字体大小", "wx_demo",
                List.of(501L), "PENDING", "", null, null,
                "2026-12-06 11:00:00", "2026-12-06 11:00:00"
        );
        AdminFeedbackVO resolved = new AdminFeedbackVO(
                10L, 101L, "138****5678", "建议优化字体大小", "wx_demo",
                List.of(501L), "RESOLVED", "已安排视觉优化", 2L, "2026-12-06 12:00:00",
                "2026-12-06 11:00:00", "2026-12-06 12:00:00"
        );

        when(adminFeedbackService.pageFeedbacks(null, "PENDING", 1, 10))
                .thenReturn(new PageVO<>(List.of(sample), 1L, 1L, 10L));
        when(adminFeedbackService.getFeedbackDetail(10L)).thenReturn(sample);
        when(adminFeedbackService.handleFeedback(eq(10L), any(), eq(2L))).thenReturn(resolved);
        byte[] bytes = new byte[]{10, 20, 30, 40};
        when(adminFeedbackService.previewFeedbackFile(501L))
                .thenReturn(new FileDownloadPayload(new ByteArrayResource(bytes), "shot.png", "image/png", bytes.length));

        mockMvc.perform(get("/api/admin/feedbacks")
                        .param("status", "PENDING")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.list[0].imageFileIds[0]").value(501));

        mockMvc.perform(get("/api/admin/feedbacks/10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userPhoneMasked").value("138****5678"));

        mockMvc.perform(get("/api/admin/feedbacks/files/501/preview")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, Matchers.containsString("no-store")))
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(bytes));

        mockMvc.perform(put("/api/admin/feedbacks/10/handle")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\",\"adminReply\":\"已安排视觉优化\"}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESOLVED"))
                .andExpect(jsonPath("$.data.handledBy").value(2));
    }
}
