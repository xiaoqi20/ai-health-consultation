package com.aihealth.module.expert.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aihealth.common.exception.GlobalExceptionHandler;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.expert.service.ExpertService;
import com.aihealth.module.expert.service.HospitalService;
import com.aihealth.module.expert.vo.ExpertDetailVO;
import com.aihealth.module.expert.vo.ExpertFilterOptionsVO;
import com.aihealth.module.expert.vo.ExpertMessageVO;
import com.aihealth.module.expert.vo.ExpertOrderVO;
import com.aihealth.module.expert.vo.ExpertSummaryVO;
import com.aihealth.module.expert.vo.HospitalListVO;
import com.aihealth.module.expert.vo.HospitalVO;
import com.aihealth.module.expert.vo.SendExpertMessageResultVO;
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
 * 患者端在线专家与附近医院控制层切片测试
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@WebMvcTest(controllers = {AppExpertController.class, AppHospitalController.class})
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AppExpertAndHospitalControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private ExpertService expertService;

    @MockitoBean
    private HospitalService hospitalService;

    @Test
    @DisplayName("未登录或管理端角色访问专家与附近医院接口应被拦截")
    void shouldRejectUnauthorizedAndAdminRole() throws Exception {
        mockMvc.perform(get("/api/app/experts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        mockMvc.perform(get("/api/app/hospitals"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String adminToken = jwtTokenProvider.generateToken(1L, "admin", "ROLE_ADMIN");
        mockMvc.perform(get("/api/app/experts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("患者端查询专家筛选项、列表、详情及附近医院接口应正常返回")
    void shouldQueryExpertsAndHospitalsWithUserRole() throws Exception {
        String userToken = jwtTokenProvider.generateToken(301L, "159****9998", "ROLE_USER");

        ExpertFilterOptionsVO filterVO = new ExpertFilterOptionsVO(
                List.of("全国", "北京"),
                List.of("全部科室", "内科"),
                List.of(new ExpertFilterOptionsVO.SortOptionVO("COMPREHENSIVE", "综合排序"))
        );
        when(expertService.getFilterOptions()).thenReturn(filterVO);

        mockMvc.perform(get("/api/app/experts/filters")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.cities[0]").value("全国"));

        ExpertSummaryVO summaryVO = new ExpertSummaryVO(
                1L, "张志明", "张", "", "主任医师", "内科", "北京协和医院",
                "北京", "北京", new BigDecimal("4.95"), 2860, "2800+",
                List.of("高血压管理"), 10, false, false, "ONLINE"
        );
        when(expertService.listExperts("北京", "内科", "RATING", "张", 1, 10))
                .thenReturn(new PageVO<>(List.of(summaryVO), 1, 1, 10));

        mockMvc.perform(get("/api/app/experts")
                        .param("city", "北京")
                        .param("department", "内科")
                        .param("sort", "RATING")
                        .param("keyword", "张")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.list[0].name").value("张志明"));

        ExpertDetailVO detailVO = new ExpertDetailVO(
                1L, "张志明", "张", "", "主任医师", "内科", "北京协和医院",
                "北京", "北京", new BigDecimal("4.95"), 2860, "2800+",
                List.of("高血压管理"), "简介", 10, false, false, "ONLINE",
                300, null, List.of("规则1"), "语音/视频暂未开放"
        );
        when(expertService.getExpertDetail(301L, 1L)).thenReturn(detailVO);

        mockMvc.perform(get("/api/app/experts/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.userPointsBalance").value(300));

        HospitalVO hospitalVO = new HospitalVO(
                1L, "北京协和医院", "三级甲等", "北京", "北京",
                "北京市东城区帅府园一号", "010-69156114", "24小时",
                new BigDecimal("39.912310"), new BigDecimal("116.416020"),
                0.5, "500m", false, "", "暂未接入挂号"
        );
        when(hospitalService.listNearbyHospitals(39.91, 116.41, null, null, 1, 10))
                .thenReturn(new HospitalListVO(1, 1, 10, true, "按距离排序", List.of("全部", "北京"), List.of(hospitalVO)));

        mockMvc.perform(get("/api/app/hospitals")
                        .param("latitude", "39.91")
                        .param("longitude", "116.41")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.distanceAvailable").value(true))
                .andExpect(jsonPath("$.data.list[0].distanceText").value("500m"));
    }

    @Test
    @DisplayName("下单、发送消息与结束会话接口应完成参数校验并正确返回")
    void shouldValidateAndHandleConsultOrderLifecycle() throws Exception {
        String userToken = jwtTokenProvider.generateToken(301L, "159****9998", "ROLE_USER");

        // 缺少 clientRequestId 和 confirmConsume 应被 Jakarta Validation 拦截并返回 40000
        mockMvc.perform(post("/api/app/experts/1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"consultType\":\"TEXT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));

        // 空消息发送应被拦截返回 40000
        mockMvc.perform(post("/api/app/experts/orders/901/messages")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"   \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));

        ExpertOrderVO orderVO = new ExpertOrderVO(
                901L, "ECO202612030001", 1L, "张志明", "张", "", "主任医师", "内科",
                "北京协和医院", "TEXT", 10, 801L, "ACTIVE", "进行中",
                "2026-12-03 00:10:00", "", 290
        );
        when(expertService.createConsultOrder(eq(301L), eq(1L), any())).thenReturn(orderVO);

        mockMvc.perform(post("/api/app/experts/1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "consultType": "TEXT",
                                  "clientRequestId": "req-1001",
                                  "confirmConsume": true
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(901));

        SendExpertMessageResultVO msgResult = new SendExpertMessageResultVO(
                new ExpertMessageVO(11L, 901L, "USER", "TEXT", "血压波动如何注意？", "SENT", "2026-12-03 00:11:00"),
                new ExpertMessageVO(12L, 901L, "EXPERT", "TEXT", "建议静坐后复测血压，仅供参考。", "SENT", "2026-12-03 00:11:01")
        );
        when(expertService.sendMessage(eq(301L), eq(901L), any())).thenReturn(msgResult);

        mockMvc.perform(post("/api/app/experts/orders/901/messages")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"血压波动如何注意？\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.expertMessage.senderRole").value("EXPERT"));

        ExpertOrderVO endedVO = new ExpertOrderVO(
                901L, "ECO202612030001", 1L, "张志明", "张", "", "主任医师", "内科",
                "北京协和医院", "TEXT", 10, 801L, "COMPLETED", "已结束",
                "2026-12-03 00:10:00", "2026-12-03 00:12:00", 290
        );
        when(expertService.endOrder(301L, 901L)).thenReturn(endedVO);

        mockMvc.perform(post("/api/app/experts/orders/901/end")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));
    }
}
