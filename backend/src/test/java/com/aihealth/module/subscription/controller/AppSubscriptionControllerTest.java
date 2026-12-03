package com.aihealth.module.subscription.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aihealth.common.exception.GlobalExceptionHandler;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.subscription.service.PointsLedgerService;
import com.aihealth.module.subscription.service.SubscriptionService;
import com.aihealth.module.subscription.vo.PointsLedgerItemVO;
import com.aihealth.module.subscription.vo.PointsSummaryVO;
import com.aihealth.module.subscription.vo.RestoreSubscriptionResultVO;
import com.aihealth.module.subscription.vo.SubscriptionOrderResultVO;
import com.aihealth.module.subscription.vo.SubscriptionOverviewVO;
import com.aihealth.module.subscription.vo.SubscriptionPlanVO;
import com.aihealth.module.subscription.vo.UserSubscriptionVO;
import com.aihealth.security.JwtAuthenticationFilter;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.SecurityConfig;
import com.aihealth.security.TokenBlacklistStore;
import java.math.BigDecimal;
import java.time.LocalDateTime;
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
 * 患者端订阅与积分账本控制层切片测试
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@WebMvcTest(controllers = {AppSubscriptionController.class, AppPointsController.class})
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AppSubscriptionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private SubscriptionService subscriptionService;

    @MockitoBean
    private PointsLedgerService pointsLedgerService;

    @Test
    @DisplayName("未登录或管理端角色访问订阅与积分接口应返回 401/403")
    void shouldRejectUnauthorizedAndAdminRole() throws Exception {
        mockMvc.perform(get("/api/app/subscription/overview"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String adminToken = jwtTokenProvider.generateToken(1L, "admin", "ROLE_ADMIN");
        mockMvc.perform(get("/api/app/points/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("订阅总览、开通下单校验、恢复购买及积分账本查询应正常响应")
    void shouldHandleSubscriptionAndPointsEndpoints() throws Exception {
        String userToken = jwtTokenProvider.generateToken(202L, "159****9998", "ROLE_USER");
        LocalDateTime now = LocalDateTime.now();

        SubscriptionPlanVO planVO = new SubscriptionPlanVO(
                1L,
                "MONTHLY_VIP_300",
                "连续包月会员",
                new BigDecimal("19.90"),
                new BigDecimal("39.90"),
                30,
                300,
                true,
                List.of("每月赠送 300 积分"),
                "首月特惠"
        );
        SubscriptionOverviewVO overviewVO = new SubscriptionOverviewVO(
                "FREE",
                false,
                null,
                10,
                "章小雨 (159****9998)",
                null,
                List.of(planVO),
                "到期自动续费，可随时取消",
                "本地模拟支付说明",
                "协议摘要"
        );
        when(subscriptionService.getOverview(202L)).thenReturn(overviewVO);

        mockMvc.perform(get("/api/app/subscription/overview")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.plans[0].monthlyPointsGrant").value(300));

        // 缺少必填字段触发 40000 参数校验错误
        mockMvc.perform(post("/api/app/subscription/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));

        UserSubscriptionVO orderVO = new UserSubscriptionVO(
                11L,
                "SUB202612030011",
                1L,
                "MONTHLY_VIP_300",
                "连续包月会员",
                new BigDecimal("19.90"),
                "MOCK_WECHAT",
                "微信支付",
                "PAID",
                "ACTIVE",
                "生效中",
                now,
                now.plusDays(30),
                now,
                now
        );
        when(subscriptionService.createOrder(eq(202L), any()))
                .thenReturn(new SubscriptionOrderResultVO(orderVO, 300, 310, "VIP", now.plusDays(30), false));

        mockMvc.perform(post("/api/app/subscription/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "planCode": "MONTHLY_VIP_300",
                                  "payChannel": "MOCK_WECHAT",
                                  "agreedTerms": true,
                                  "clientRequestId": "req-ctrl-1"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.grantedPoints").value(300))
                .andExpect(jsonPath("$.data.pointsBalance").value(310));

        when(subscriptionService.restoreSubscription(202L))
                .thenReturn(new RestoreSubscriptionResultVO(true, "已恢复有效会员", "VIP", now.plusDays(30), 310, orderVO));

        mockMvc.perform(post("/api/app/subscription/restore")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.restored").value(true));

        when(pointsLedgerService.getPointsSummary(202L))
                .thenReturn(new PointsSummaryVO(310, 310, 0, "VIP", now.plusDays(30), 300, "规则说明"));

        mockMvc.perform(get("/api/app/points/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.monthlyGrantPoints").value(300));

        when(pointsLedgerService.listPointsLedger(202L, "ALL", 1, 20))
                .thenReturn(new PageVO<>(List.of(
                        new PointsLedgerItemVO(
                                1L,
                                "SUB_GRANT",
                                "订阅赠送",
                                300,
                                310,
                                "SUBSCRIPTION",
                                11L,
                                "开通连续包月会员赠送 300 积分",
                                now
                        )
                ), 1L, 1L, 20L));

        mockMvc.perform(get("/api/app/points/ledger")
                        .param("direction", "ALL")
                        .param("page", "1")
                        .param("pageSize", "20")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.list[0].pointsDelta").value(300));
    }
}
