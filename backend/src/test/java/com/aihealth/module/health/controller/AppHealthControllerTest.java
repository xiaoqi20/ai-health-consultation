package com.aihealth.module.health.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aihealth.common.exception.GlobalExceptionHandler;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.health.service.HealthDataService;
import com.aihealth.module.health.vo.CreateHealthMetricResultVO;
import com.aihealth.module.health.vo.HealthMetricRecordVO;
import com.aihealth.module.health.vo.HealthTrendSeriesVO;
import com.aihealth.module.health.vo.HealthTrendVO;
import com.aihealth.module.health.vo.HealthWarningDetailVO;
import com.aihealth.module.health.vo.HealthWarningVO;
import com.aihealth.module.health.vo.RealtimeHealthVO;
import com.aihealth.module.health.vo.RealtimeMetricVO;
import com.aihealth.module.health.vo.WarningInsightVO;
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
 * 患者端健康数据与预警控制层切片测试
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@WebMvcTest(controllers = AppHealthController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AppHealthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private HealthDataService healthDataService;

    @Test
    @DisplayName("未登录及管理端角色访问患者健康接口应返回 401/403")
    void shouldRejectUnauthorizedAndAdminRole() throws Exception {
        mockMvc.perform(get("/api/app/health/realtime"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String adminToken = jwtTokenProvider.generateToken(1L, "admin", "ROLE_ADMIN");
        mockMvc.perform(get("/api/app/health/warnings")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("录入健康指标应校验必填参数并正确透传业务结果")
    void shouldValidateAndCreateMetricRecord() throws Exception {
        String userToken = jwtTokenProvider.generateToken(101L, "159****9998", "ROLE_USER");

        // 缺少必填数值应触发 GlobalExceptionHandler 返回 code=40000
        mockMvc.perform(post("/api/app/health/records")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"metricType\":\"HEART_RATE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));

        HealthMetricRecordVO recordVO = HealthMetricRecordVO.builder()
                .id(10L)
                .metricType("BLOOD_PRESSURE")
                .metricLabel("血压")
                .displayValue("146/94")
                .valuePrimary(new BigDecimal("146"))
                .valueSecondary(new BigDecimal("94"))
                .unit("mmHg")
                .sourceType("MANUAL")
                .sourceLabel("手动录入")
                .measuredAt("2026-12-01 23:00:00")
                .syncedAt("2026-12-01 23:00:00")
                .build();
        HealthWarningVO warningVO = HealthWarningVO.builder()
                .id(20L)
                .metricType("BLOOD_PRESSURE")
                .metricLabel("血压")
                .riskLevel("MEDIUM")
                .riskLevelLabel("中度风险")
                .title("血压偏高关注提示")
                .detailText("建议规律监测。")
                .triggerValue("146/94 mmHg")
                .readStatus("UNREAD")
                .triggeredAt("2026-12-01 23:00:00")
                .dateGroup("今天")
                .build();
        when(healthDataService.createMetricRecord(eq(101L), any()))
                .thenReturn(new CreateHealthMetricResultVO(recordVO, warningVO));

        mockMvc.perform(post("/api/app/health/records")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"metricType\":\"BLOOD_PRESSURE\",\"valuePrimary\":146,\"valueSecondary\":94}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.record.displayValue").value("146/94"))
                .andExpect(jsonPath("$.data.triggeredWarning.id").value(20));
    }

    @Test
    @DisplayName("实时数据、趋势图、预警列表、详情及全部已读接口应正常返回")
    void shouldServeHealthEndpointsForAuthenticatedUser() throws Exception {
        String userToken = jwtTokenProvider.generateToken(101L, "159****9998", "ROLE_USER");

        when(healthDataService.getRealtimeHealth(101L)).thenReturn(new RealtimeHealthVO(
                "2026-12-01 23:00:00",
                1,
                List.of(RealtimeMetricVO.builder()
                        .metricType("HEART_RATE")
                        .metricLabel("心率")
                        .unit("次/分")
                        .hasData(true)
                        .displayValue("74")
                        .trendLabel("首次测量")
                        .trendDirection("STABLE")
                        .sourceType("MANUAL")
                        .sourceLabel("手动录入")
                        .measuredAt("2026-12-01 23:00:00")
                        .syncedAt("2026-12-01 23:00:00")
                        .build()),
                List.of()
        ));
        when(healthDataService.getTrend(101L, "BLOOD_PRESSURE", 7)).thenReturn(new HealthTrendVO(
                "BLOOD_PRESSURE", "血压", "mmHg", 7,
                "146/94", "首次测量记录", "146/94", "波动平稳",
                List.of("12/1"),
                List.of(new HealthTrendSeriesVO("收缩压", "#D14338", List.of(new BigDecimal("146")))),
                true
        ));
        HealthWarningVO warningVO = HealthWarningVO.builder()
                .id(20L).metricType("BLOOD_PRESSURE").metricLabel("血压")
                .riskLevel("MEDIUM").riskLevelLabel("中度风险")
                .title("血压偏高关注提示").detailText("建议复测")
                .triggerValue("146/94 mmHg").readStatus("READ")
                .triggeredAt("2026-12-01 23:00:00").dateGroup("今天")
                .build();
        when(healthDataService.pageWarnings(101L, 1, 20, null))
                .thenReturn(new PageVO<>(List.of(warningVO), 1L, 1L, 20L));
        when(healthDataService.getWarningDetail(101L, 20L)).thenReturn(new HealthWarningDetailVO(
                warningVO, "v1.0",
                new HealthTrendVO("BLOOD_PRESSURE", "血压", "mmHg", 30, "146/94", "首次测量记录",
                        "146/94", "波动平稳", List.of("12/1"), List.of(), true),
                "近期监测分析：",
                List.of(new WarningInsightVO("血压关注", "建议复测", "blue")),
                "仅供健康参考，不能替代面诊。"
        ));

        mockMvc.perform(get("/api/app/health/realtime")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.unreadWarningCount").value(1));

        mockMvc.perform(get("/api/app/health/trends?metricType=BLOOD_PRESSURE&days=7")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hasAnyData").value(true));

        mockMvc.perform(get("/api/app/health/warnings")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(get("/api/app/health/warnings/20")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ruleVersion").value("v1.0"));

        mockMvc.perform(post("/api/app/health/warnings/read-all")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        verify(healthDataService).markAllWarningsRead(101L);
    }
}
