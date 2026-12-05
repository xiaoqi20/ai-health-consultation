package com.aihealth.module.feedback.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aihealth.common.exception.GlobalExceptionHandler;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.feedback.service.FeedbackService;
import com.aihealth.module.feedback.vo.FeedbackFileVO;
import com.aihealth.module.feedback.vo.UserFeedbackVO;
import com.aihealth.security.JwtAuthenticationFilter;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.SecurityConfig;
import com.aihealth.security.TokenBlacklistStore;
import java.time.LocalDateTime;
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
 * 患者端意见反馈控制器切片测试（验证角色鉴权、文件上传、表单校验与查询返回）
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@WebMvcTest(controllers = AppFeedbackController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AppFeedbackControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private FeedbackService feedbackService;

    @Test
    @DisplayName("未登录或管理端角色访问患者端反馈接口应被拒绝")
    void shouldRejectUnauthorizedAndAdminRole() throws Exception {
        mockMvc.perform(get("/api/app/feedback"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String adminToken = jwtTokenProvider.generateToken(1L, "admin", "ROLE_ADMIN");
        mockMvc.perform(get("/api/app/feedback")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("反馈图片上传、提交、参数校验与我的反馈列表应正常响应")
    void shouldHandleFeedbackEndpointsAndValidation() throws Exception {
        String userToken = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");

        MockMultipartFile image = new MockMultipartFile("file", "issue.png", "image/png", new byte[]{1, 2, 3});
        when(feedbackService.uploadFeedbackImage(eq(101L), any(), eq("issue.png")))
                .thenReturn(new FeedbackFileVO(
                        901L,
                        "issue.png",
                        "png",
                        "image/png",
                        2048L,
                        LocalDateTime.of(2026, 12, 5, 22, 30)
                ));

        mockMvc.perform(multipart("/api/app/feedback/files/upload")
                        .file(image)
                        .param("originalName", "issue.png")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.fileId").value(901));

        when(feedbackService.createFeedback(eq(101L), any()))
                .thenReturn(new UserFeedbackVO(
                        77L,
                        "页面很流畅",
                        "",
                        "PENDING",
                        "待处理",
                        null,
                        List.of(901L),
                        null,
                        LocalDateTime.of(2026, 12, 5, 22, 31)
                ));

        mockMvc.perform(post("/api/app/feedback")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "content": "页面很流畅",
                                  "imageFileIds": [901]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(77))
                .andExpect(jsonPath("$.data.imageFileIds[0]").value(901));

        // 空白正文应触发参数校验拦截（项目约定返回 HTTP 200 + code 40000）
        mockMvc.perform(post("/api/app/feedback")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "content": "   "
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));

        when(feedbackService.listMyFeedbacks(101L, 1, 10))
                .thenReturn(new PageVO<>(
                        List.of(new UserFeedbackVO(
                                77L,
                                "页面很流畅",
                                "",
                                "PENDING",
                                "待处理",
                                null,
                                List.of(901L),
                                null,
                                LocalDateTime.of(2026, 12, 5, 22, 31)
                        )),
                        1L,
                        1L,
                        10L
                ));

        mockMvc.perform(get("/api/app/feedback")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].statusLabel").value("待处理"));
    }
}
