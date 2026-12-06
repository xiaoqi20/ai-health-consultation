package com.aihealth.module.expert.controller;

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
import com.aihealth.module.expert.service.AdminHospitalService;
import com.aihealth.module.expert.vo.AdminHospitalVO;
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
 * 管理端附近医院控制器切片测试
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@WebMvcTest(controllers = AdminHospitalController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AdminHospitalControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private AdminHospitalService adminHospitalService;

    @Test
    @DisplayName("未登录访问返回 401/40100；患者端 ROLE_USER 访问返回 403/40300")
    void shouldEnforceRoleIsolation() throws Exception {
        mockMvc.perform(get("/api/admin/hospitals"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String patientToken = jwtTokenProvider.generateToken(1001L, "138****0000", "ROLE_USER");
        mockMvc.perform(get("/api/admin/hospitals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("管理员应能正常完成医院分页查询、新增、编辑、切换状态与删除")
    void shouldManageHospitalsWithAdminToken() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "SUPER_ADMIN");
        AdminHospitalVO sample = sampleHospitalVo(1L, "ENABLED");
        when(adminHospitalService.pageHospitals("协和", "北京市", "ENABLED", 1, 10))
                .thenReturn(new PageVO<>(List.of(sample), 1L, 1L, 10L));
        when(adminHospitalService.createHospital(any())).thenReturn(sample);
        when(adminHospitalService.updateHospital(eq(1L), any())).thenReturn(sample);
        when(adminHospitalService.updateHospitalStatus(1L, "DISABLED")).thenReturn(sampleHospitalVo(1L, "DISABLED"));
        doNothing().when(adminHospitalService).deleteHospital(1L);

        mockMvc.perform(get("/api/admin/hospitals")
                        .param("keyword", "协和")
                        .param("city", "北京市")
                        .param("status", "ENABLED")
                        .param("pageNum", "1")
                        .param("pageSize", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1));

        String saveBody = """
                {
                  "name": "北京协和医院",
                  "levelTag": "三级甲等",
                  "province": "北京",
                  "city": "北京市",
                  "address": "东城区帅府园一号",
                  "phone": "010-69156114",
                  "businessHours": "08:00-17:30",
                  "latitude": 39.913672,
                  "longitude": 116.416341,
                  "bookingUrl": "",
                  "status": "ENABLED"
                }
                """;
        mockMvc.perform(post("/api/admin/hospitals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(saveBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(put("/api/admin/hospitals/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(saveBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(put("/api/admin/hospitals/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DISABLED"));

        mockMvc.perform(delete("/api/admin/hospitals/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    @DisplayName("经纬度超出合法范围时应返回 40000 校验错误")
    void shouldRejectOutOfRangeCoordinates() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "SUPER_ADMIN");
        String invalidBody = """
                {
                  "name": "坐标异常医院",
                  "province": "北京",
                  "city": "北京市",
                  "address": "测试路",
                  "latitude": 99.0,
                  "longitude": 116.4
                }
                """;
        mockMvc.perform(post("/api/admin/hospitals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));
    }

    private AdminHospitalVO sampleHospitalVo(Long id, String status) {
        return new AdminHospitalVO(
                id,
                "北京协和医院",
                "三级甲等",
                "北京",
                "北京市",
                "东城区帅府园一号",
                "010-69156114",
                "08:00-17:30",
                new BigDecimal("39.913672"),
                new BigDecimal("116.416341"),
                "",
                status,
                "2026-12-06 09:00:00",
                "2026-12-06 09:00:00"
        );
    }
}
