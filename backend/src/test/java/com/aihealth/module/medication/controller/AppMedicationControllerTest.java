package com.aihealth.module.medication.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aihealth.common.exception.GlobalExceptionHandler;
import com.aihealth.module.medication.service.MedicationService;
import com.aihealth.module.medication.vo.MedicationListVO;
import com.aihealth.module.medication.vo.MedicationPlanVO;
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
 * 患者端用药管理与提醒控制层切片测试
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@WebMvcTest(controllers = AppMedicationController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AppMedicationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private MedicationService medicationService;

    @Test
    @DisplayName("未登录或管理端角色访问用药接口应返回 401/403")
    void shouldRejectUnauthorizedAndAdminRole() throws Exception {
        mockMvc.perform(get("/api/app/medications"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String adminToken = jwtTokenProvider.generateToken(1L, "admin", "ROLE_ADMIN");
        mockMvc.perform(get("/api/app/medications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("用药列表、参数校验新增及提醒开关更新应正确响应")
    void shouldValidateCreateAndListAndUpdateReminder() throws Exception {
        String userToken = jwtTokenProvider.generateToken(202L, "159****9998", "ROLE_USER");

        when(medicationService.listPlans(202L, "ALL")).thenReturn(
                MedicationListVO.builder()
                        .activeCount(1)
                        .expiredCount(0)
                        .list(List.of())
                        .todayPlans(List.of())
                        .build()
        );
        mockMvc.perform(get("/api/app/medications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.activeCount").value(1));

        // 缺少药品名称与时间点触发 Bean Validation 返回 40000
        mockMvc.perform(post("/api/app/medications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dosage\":\"1片\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));

        MedicationPlanVO created = MedicationPlanVO.builder()
                .id(11L)
                .drugName("阿司匹林")
                .dosage("1片")
                .startDate("2026-12-02")
                .freqType("DAILY")
                .freqInterval(1)
                .freqUnit("DAY")
                .freqLabel("每天")
                .remindTimes(List.of("08:00"))
                .remark("")
                .remindEnabled(true)
                .wxSubscribeStatus("NOT_ASKED")
                .wxSubscribeLabel("未授权")
                .status("ACTIVE")
                .statusLabel("当前用药")
                .dueToday(true)
                .build();
        when(medicationService.createPlan(eq(202L), any())).thenReturn(created);

        mockMvc.perform(post("/api/app/medications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "drugName": "阿司匹林",
                                  "dosage": "1片",
                                  "startDate": "2026-12-02",
                                  "freqType": "DAILY",
                                  "remindTimes": ["08:00"]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(11));

        when(medicationService.updateReminder(eq(202L), eq(11L), any())).thenReturn(created);
        mockMvc.perform(put("/api/app/medications/11/reminder")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remindEnabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(delete("/api/app/medications/11")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        verify(medicationService).deletePlan(202L, 11L);
    }
}
