package com.aihealth.module.device.controller;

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
import com.aihealth.module.device.service.DeviceService;
import com.aihealth.module.device.vo.DeviceCatalogVO;
import com.aihealth.module.device.vo.DeviceSyncResultVO;
import com.aihealth.module.device.vo.UserDeviceVO;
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
 * 患者端智能监测设备控制层切片测试
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@WebMvcTest(controllers = AppDeviceController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        JwtTokenProvider.class,
        TokenBlacklistStore.class
})
class AppDeviceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private DeviceService deviceService;

    @Test
    @DisplayName("未登录或管理端角色访问设备接口应返回 401/403")
    void shouldRejectUnauthorizedAndAdminRole() throws Exception {
        mockMvc.perform(get("/api/app/devices"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        String adminToken = jwtTokenProvider.generateToken(1L, "admin", "ROLE_ADMIN");
        mockMvc.perform(get("/api/app/devices")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @DisplayName("目录检索、绑定校验、状态切换、同步及删除接口应正常响应")
    void shouldHandleCatalogBindSyncConnectionAndDelete() throws Exception {
        String userToken = jwtTokenProvider.generateToken(202L, "159****9998", "ROLE_USER");

        DeviceCatalogVO catalogVO = DeviceCatalogVO.builder()
                .id(6L)
                .category("BLOOD_PRESSURE")
                .categoryLabel("血压计")
                .brand("欧姆龙")
                .modelName("欧姆龙 U32")
                .supportedMetrics(List.of("BLOOD_PRESSURE", "HEART_RATE"))
                .recommended(true)
                .boundByCurrentUser(false)
                .build();
        when(deviceService.listCatalog(202L, "RECOMMENDED", "欧姆龙")).thenReturn(List.of(catalogVO));

        mockMvc.perform(get("/api/app/devices/catalog")
                        .param("category", "RECOMMENDED")
                        .param("keyword", "欧姆龙")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].modelName").value("欧姆龙 U32"));

        // 缺少 catalogId 与 permissionGranted 触发参数校验错误 40000
        mockMvc.perform(post("/api/app/devices/bind")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));

        UserDeviceVO boundVO = UserDeviceVO.builder()
                .id(31L)
                .catalogId(6L)
                .category("BLOOD_PRESSURE")
                .categoryLabel("血压计")
                .brand("欧姆龙")
                .modelName("欧姆龙 U32")
                .aliasName("欧姆龙 U32")
                .connectStatus("CONNECTED")
                .connectStatusLabel("已连接")
                .supportedMetrics(List.of("BLOOD_PRESSURE", "HEART_RATE"))
                .build();
        when(deviceService.bindDevice(eq(202L), any())).thenReturn(boundVO);

        mockMvc.perform(post("/api/app/devices/bind")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "catalogId": 6,
                                  "permissionGranted": true
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(31))
                .andExpect(jsonPath("$.data.connectStatus").value("CONNECTED"));

        when(deviceService.renameDevice(eq(202L), eq(31L), any())).thenReturn(boundVO);
        mockMvc.perform(put("/api/app/devices/31/rename")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"aliasName\":\"客厅血压计\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        when(deviceService.updateConnection(eq(202L), eq(31L), any())).thenReturn(boundVO);
        mockMvc.perform(put("/api/app/devices/31/connection")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"DISCONNECT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        when(deviceService.syncDevice(eq(202L), eq(31L), any())).thenReturn(
                DeviceSyncResultVO.builder()
                        .device(boundVO)
                        .syncedAt("2026-12-02 16:20:00")
                        .syncSummary("已同步 2 项模拟指标（血压、心率）")
                        .syncedMetrics(List.of())
                        .triggeredWarnings(List.of())
                        .build()
        );
        mockMvc.perform(post("/api/app/devices/31/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.syncSummary").value("已同步 2 项模拟指标（血压、心率）"));

        // 测试真实蓝牙设备上报指标体结构与字段校验
        mockMvc.perform(post("/api/app/devices/31/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourceType": "DEVICE_SYNC",
                                  "metrics": [
                                    {
                                      "metricType": "HEART_RATE",
                                      "valuePrimary": 76,
                                      "measuredAt": "2026-12-02 18:52:00"
                                    }
                                  ]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(post("/api/app/devices/31/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "metrics": [
                                    {
                                      "metricType": "HEART_RATE",
                                      "valuePrimary": 0
                                    }
                                  ]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40000));

        mockMvc.perform(delete("/api/app/devices/31")
                        .param("deleteHistoryData", "true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        verify(deviceService).deleteDevice(202L, 31L, true);
    }
}
