package com.aihealth.module.consult.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aihealth.common.exception.GlobalExceptionHandler;
import com.aihealth.common.result.PageVO;
import com.aihealth.config.AppProperties;
import com.aihealth.module.expert.service.ExpertService;
import com.aihealth.module.expert.service.HospitalService;
import com.aihealth.module.expert.vo.ExpertSummaryVO;
import com.aihealth.module.expert.vo.HospitalListVO;
import com.aihealth.module.expert.vo.HospitalVO;
import com.aihealth.module.health.service.HealthDataService;
import com.aihealth.module.health.vo.HealthWarningVO;
import com.aihealth.module.health.vo.RealtimeHealthVO;
import com.aihealth.module.health.vo.RealtimeMetricVO;
import com.aihealth.module.library.service.HealthLibraryService;
import com.aihealth.module.library.vo.HealthDocDetailVO;
import com.aihealth.module.library.vo.HealthDocVO;
import com.aihealth.module.medication.service.MedicationService;
import com.aihealth.module.medication.vo.MedicationListVO;
import com.aihealth.module.medication.vo.MedicationPlanVO;
import com.aihealth.module.profile.service.HealthProfileService;
import com.aihealth.module.profile.vo.BasicInfoVO;
import com.aihealth.module.profile.vo.HealthArchiveVO;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 内部 AI 只读上下文控制器切片测试（验证内部令牌 fail-closed、二次档案授权与脱敏返回）
 *
 * @author xiaoqi
 * @date 2026-12-20
 */
@WebMvcTest(controllers = InternalAiContextController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class InternalAiContextControllerTest {

    private static final String INTERNAL_HEADER = "X-Internal-Token";
    private static final String VALID_TOKEN = "test-internal-secret-token";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppProperties appProperties;

    @MockitoBean
    private HealthProfileService healthProfileService;

    @MockitoBean
    private HealthDataService healthDataService;

    @MockitoBean
    private MedicationService medicationService;

    @MockitoBean
    private HealthLibraryService healthLibraryService;

    @MockitoBean
    private ExpertService expertService;

    @MockitoBean
    private HospitalService hospitalService;

    private HealthArchiveVO mockArchive(boolean authorized) {
        BasicInfoVO basic = new BasicInfoVO("测试用户", "男", "O", BigDecimal.valueOf(175), BigDecimal.valueOf(70), authorized);
        return new HealthArchiveVO(basic, List.of(), List.of(), List.of());
    }

    @Test
    @DisplayName("缺失或错误内部令牌以及服务端未配置令牌时应返回 401/40100")
    void shouldRejectInvalidOrUnconfiguredInternalToken() throws Exception {
        appProperties.getAi().setInternalToken(VALID_TOKEN);
        mockMvc.perform(get("/internal/ai/context/health-metrics").param("userId", "1001"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        mockMvc.perform(get("/internal/ai/context/health-metrics")
                        .param("userId", "1001")
                        .header(INTERNAL_HEADER, "wrong-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        appProperties.getAi().setInternalToken("");
        mockMvc.perform(get("/internal/ai/context/health-metrics")
                        .param("userId", "1001")
                        .header(INTERNAL_HEADER, VALID_TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    @DisplayName("未开启健康档案读取授权时，三类个人接口均返回 authorized=false 且不访问下游服务")
    void shouldBlockPersonalContextWhenUnauthorized() throws Exception {
        appProperties.getAi().setInternalToken(VALID_TOKEN);
        when(healthProfileService.getHealthArchive(1002L)).thenReturn(mockArchive(false));

        mockMvc.perform(get("/internal/ai/context/health-metrics")
                        .param("userId", "1002")
                        .header(INTERNAL_HEADER, VALID_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.authorized").value(false))
                .andExpect(jsonPath("$.data.metrics").isEmpty());

        mockMvc.perform(get("/internal/ai/context/medications")
                        .param("userId", "1002")
                        .header(INTERNAL_HEADER, VALID_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.authorized").value(false))
                .andExpect(jsonPath("$.data.items").isEmpty());

        mockMvc.perform(get("/internal/ai/context/history-docs")
                        .param("userId", "1002")
                        .param("keyword", "血糖")
                        .header(INTERNAL_HEADER, VALID_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.authorized").value(false))
                .andExpect(jsonPath("$.data.items").isEmpty());

        verifyNoInteractions(healthDataService, medicationService, healthLibraryService);
    }

    @Test
    @DisplayName("已授权时应返回脱敏体征预警、在服药物与仅限已解析且截断的历史资料摘要")
    void shouldReturnSanitizedPersonalContextWhenAuthorized() throws Exception {
        appProperties.getAi().setInternalToken(VALID_TOKEN);
        when(healthProfileService.getHealthArchive(1001L)).thenReturn(mockArchive(true));

        RealtimeMetricVO hr = new RealtimeMetricVO(
                "HEART_RATE", "心率", "bpm", true, "98",
                BigDecimal.valueOf(98), null, "偏高", "UP", "BLE", "手环", "2026-12-20 08:30:00", "2026-12-20 08:31:00"
        );
        RealtimeMetricVO emptyMetric = new RealtimeMetricVO(
                "SPO2", "血氧", "%", false, "--",
                null, null, "", "", "", "", "", ""
        );
        HealthWarningVO warning = HealthWarningVO.builder()
                .id(1L).metricLabel("心率").riskLevelLabel("中风险")
                .title("静息心率偏高").triggerValue("98 bpm").triggeredAt("2026-12-20 08:30:00")
                .build();
        when(healthDataService.getRealtimeHealth(1001L))
                .thenReturn(new RealtimeHealthVO("2026-12-20 08:31:00", 1, List.of(hr, emptyMetric), List.of()));
        when(healthDataService.pageWarnings(1001L, 1, 5, null))
                .thenReturn(new PageVO<>(List.of(warning), 1L, 1L, 5L));

        MedicationPlanVO plan = MedicationPlanVO.builder()
                .id(11L).drugName("苯磺酸氨氯地平片").dosage("5mg").startDate("2026-10-01").endDate("")
                .build();
        when(medicationService.listPlans(1001L, "ACTIVE"))
                .thenReturn(new MedicationListVO(1L, 0L, List.of(plan), List.of()));

        HealthDocVO parsingDoc = new HealthDocVO(20L, "未完成报告", "LAB", "化验单", "2026-12-19", "", "PARSING", "", List.of());
        HealthDocVO parsedDoc = new HealthDocVO(21L, "年度体检", "CHECKUP", "体检报告", "2026-11-28", "备注", "PARSED", "", List.of());
        String longText = "空腹血糖 6.4 mmol/L，".repeat(30);
        HealthDocDetailVO parsedDetail = new HealthDocDetailVO(
                21L, "年度体检", "CHECKUP", "体检报告", "2026-11-28", "备注", "PARSED", "", List.of(), longText, "仅供参考"
        );
        when(healthLibraryService.listDocs(1001L, "血糖", null, null, 1, 5))
                .thenReturn(new PageVO<>(List.of(parsingDoc, parsedDoc), 2L, 1L, 5L));
        when(healthLibraryService.getDocDetail(1001L, 21L)).thenReturn(parsedDetail);

        mockMvc.perform(get("/internal/ai/context/health-metrics")
                        .param("userId", "1001")
                        .header(INTERNAL_HEADER, VALID_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.authorized").value(true))
                .andExpect(jsonPath("$.data.unreadWarningCount").value(1))
                .andExpect(jsonPath("$.data.metrics.length()").value(1))
                .andExpect(jsonPath("$.data.metrics[0].metricLabel").value("心率"))
                .andExpect(jsonPath("$.data.warnings[0].title").value("静息心率偏高"));

        mockMvc.perform(get("/internal/ai/context/medications")
                        .param("userId", "1001")
                        .header(INTERNAL_HEADER, VALID_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.authorized").value(true))
                .andExpect(jsonPath("$.data.activeCount").value(1))
                .andExpect(jsonPath("$.data.items[0].drugName").value("苯磺酸氨氯地平片"));

        mockMvc.perform(get("/internal/ai/context/history-docs")
                        .param("userId", "1001")
                        .param("keyword", "血糖")
                        .header(INTERNAL_HEADER, VALID_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.authorized").value(true))
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].docId").value(21))
                .andExpect(jsonPath("$.data.items[0].summary").value(longText.substring(0, 300) + "..."));
    }

    @Test
    @DisplayName("公共推荐资源端点无需档案授权即可返回，非 GET 请求应被安全配置拦截")
    void shouldAllowCareResourcesWithoutProfileAuthAndRejectPost() throws Exception {
        appProperties.getAi().setInternalToken(VALID_TOKEN);
        ExpertSummaryVO expert = new ExpertSummaryVO(
                1L, "张医生", "张", "", "主任医师", "心血管内科", "市中心医院", "北京", "北京",
                BigDecimal.valueOf(4.9), 120, "120+", List.of("高血压"), 50, false, false, "ONLINE"
        );
        HospitalVO hospital = new HospitalVO(
                2L, "市中心医院", "三甲", "北京", "北京", "示例路 1 号", "", "",
                null, null, null, "距离暂不可用", false, "", "请现场挂号"
        );
        when(expertService.listExperts("北京", "心血管内科", null, "心悸", 1, 3))
                .thenReturn(new PageVO<>(List.of(expert), 1L, 1L, 3L));
        when(hospitalService.listNearbyHospitals(null, null, "北京", "心悸", 1, 3))
                .thenReturn(new HospitalListVO(1L, 1L, 3L, false, "", List.of("北京"), List.of(hospital)));

        mockMvc.perform(get("/internal/ai/context/care-resources")
                        .param("department", "心血管内科")
                        .param("keyword", "心悸")
                        .param("city", "北京")
                        .header(INTERNAL_HEADER, VALID_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.experts[0].name").value("张医生"))
                .andExpect(jsonPath("$.data.hospitals[0].name").value("市中心医院"));

        verifyNoInteractions(healthProfileService);

        // 验证细科室与长症状关键词无命中时，自动回退大科“内科”及无关键词医院查询
        when(expertService.listExperts("北京", "心血管内科", null, "手环心率预警偏高", 1, 3))
                .thenReturn(new PageVO<>(List.of(), 0L, 1L, 3L));
        when(expertService.listExperts("北京", "内科", null, null, 1, 3))
                .thenReturn(new PageVO<>(List.of(expert), 1L, 1L, 3L));
        when(hospitalService.listNearbyHospitals(null, null, "北京", "手环心率预警偏高", 1, 3))
                .thenReturn(new HospitalListVO(0L, 1L, 3L, false, "", List.of("北京"), List.of()));
        when(hospitalService.listNearbyHospitals(null, null, "北京", null, 1, 3))
                .thenReturn(new HospitalListVO(1L, 1L, 3L, false, "", List.of("北京"), List.of(hospital)));

        mockMvc.perform(get("/internal/ai/context/care-resources")
                        .param("department", "心血管内科")
                        .param("keyword", "手环心率预警偏高")
                        .param("city", "北京")
                        .header(INTERNAL_HEADER, VALID_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.experts[0].name").value("张医生"))
                .andExpect(jsonPath("$.data.hospitals[0].name").value("市中心医院"));

        mockMvc.perform(post("/internal/ai/context/medications")
                        .param("userId", "1001")
                        .header(INTERNAL_HEADER, VALID_TOKEN))
                .andExpect(status().isUnauthorized());
    }
}
