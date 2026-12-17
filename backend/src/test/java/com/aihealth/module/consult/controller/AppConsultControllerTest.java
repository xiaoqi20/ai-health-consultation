package com.aihealth.module.consult.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aihealth.common.exception.GlobalExceptionHandler;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.consult.service.ConsultService;
import com.aihealth.module.consult.service.ConsultStreamService;
import com.aihealth.module.consult.vo.ConsultCancelVO;
import com.aihealth.module.consult.vo.ConsultHomeVO;
import com.aihealth.module.consult.vo.ConsultMessageVO;
import com.aihealth.module.consult.vo.ConsultReferenceVO;
import com.aihealth.module.consult.vo.ConsultReplyVO;
import com.aihealth.module.consult.vo.ConsultSessionVO;
import com.aihealth.module.consult.vo.ConsultSummaryCardVO;
import com.aihealth.module.consult.vo.DailyTipVO;
import com.aihealth.module.consult.vo.VoiceTranscribeVO;
import com.aihealth.module.library.vo.HealthFileVO;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 患者端 AI 健康问一问控制层切片测试（验证双端鉴权、参数校验与完整契约返回）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@WebMvcTest(controllers = AppConsultController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AppConsultControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private ConsultService consultService;

    @MockitoBean
    private ConsultStreamService consultStreamService;

    @Test
    @DisplayName("未登录或管理端角色访问问一问接口应被拒绝")
    void shouldRejectUnauthorizedAndAdminRole() throws Exception {
        mockMvc.perform(get("/api/app/consult/home"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String adminToken = jwtTokenProvider.generateToken(1L, "admin", "ROLE_ADMIN");
        mockMvc.perform(get("/api/app/consult/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("首页信息、临时附件上传删除、提问 DTO 校验与会话查询应正常响应")
    void shouldHandleConsultEndpointsAndValidation() throws Exception {
        String userToken = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");

        when(consultService.getHome(101L)).thenReturn(new ConsultHomeVO(
                "",
                new DailyTipVO(1L, "合理用药小贴士", "避免叠加退热药", "科普资料库"),
                List.of("嗓子疼需要注意什么？"),
                true
        ));
        mockMvc.perform(get("/api/app/consult/home")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.aiReadAuthorized").value(true))
                .andExpect(jsonPath("$.data.warningText").value(""));

        HealthFileVO tempFile = new HealthFileVO(
                55L, "report.png", "png", "image/png", 120L, "/api/app/library/files/55/download"
        );
        when(consultService.uploadTempFile(eq(101L), any(), any())).thenReturn(tempFile);
        MockMultipartFile multipartFile = new MockMultipartFile(
                "file", "report.png", "image/png", new byte[] {1, 2, 3}
        );
        mockMvc.perform(multipart("/api/app/consult/files/upload")
                        .file(multipartFile)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fileId").value(55));

        mockMvc.perform(delete("/api/app/consult/files/55")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        verify(consultService).deleteTempFile(101L, 55L);

        // 空问题被 @NotBlank 拦截（项目约定返回 HTTP 200 + code 40000）
        mockMvc.perform(post("/api/app/consult/ask")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"   \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));

        // 正常提问返回结构化卡片与免责声明
        ConsultSummaryCardVO card = new ConsultSummaryCardVO(
                "健康参考分析",
                List.of("注意观察体温变化"),
                List.of(new ConsultReferenceVO("PROFILE", null, "本人健康档案（已授权参考）")),
                List.of("NEARBY_HOSPITAL", "EXP_CONSULT"),
                "若症状持续超过 3 天未缓解建议预约门诊面诊。",
                ""
        );
        when(consultService.ask(eq(101L), any())).thenReturn(new ConsultReplyVO(
                1001L, 2001L, 2002L, "嗓子干痛", "SYMPTOM_ANALYSIS", "ANALYSIS",
                "建议多喝温水并注意休息。", card, "",
                "以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。",
                false, "2026-12-01 22:00:00", null
        ));
        mockMvc.perform(post("/api/app/consult/ask")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"嗓子干痛怎么办\",\"sessionType\":\"SYMPTOM_ANALYSIS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.sessionId").value(1001))
                .andExpect(jsonPath("$.data.replyType").value("ANALYSIS"))
                .andExpect(jsonPath("$.data.summaryCard.title").value("健康参考分析"))
                .andExpect(jsonPath("$.data.disclaimer").exists());

        when(consultService.listSessions(101L, 1, 20)).thenReturn(new PageVO<>(
                List.of(new ConsultSessionVO(1001L, "嗓子干痛", "SYMPTOM_ANALYSIS", "建议多喝温水", 2,
                        "2026-12-01 22:00:00", "2026-12-01 22:00:00")),
                1L, 1, 20
        ));
        mockMvc.perform(get("/api/app/consult/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        when(consultService.listSessionMessages(101L, 1001L)).thenReturn(List.of(
                new ConsultMessageVO(2001L, 1001L, "USER", "嗓子干痛怎么办", null,
                        List.of(), null, "", "", "SUCCESS", "2026-12-01 22:00:00")
        ));
        mockMvc.perform(get("/api/app/consult/sessions/1001/messages")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].role").value("USER"));

        mockMvc.perform(delete("/api/app/consult/sessions/1001")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        verify(consultService).deleteSession(101L, 1001L);

        when(consultService.transcribeVoice(eq(101L), any(), eq(3)))
                .thenReturn(new VoiceTranscribeVO("空腹血糖偏高怎么办", 3, "mock", true));
        MockMultipartFile wavFile = new MockMultipartFile(
                "file", "voice.wav", "audio/wav", new byte[] {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'A', 'V', 'E'}
        );
        mockMvc.perform(multipart("/api/app/consult/voice/transcribe")
                        .file(wavFile)
                        .param("durationSec", "3")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.text").value("空腹血糖偏高怎么办"))
                .andExpect(jsonPath("$.data.degraded").value(true));
    }

    @Test
    @DisplayName("停止生成接口应校验请求标识并返回请求终态")
    void shouldCancelStreamRequest() throws Exception {
        String userToken = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");
        when(consultStreamService.cancel(eq(101L), any()))
                .thenReturn(new ConsultCancelVO("req_1734400000000_abcd1234", "CANCELLED"));

        mockMvc.perform(post("/api/app/consult/ask/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientRequestId\":\"req_1734400000000_abcd1234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));

        mockMvc.perform(post("/api/app/consult/ask/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientRequestId\":\"bad\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));
    }
}
