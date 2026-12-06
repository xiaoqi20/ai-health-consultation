package com.aihealth.module.health.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aihealth.common.exception.GlobalExceptionHandler;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.health.dto.WarningConditionExprDTO;
import com.aihealth.module.health.service.AdminWarningRuleService;
import com.aihealth.module.health.vo.HealthWarningRuleVO;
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
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 管理端健康预警规则控制器切片测试（验证双端角色隔离、参数校验与接口响应结构）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@WebMvcTest(controllers = AdminWarningRuleController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AdminWarningRuleControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private AdminWarningRuleService adminWarningRuleService;

    @Test
    @DisplayName("未登录访问返回 401/40100；患者端 ROLE_USER 访问返回 403/40300")
    void shouldEnforceAdminAuthenticationAndRoleIsolation() throws Exception {
        mockMvc.perform(get("/api/admin/warning-rules"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String patientToken = jwtTokenProvider.generateToken(1001L, "138****0000", "ROLE_USER");
        mockMvc.perform(get("/api/admin/warning-rules")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("管理员应能正常分页查询、新增、编辑与切换预警规则启停状态")
    void shouldManageWarningRulesWithAdminToken() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "SUPER_ADMIN");
        HealthWarningRuleVO sample = sampleRuleVo(1L, "ENABLED");
        when(adminWarningRuleService.pageRules("血压", "BLOOD_PRESSURE", "HIGH", "ENABLED", 1, 10))
                .thenReturn(new PageVO<>(List.of(sample), 1L, 1L, 10L));
        when(adminWarningRuleService.createRule(eq(1L), any())).thenReturn(sample);
        when(adminWarningRuleService.updateRule(eq(1L), eq(1L), any())).thenReturn(sample);
        when(adminWarningRuleService.updateStatus(1L, 1L, "DISABLED"))
                .thenReturn(sampleRuleVo(1L, "DISABLED"));

        mockMvc.perform(get("/api/admin/warning-rules")
                        .param("keyword", "血压")
                        .param("metricType", "BLOOD_PRESSURE")
                        .param("riskLevel", "HIGH")
                        .param("status", "ENABLED")
                        .param("pageNum", "1")
                        .param("pageSize", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].ruleCode").value("BP_HIGH_HIGH"));

        String createBody = """
                {
                  "ruleCode": "BP_HIGH_HIGH",
                  "metricType": "BLOOD_PRESSURE",
                  "riskLevel": "HIGH",
                  "conditionExpr": {"primaryGte": 160, "secondaryGte": 100, "logic": "OR"},
                  "titleTemplate": "血压明显升高提示",
                  "adviceTemplate": "建议静坐休息后复测，必要时及时就医。",
                  "version": "v1.0",
                  "status": "ENABLED"
                }
                """;
        mockMvc.perform(post("/api/admin/warning-rules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.titleTemplate").value("血压明显升高提示"));

        String updateBody = """
                {
                  "metricType": "BLOOD_PRESSURE",
                  "riskLevel": "HIGH",
                  "conditionExpr": {"primaryGte": 160, "secondaryGte": 100, "logic": "OR"},
                  "titleTemplate": "血压明显升高提示",
                  "adviceTemplate": "建议静坐休息后复测，必要时及时就医。",
                  "version": "v1.1",
                  "status": "ENABLED"
                }
                """;
        mockMvc.perform(put("/api/admin/warning-rules/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(1));

        mockMvc.perform(put("/api/admin/warning-rules/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("DISABLED"));
    }

    @Test
    @DisplayName("新增预警规则缺少必填字段或编码非法时应由 @Valid 拦截返回 code=40000")
    void shouldRejectInvalidRulePayload() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(2L, "content_admin", "CONTENT_ADMIN");
        String invalidBody = """
                {
                  "ruleCode": "bp-invalid!",
                  "metricType": "BLOOD_PRESSURE",
                  "riskLevel": "HIGH",
                  "conditionExpr": {"primaryGte": 160},
                  "titleTemplate": "",
                  "adviceTemplate": "仅供参考"
                }
                """;
        mockMvc.perform(post("/api/admin/warning-rules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));
    }

    @Test
    @DisplayName("底层抛出 DuplicateKeyException 时全局异常处理应转为 code=40000")
    void shouldReturnBadRequestWhenDuplicateKeyExceptionOccurs() throws Exception {
        String adminToken = jwtTokenProvider.generateAdminToken(1L, "admin", "SUPER_ADMIN");
        when(adminWarningRuleService.createRule(eq(1L), any()))
                .thenThrow(new DuplicateKeyException("Duplicate entry 'BP_HIGH_HIGH'"));

        String validBody = """
                {
                  "ruleCode": "BP_HIGH_HIGH",
                  "metricType": "BLOOD_PRESSURE",
                  "riskLevel": "HIGH",
                  "conditionExpr": {"primaryGte": 160, "secondaryGte": 100, "logic": "OR"},
                  "titleTemplate": "血压明显升高提示",
                  "adviceTemplate": "建议静坐休息后复测，必要时及时就医。"
                }
                """;
        mockMvc.perform(post("/api/admin/warning-rules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000))
                .andExpect(jsonPath("$.msg").value("数据已存在，请勿重复提交"));
    }

    private HealthWarningRuleVO sampleRuleVo(Long id, String status) {
        WarningConditionExprDTO expr = new WarningConditionExprDTO();
        expr.setPrimaryGte(new BigDecimal("160"));
        expr.setSecondaryGte(new BigDecimal("100"));
        expr.setLogic("OR");
        return new HealthWarningRuleVO(
                id,
                "BP_HIGH_HIGH",
                "BLOOD_PRESSURE",
                "HIGH",
                expr,
                "血压明显升高提示",
                "建议静坐休息后复测，必要时及时就医。",
                "v1.0",
                status,
                1L,
                "2026-12-06 08:00:00",
                "2026-12-06 08:00:00",
                "2026-12-06 08:00:00"
        );
    }
}
