package com.aihealth.module.device.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.module.device.dto.BindDeviceDTO;
import com.aihealth.module.device.dto.RenameDeviceDTO;
import com.aihealth.module.device.dto.SyncDeviceDTO;
import com.aihealth.module.device.dto.SyncMetricItemDTO;
import com.aihealth.module.device.dto.UpdateDeviceConnectionDTO;
import com.aihealth.module.device.entity.DeviceCatalog;
import com.aihealth.module.device.entity.UserDevice;
import com.aihealth.module.device.mapper.DeviceCatalogMapper;
import com.aihealth.module.device.mapper.UserDeviceMapper;
import com.aihealth.module.device.service.impl.DeviceServiceImpl;
import com.aihealth.module.device.vo.DeviceCatalogVO;
import com.aihealth.module.device.vo.DeviceSyncResultVO;
import com.aihealth.module.device.vo.UserDeviceVO;
import com.aihealth.module.health.enums.MetricSourceType;
import com.aihealth.module.health.service.HealthDataService;
import com.aihealth.module.health.vo.CreateHealthMetricResultVO;
import com.aihealth.module.health.vo.HealthMetricRecordVO;
import com.aihealth.module.health.vo.HealthWarningVO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

/**
 * 智能监测设备服务单元测试（覆盖目录筛选、拒权拦截、状态切换、指标同步与越权保护）
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@ExtendWith(MockitoExtension.class)
class DeviceServiceImplTest {

    @Mock
    private DeviceCatalogMapper deviceCatalogMapper;
    @Mock
    private UserDeviceMapper userDeviceMapper;
    @Mock
    private HealthDataService healthDataService;

    private DeviceServiceImpl deviceService;

    @BeforeAll
    static void initMyBatisPlusLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, DeviceCatalog.class);
        TableInfoHelper.initTableInfo(assistant, UserDevice.class);
    }

    @BeforeEach
    void setUp() {
        deviceService = new DeviceServiceImpl(
                deviceCatalogMapper,
                userDeviceMapper,
                healthDataService,
                new ObjectMapper()
        );
    }

    @Test
    @DisplayName("检索兼容目录应支持推荐、其他分组与关键字过滤并标记当前用户已绑定状态")
    void shouldFilterCatalogByCategoryKeywordAndMarkBoundState() {
        DeviceCatalog watchSe = DeviceCatalog.builder()
                .id(2L)
                .category("SMART_WATCH")
                .brand("Apple")
                .modelName("Apple Watch SE")
                .supportedMetricsJson("[\"HEART_RATE\",\"BLOOD_OXYGEN\"]")
                .status("ENABLED")
                .build();
        DeviceCatalog bpU32 = DeviceCatalog.builder()
                .id(6L)
                .category("BLOOD_PRESSURE")
                .brand("欧姆龙")
                .modelName("欧姆龙 U32")
                .supportedMetricsJson("[\"BLOOD_PRESSURE\",\"HEART_RATE\"]")
                .status("ENABLED")
                .build();
        DeviceCatalog glucometer = DeviceCatalog.builder()
                .id(8L)
                .category("GLUCOMETER")
                .brand("鱼跃")
                .modelName("鱼跃 580 血糖仪")
                .supportedMetricsJson("[\"BLOOD_GLUCOSE\"]")
                .status("ENABLED")
                .build();
        DeviceCatalog oximeter = DeviceCatalog.builder()
                .id(9L)
                .category("OXIMETER")
                .brand("鱼跃")
                .modelName("鱼跃 YX306 指夹式血氧仪")
                .supportedMetricsJson("[\"BLOOD_OXYGEN\",\"HEART_RATE\"]")
                .status("ENABLED")
                .build();

        when(deviceCatalogMapper.selectList(any())).thenReturn(List.of(watchSe, bpU32, glucometer, oximeter));
        UserDevice boundWatch = UserDevice.builder()
                .id(51L)
                .userId(101L)
                .catalogId(2L)
                .connectStatus("CONNECTED")
                .build();
        when(userDeviceMapper.selectList(any())).thenReturn(List.of(boundWatch));

        List<DeviceCatalogVO> recommended = deviceService.listCatalog(101L, "RECOMMENDED", "");
        assertThat(recommended).extracting(DeviceCatalogVO::modelName)
                .containsExactly("Apple Watch SE", "欧姆龙 U32");
        assertThat(recommended.get(0).boundByCurrentUser()).isTrue();
        assertThat(recommended.get(0).boundConnectStatus()).isEqualTo("CONNECTED");
        assertThat(recommended.get(1).boundByCurrentUser()).isFalse();

        List<DeviceCatalogVO> others = deviceService.listCatalog(101L, "OTHER", "");
        assertThat(others).extracting(DeviceCatalogVO::modelName)
                .containsExactly("鱼跃 580 血糖仪", "鱼跃 YX306 指夹式血氧仪");

        List<DeviceCatalogVO> byKeyword = deviceService.listCatalog(101L, "RECOMMENDED", "血糖");
        assertThat(byKeyword).extracting(DeviceCatalogVO::modelName)
                .containsExactly("鱼跃 580 血糖仪");
    }

    @Test
    @DisplayName("未获得蓝牙授权时严禁绑定成功，授权通过后可成功落库或真实记录连接失败态")
    void shouldRejectWhenPermissionDeniedAndRecordRealStatusOnBind() {
        assertThatThrownBy(() -> deviceService.bindDevice(
                101L,
                new BindDeviceDTO(6L, null, null, false, false)
        ))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.BAD_REQUEST.getCode()));
        verify(userDeviceMapper, never()).insert(any(UserDevice.class));

        DeviceCatalog bpU32 = DeviceCatalog.builder()
                .id(6L)
                .category("BLOOD_PRESSURE")
                .brand("欧姆龙")
                .modelName("欧姆龙 U32")
                .supportedMetricsJson("[\"BLOOD_PRESSURE\",\"HEART_RATE\"]")
                .status("ENABLED")
                .build();
        when(deviceCatalogMapper.selectById(6L)).thenReturn(bpU32);
        when(userDeviceMapper.selectList(any())).thenReturn(List.of());
        doAnswer(inv -> {
            UserDevice entity = inv.getArgument(0);
            entity.setId(88L);
            return 1;
        }).when(userDeviceMapper).insert(any(UserDevice.class));

        UserDeviceVO connected = deviceService.bindDevice(
                101L,
                new BindDeviceDTO(6L, "客厅血压计", null, true, false)
        );
        assertThat(connected.id()).isEqualTo(88L);
        assertThat(connected.aliasName()).isEqualTo("客厅血压计");
        assertThat(connected.connectStatus()).isEqualTo("CONNECTED");
        assertThat(connected.deviceSn()).startsWith("SIM-BLOO-");

        UserDeviceVO failed = deviceService.bindDevice(
                101L,
                new BindDeviceDTO(6L, null, "MAC-FAIL-01", true, true)
        );
        assertThat(failed.connectStatus()).isEqualTo("FAILED");
    }

    @Test
    @DisplayName("已连接设备同步应写入核心健康指标并透传预警，体重秤仅更新同步时间不报错")
    void shouldSyncCoreMetricsWithWarningsAndSafelyHandleWeightScale() {
        UserDevice bpDevice = UserDevice.builder()
                .id(11L)
                .userId(101L)
                .catalogId(6L)
                .deviceSn("SIM-BLOO-1001")
                .aliasName("欧姆龙 U32")
                .connectStatus("CONNECTED")
                .build();
        DeviceCatalog bpCatalog = DeviceCatalog.builder()
                .id(6L)
                .category("BLOOD_PRESSURE")
                .brand("欧姆龙")
                .modelName("欧姆龙 U32")
                .supportedMetricsJson("[\"BLOOD_PRESSURE\",\"HEART_RATE\"]")
                .status("ENABLED")
                .build();
        when(userDeviceMapper.selectById(11L)).thenReturn(bpDevice);
        when(deviceCatalogMapper.selectById(6L)).thenReturn(bpCatalog);
        when(healthDataService.recordDeviceMetric(eq(101L), eq(11L), any(), eq(MetricSourceType.SIMULATED)))
                .thenReturn(CreateHealthMetricResultVO.builder()
                        .record(HealthMetricRecordVO.builder().id(901L).metricType("BLOOD_PRESSURE").build())
                        .triggeredWarning(HealthWarningVO.builder().id(701L).title("血压偏高关注提示").build())
                        .build())
                .thenReturn(CreateHealthMetricResultVO.builder()
                        .record(HealthMetricRecordVO.builder().id(902L).metricType("HEART_RATE").build())
                        .triggeredWarning(null)
                        .build());

        DeviceSyncResultVO bpResult = deviceService.syncDevice(101L, 11L, new SyncDeviceDTO(true));

        assertThat(bpResult.syncedMetrics()).hasSize(2);
        assertThat(bpResult.triggeredWarnings()).hasSize(1);
        assertThat(bpResult.syncSummary()).contains("2 项模拟指标").contains("1 条健康预警");
        verify(healthDataService, times(2)).recordDeviceMetric(eq(101L), eq(11L), any(), eq(MetricSourceType.SIMULATED));
        verify(userDeviceMapper).updateById(bpDevice);

        // 验证体重秤仅含 WEIGHT 指标时不报错且顺利更新最近同步时间
        UserDevice scaleDevice = UserDevice.builder()
                .id(12L)
                .userId(101L)
                .catalogId(4L)
                .deviceSn("SIM-SCAL-2002")
                .aliasName("小米体重秤 2")
                .connectStatus("CONNECTED")
                .build();
        DeviceCatalog scaleCatalog = DeviceCatalog.builder()
                .id(4L)
                .category("SCALE")
                .brand("小米")
                .modelName("小米体重秤 2")
                .supportedMetricsJson("[\"WEIGHT\"]")
                .status("ENABLED")
                .build();
        when(userDeviceMapper.selectById(12L)).thenReturn(scaleDevice);
        when(deviceCatalogMapper.selectById(4L)).thenReturn(scaleCatalog);

        DeviceSyncResultVO scaleResult = deviceService.syncDevice(101L, 12L, new SyncDeviceDTO(false));
        assertThat(scaleResult.syncedMetrics()).isEmpty();
        assertThat(scaleResult.triggeredWarnings()).isEmpty();
        assertThat(scaleResult.syncSummary()).contains("体重等非预警指标");
    }

    @Test
    @DisplayName("未连接设备禁止同步，重连拒绝授权保持真实状态，删除按选项清理历史数据并防越权")
    void shouldEnforceOwnershipDisconnectAndDeleteHistoryRule() {
        UserDevice disconnectedDevice = UserDevice.builder()
                .id(21L)
                .userId(101L)
                .catalogId(4L)
                .deviceSn("SIM-SCAL-1")
                .aliasName("小米体重秤 2")
                .connectStatus("DISCONNECTED")
                .build();
        when(userDeviceMapper.selectById(21L)).thenReturn(disconnectedDevice);

        assertThatThrownBy(() -> deviceService.syncDevice(101L, 21L, null))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.BAD_REQUEST.getCode()));

        // 拒绝蓝牙授权重连应报错且保持原状态不变
        assertThatThrownBy(() -> deviceService.updateConnection(
                101L,
                21L,
                new UpdateDeviceConnectionDTO("CONNECT", false, false)
        ))
                .isInstanceOf(BusinessException.class);
        assertThat(disconnectedDevice.getConnectStatus()).isEqualTo("DISCONNECTED");

        // 重命名并越权拦截测试
        when(deviceCatalogMapper.selectById(4L)).thenReturn(DeviceCatalog.builder().id(4L).category("SCALE").build());
        UserDeviceVO renamed = deviceService.renameDevice(101L, 21L, new RenameDeviceDTO("卧室体重秤"));
        assertThat(renamed.aliasName()).isEqualTo("卧室体重秤");

        assertThatThrownBy(() -> deviceService.renameDevice(999L, 21L, new RenameDeviceDTO("非法操作")))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));

        // 删除设备：先验证不删除历史数据，再验证勾选同时删除历史数据
        when(userDeviceMapper.deleteById(21L)).thenReturn(1);
        deviceService.deleteDevice(101L, 21L, false);
        verify(healthDataService, never()).deleteDeviceMetrics(101L, 21L);

        deviceService.deleteDevice(101L, 21L, true);
        verify(healthDataService).deleteDeviceMetrics(101L, 21L);
    }

    @Test
    @DisplayName("真实蓝牙同步应以 DEVICE_SYNC 来源入库心率并透传预警，跨端重连应刷新 deviceSn")
    void shouldSyncRealBleHeartRateAndRefreshCrossPlatformDeviceSn() {
        DeviceCatalog band9Pro = DeviceCatalog.builder()
                .id(10L)
                .category("SMART_WATCH")
                .brand("小米")
                .modelName("Xiaomi Smart Band 9 Pro")
                .supportedMetricsJson("[\"HEART_RATE\"]")
                .status("ENABLED")
                .build();
        UserDevice existingBand = UserDevice.builder()
                .id(61L)
                .userId(101L)
                .catalogId(10L)
                .deviceSn("h5-base64-id-01")
                .aliasName("Xiaomi Smart Band 9 Pro")
                .connectStatus("DISCONNECTED")
                .build();
        when(deviceCatalogMapper.selectById(10L)).thenReturn(band9Pro);
        when(userDeviceMapper.selectList(any())).thenReturn(List.of(existingBand));

        // 1、模拟同一用户从 H5 切换到小程序再次绑定同型号：应复用记录并刷新识别码
        UserDeviceVO rebound = deviceService.bindDevice(
                101L,
                new BindDeviceDTO(10L, null, "D0:AE:05:22:ED:0D", true, false)
        );
        assertThat(rebound.id()).isEqualTo(61L);
        assertThat(rebound.deviceSn()).isEqualTo("D0:AE:05:22:ED:0D");
        assertThat(rebound.connectStatus()).isEqualTo("CONNECTED");
        verify(userDeviceMapper, never()).insert(any(UserDevice.class));

        // 2、测试通过 updateConnection 重连时同步刷新识别码
        when(userDeviceMapper.selectById(61L)).thenReturn(existingBand);
        UserDeviceVO reconnected = deviceService.updateConnection(
                101L,
                61L,
                new UpdateDeviceConnectionDTO("CONNECT", true, false, "wx-ios-uuid-999")
        );
        assertThat(reconnected.deviceSn()).isEqualTo("wx-ios-uuid-999");

        // 3、测试真实蓝牙心率同步上报，以 DEVICE_SYNC 落库并透传预警
        when(healthDataService.recordDeviceMetric(eq(101L), eq(61L), any(), eq(MetricSourceType.DEVICE_SYNC)))
                .thenReturn(CreateHealthMetricResultVO.builder()
                        .record(HealthMetricRecordVO.builder().id(991L).metricType("HEART_RATE").build())
                        .triggeredWarning(HealthWarningVO.builder().id(801L).title("静息心率偏高关注").build())
                        .build());

        SyncDeviceDTO realSyncDto = new SyncDeviceDTO(
                false,
                List.of(new SyncMetricItemDTO("HEART_RATE", BigDecimal.valueOf(132), null, "2026-12-02 18:50:00")),
                "DEVICE_SYNC"
        );
        DeviceSyncResultVO syncResult = deviceService.syncDevice(101L, 61L, realSyncDto);

        assertThat(syncResult.syncedMetrics()).hasSize(1);
        assertThat(syncResult.triggeredWarnings()).hasSize(1);
        assertThat(syncResult.syncSummary()).contains("蓝牙实测心率").contains("1 条健康预警");
        verify(healthDataService).recordDeviceMetric(eq(101L), eq(61L), any(), eq(MetricSourceType.DEVICE_SYNC));
    }
}
