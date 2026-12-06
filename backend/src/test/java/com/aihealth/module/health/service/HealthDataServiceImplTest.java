package com.aihealth.module.health.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.cache.HotspotRedisClient;
import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.config.AppProperties;
import com.aihealth.module.health.dto.CreateHealthMetricDTO;
import com.aihealth.module.health.entity.HealthMetricRecord;
import com.aihealth.module.health.entity.HealthWarningRecord;
import com.aihealth.module.health.entity.HealthWarningRule;
import com.aihealth.module.health.mapper.HealthMetricRecordMapper;
import com.aihealth.module.health.mapper.HealthWarningRecordMapper;
import com.aihealth.module.health.mapper.HealthWarningRuleMapper;
import com.aihealth.module.health.service.impl.HealthDataServiceImpl;
import com.aihealth.module.health.vo.CreateHealthMetricResultVO;
import com.aihealth.module.health.vo.HealthTrendVO;
import com.aihealth.module.health.vo.HealthWarningDetailVO;
import com.aihealth.module.health.vo.RealtimeHealthVO;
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
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * 健康数据与预警服务单元测试（覆盖空态、阈值匹配、缺失点不插值及防越权）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@ExtendWith(MockitoExtension.class)
class HealthDataServiceImplTest {

    @Mock
    private HealthMetricRecordMapper metricRecordMapper;
    @Mock
    private HealthWarningRecordMapper warningRecordMapper;
    @Mock
    private HealthWarningRuleMapper warningRuleMapper;
    @Mock
    private ObjectProvider<StringRedisTemplate> redisTemplateProvider;

    private HealthDataServiceImpl healthDataService;

    @BeforeAll
    static void initMyBatisPlusLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, HealthMetricRecord.class);
        TableInfoHelper.initTableInfo(assistant, HealthWarningRecord.class);
        TableInfoHelper.initTableInfo(assistant, HealthWarningRule.class);
    }

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        AppProperties appProperties = new AppProperties();
        appProperties.getCache().setRedisEnabled(false);
        HotspotRedisClient redisClient = new HotspotRedisClient(redisTemplateProvider, appProperties, objectMapper, Runnable::run);
        WarningRuleCache warningRuleCache = new WarningRuleCache(warningRuleMapper, redisClient, appProperties, objectMapper);
        healthDataService = new HealthDataServiceImpl(
                metricRecordMapper,
                warningRecordMapper,
                warningRuleCache
        );
    }

    @Test
    @DisplayName("新用户无测量记录时实时接口应返回空态且不展示虚假预警")
    void shouldReturnEmptyRealtimeAndZeroWarningsWithoutRecords() {
        when(metricRecordMapper.selectList(any())).thenReturn(List.of());
        when(warningRecordMapper.selectCount(any())).thenReturn(0L);

        RealtimeHealthVO realtime = healthDataService.getRealtimeHealth(101L);

        assertThat(realtime.lastSyncAt()).isEmpty();
        assertThat(realtime.unreadWarningCount()).isZero();
        assertThat(realtime.recentRecords()).isEmpty();
        assertThat(realtime.metrics()).hasSize(4);
        assertThat(realtime.metrics()).allSatisfy(m -> {
            assertThat(m.hasData()).isFalse();
            assertThat(m.displayValue()).isEqualTo("--");
        });
    }

    @Test
    @DisplayName("录入异常血压应自动按最高风险规则生成预警，正常值不触发")
    void shouldTriggerHighestRuleWhenBloodPressureExceedsThreshold() {
        HealthWarningRule medRule = HealthWarningRule.builder()
                .id(2L)
                .ruleCode("BP_HIGH_MEDIUM")
                .metricType("BLOOD_PRESSURE")
                .riskLevel("MEDIUM")
                .conditionExpr("{\"primaryGte\":140,\"secondaryGte\":90,\"logic\":\"OR\"}")
                .titleTemplate("血压偏高关注提示")
                .adviceTemplate("建议规律监测并咨询医生。")
                .version("v1.0")
                .status("ENABLED")
                .build();
        HealthWarningRule highRule = HealthWarningRule.builder()
                .id(1L)
                .ruleCode("BP_HIGH_HIGH")
                .metricType("BLOOD_PRESSURE")
                .riskLevel("HIGH")
                .conditionExpr("{\"primaryGte\":160,\"secondaryGte\":100,\"logic\":\"OR\"}")
                .titleTemplate("血压明显升高提示")
                .adviceTemplate("建议静坐休息后复测，必要时及时线下就诊。")
                .version("v1.0")
                .status("ENABLED")
                .build();

        when(warningRuleMapper.selectList(any())).thenReturn(List.of(medRule, highRule));
        doAnswer(inv -> {
            HealthMetricRecord rec = inv.getArgument(0);
            rec.setId(501L);
            return 1;
        }).when(metricRecordMapper).insert(any(HealthMetricRecord.class));
        doAnswer(inv -> {
            HealthWarningRecord w = inv.getArgument(0);
            w.setId(901L);
            return 1;
        }).when(warningRecordMapper).insert(any(HealthWarningRecord.class));

        CreateHealthMetricResultVO result = healthDataService.createMetricRecord(
                101L,
                new CreateHealthMetricDTO("BLOOD_PRESSURE", new BigDecimal("162"), new BigDecimal("96"), null)
        );

        assertThat(result.record().displayValue()).isEqualTo("162/96");
        assertThat(result.triggeredWarning()).isNotNull();
        assertThat(result.triggeredWarning().riskLevel()).isEqualTo("HIGH");
        assertThat(result.triggeredWarning().title()).isEqualTo("血压明显升高提示");
        assertThat(result.triggeredWarning().triggerValue()).isEqualTo("162/96 mmHg");

        // 正常血压不应生成预警
        CreateHealthMetricResultVO normalResult = healthDataService.createMetricRecord(
                101L,
                new CreateHealthMetricDTO("BLOOD_PRESSURE", new BigDecimal("118"), new BigDecimal("76"), null)
        );
        assertThat(normalResult.triggeredWarning()).isNull();
    }

    @Test
    @DisplayName("录入血压时收缩压不大于舒张压应抛出参数校验异常")
    void shouldRejectInvalidBloodPressureOrder() {
        assertThatThrownBy(() -> healthDataService.createMetricRecord(
                101L,
                new CreateHealthMetricDTO("BLOOD_PRESSURE", new BigDecimal("85"), new BigDecimal("90"), null)
        ))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("收缩压必须大于舒张压");

        verify(metricRecordMapper, never()).insert(any(HealthMetricRecord.class));
    }

    @Test
    @DisplayName("趋势图查询缺失日期应保留 null 值绝不伪造插值")
    void shouldKeepNullForMissingDaysInTrend() {
        LocalDateTime now = LocalDateTime.now();
        HealthMetricRecord todayBp = HealthMetricRecord.builder()
                .id(1L)
                .userId(101L)
                .metricType("BLOOD_PRESSURE")
                .valuePrimary(new BigDecimal("140"))
                .valueSecondary(new BigDecimal("90"))
                .unit("mmHg")
                .sourceType("MANUAL")
                .measuredAt(now)
                .syncedAt(now)
                .build();
        when(metricRecordMapper.selectList(any())).thenReturn(List.of(todayBp));

        HealthTrendVO trend = healthDataService.getTrend(101L, "BLOOD_PRESSURE", 7);

        assertThat(trend.hasAnyData()).isTrue();
        assertThat(trend.categories()).hasSize(7);
        assertThat(trend.series()).hasSize(2);
        assertThat(trend.series().get(0).values().subList(0, 6)).containsOnlyNulls();
        assertThat(trend.series().get(0).values().get(6)).isEqualByComparingTo("140");
    }

    @Test
    @DisplayName("查看本人未读预警应自动标为已读，查看他人预警应拦截 40300")
    void shouldMarkReadOnOwnerViewAndRejectForeignWarning() {
        LocalDateTime now = LocalDateTime.now();
        HealthWarningRecord ownUnread = HealthWarningRecord.builder()
                .id(301L)
                .userId(101L)
                .ruleId(2L)
                .metricRecordId(501L)
                .metricType("BLOOD_PRESSURE")
                .riskLevel("MEDIUM")
                .title("血压偏高关注提示")
                .detailText("建议规律监测。")
                .triggerValue("146/94 mmHg")
                .readStatus("UNREAD")
                .triggeredAt(now)
                .build();
        when(warningRecordMapper.selectById(301L)).thenReturn(ownUnread);
        when(warningRuleMapper.selectList(any())).thenReturn(List.of(
                HealthWarningRule.builder().id(2L).version("v1.2").status("ENABLED").metricType("BLOOD_PRESSURE").build()
        ));
        when(metricRecordMapper.selectList(any())).thenReturn(List.of());

        HealthWarningDetailVO detail = healthDataService.getWarningDetail(101L, 301L);

        assertThat(detail.ruleVersion()).isEqualTo("v1.2");

        assertThat(detail.warning().readStatus()).isEqualTo("READ");
        assertThat(detail.disclaimer()).contains("不能替代");
        verify(warningRecordMapper).update(isNull(), any());

        // 越权查看他人记录应抛 FORBIDDEN
        HealthWarningRecord otherUserWarning = HealthWarningRecord.builder().id(302L).userId(202L).build();
        when(warningRecordMapper.selectById(302L)).thenReturn(otherUserWarning);

        assertThatThrownBy(() -> healthDataService.getWarningDetail(101L, 302L))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));
    }

    @Test
    @DisplayName("按设备删除本人历史测量记录时应校验非空并执行清理")
    void shouldDeleteMetricsByDeviceForOwnerOnly() {
        when(metricRecordMapper.delete(any())).thenReturn(3);

        int removed = healthDataService.deleteDeviceMetrics(101L, 88L);
        int ignored = healthDataService.deleteDeviceMetrics(101L, null);

        assertThat(removed).isEqualTo(3);
        assertThat(ignored).isZero();
        verify(metricRecordMapper).delete(any());
    }
}
