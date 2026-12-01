package com.aihealth.module.profile.controller;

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
import com.aihealth.module.profile.service.HealthProfileService;
import com.aihealth.module.profile.vo.AllergyItemVO;
import com.aihealth.module.profile.vo.BasicInfoVO;
import com.aihealth.module.profile.vo.ChronicDiseaseVO;
import com.aihealth.module.profile.vo.FamilyHistoryVO;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 患者端健康档案控制层切片测试（验证鉴权、角色隔离、入参校验与正常响应结构）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@WebMvcTest(controllers = AppHealthProfileController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AppHealthProfileControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private HealthProfileService healthProfileService;

    @Test
    @DisplayName("未登录访问 /api/app/profile 返回 HTTP 401，管理端角色返回 HTTP 403")
    void shouldRejectUnauthenticatedAndAdminRole() throws Exception {
        mockMvc.perform(get("/api/app/profile"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String adminToken = jwtTokenProvider.generateToken(1L, "admin", "ROLE_ADMIN");
        mockMvc.perform(get("/api/app/profile")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("携带 ROLE_USER JWT 获取完整健康档案成功")
    void shouldGetHealthArchiveWithUserJwt() throws Exception {
        String token = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");
        when(healthProfileService.getHealthArchive(101L)).thenReturn(new HealthArchiveVO(
                new BasicInfoVO("张小雨", "MALE", "A", new BigDecimal("175.0"), new BigDecimal("68.5"), true),
                List.of(new AllergyItemVO(1L, "青霉素")),
                List.of(new ChronicDiseaseVO(2L, "高血压", 2022, "")),
                List.of(new FamilyHistoryVO(3L, "FATHER", "高血压", ""))
        ));

        mockMvc.perform(get("/api/app/profile")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.basicInfo.realName").value("张小雨"))
                .andExpect(jsonPath("$.data.allergies[0].allergenName").value("青霉素"))
                .andExpect(jsonPath("$.data.chronicDiseases[0].diagnosedYear").value(2022))
                .andExpect(jsonPath("$.data.familyHistories[0].relation").value("FATHER"));
    }

    @Test
    @DisplayName("更新基本信息校验合法值与非法血型/超范围体重")
    void shouldValidateBasicInfoUpdatePayload() throws Exception {
        String token = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");
        when(healthProfileService.updateBasicInfo(eq(101L), any())).thenReturn(
                new BasicInfoVO("张小雨", "MALE", "B", new BigDecimal("176.0"), new BigDecimal("70.0"), true)
        );

        mockMvc.perform(put("/api/app/profile/basic")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"realName\":\"张小雨\",\"gender\":\"MALE\",\"bloodType\":\"B\",\"heightCm\":176.0,\"weightKg\":70.0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.bloodType").value("B"));

        mockMvc.perform(put("/api/app/profile/basic")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bloodType\":\"XYZ\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));

        mockMvc.perform(put("/api/app/profile/basic")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"weightKg\":999.0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));
    }

    @Test
    @DisplayName("过敏史、慢性病史、家族病史增删接口鉴权与入参校验")
    void shouldHandleSubResourceEndpointsWithValidation() throws Exception {
        String token = jwtTokenProvider.generateToken(101L, "138****8000", "ROLE_USER");
        when(healthProfileService.addAllergy(eq(101L), any())).thenReturn(new AllergyItemVO(10L, "花粉"));
        when(healthProfileService.addChronicDisease(eq(101L), any())).thenReturn(new ChronicDiseaseVO(20L, "高血压", 2022, ""));
        when(healthProfileService.addFamilyHistory(eq(101L), any())).thenReturn(new FamilyHistoryVO(30L, "MOTHER", "糖尿病", ""));

        mockMvc.perform(post("/api/app/profile/allergies")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allergenName\":\"花粉\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(10));

        mockMvc.perform(post("/api/app/profile/chronic")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"diseaseName\":\"高血压\",\"diagnosedYear\":2022}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(20));

        mockMvc.perform(post("/api/app/profile/family")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"relation\":\"MOTHER\",\"diseaseName\":\"糖尿病\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(30));

        mockMvc.perform(delete("/api/app/profile/allergies/10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        verify(healthProfileService).deleteAllergy(101L, 10L);
    }
}
