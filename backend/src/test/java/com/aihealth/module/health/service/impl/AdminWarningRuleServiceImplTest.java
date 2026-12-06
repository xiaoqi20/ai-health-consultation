package com.aihealth.module.health.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.cache.HotspotRedisClient;
import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.config.AppProperties;
import com.aihealth.module.health.dto.CreateWarningRuleDTO;
import com.aihealth.module.health.dto.UpdateWarningRuleDTO;
import com.aihealth.module.health.dto.WarningConditionExprDTO;
import com.aihealth.module.health.entity.HealthWarningRule;
import com.aihealth.module.health.mapper.HealthWarningRuleMapper;
import com.aihealth.module.health.service.WarningRuleCache;
import com.aihealth.module.health.vo.HealthWarningRuleVO;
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
 * 管理端健康预警规则服务单元测试（覆盖分页检索、编码查重、阈值合法性校验与启停管理）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class AdminWarningRuleServiceImplTest {

    @Mock
    private HealthWarningRuleMapper warningRuleMapper;
    @Mock
    private ObjectProvider<StringRedisTemplate> redisTemplateProvider;

    private WarningRuleCache warningRuleCache;
    private AdminWarningRuleServiceImpl adminWarningRuleService;

    /**
     * 初始化 MyBatis-Plus Lambda 缓存
     *
     * @author xiaoqi
     * @date 2026-12-06
     */
    @BeforeAll
    static void initMyBatisPlusLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, HealthWarningRule.class);
    }

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        AppProperties appProperties = new AppProperties();
        appProperties.getCache().setRedisEnabled(false);
        HotspotRedisClient redisClient = new HotspotRedisClient(redisTemplateProvider, appProperties, objectMapper, Runnable::run);
        warningRuleCache = new WarningRuleCache(warningRuleMapper, redisClient, appProperties, objectMapper);
        adminWarningRuleService = new AdminWarningRuleServiceImpl(warningRuleMapper, warningRuleCache, objectMapper);
    }

    @Test
    @DisplayName("分页查询应通过缓存正确反序列化阈值条件 JSON 并返回标准分页结果")
    void shouldPageRulesAndDeserializeConditionExpr() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 6, 9, 0, 0);
        HealthWarningRule entity = HealthWarningRule.builder()
                .id(1L)
                .ruleCode("BP_HIGH_HIGH")
                .metricType("BLOOD_PRESSURE")
                .riskLevel("HIGH")
                .conditionExpr("{\"primaryGte\":160,\"secondaryGte\":100,\"logic\":\"OR\"}")
                .titleTemplate("血压明显升高提示")
                .adviceTemplate("请静坐休息 10 分钟后复测，必要时及时就医。")
                .version("v1.0")
                .status("ENABLED")
                .reviewedBy(1L)
                .effectiveAt(now)
                .createdAt(now)
                .updatedAt(now)
                .build();

        when(warningRuleMapper.selectList(any())).thenReturn(List.of(entity));

        PageVO<HealthWarningRuleVO> result = adminWarningRuleService.pageRules(
                "血压", "BLOOD_PRESSURE", "HIGH", "ENABLED", 1, 10
        );
        // 二次翻页或条件查询应直接命中本地 L1 快照，不再重复查询数据库
        adminWarningRuleService.pageRules("血压", "BLOOD_PRESSURE", "HIGH", "ENABLED", 1, 10);

        verify(warningRuleMapper).selectList(any());
        assertThat(result.total()).isEqualTo(1L);
        assertThat(result.list()).hasSize(1);
        HealthWarningRuleVO vo = result.list().get(0);
        assertThat(vo.ruleCode()).isEqualTo("BP_HIGH_HIGH");
        assertThat(vo.conditionExpr().getPrimaryGte()).isEqualByComparingTo("160");
        assertThat(vo.conditionExpr().getSecondaryGte()).isEqualByComparingTo("100");
        assertThat(vo.conditionExpr().getLogic()).isEqualTo("OR");
    }

    @Test
    @DisplayName("新增预警规则应自动大写编码、补齐生效时间并入库")
    void shouldCreateRuleWithNormalizedCodeAndEffectiveAt() {
        when(warningRuleMapper.selectCount(any())).thenReturn(0L);
        doAnswer(invocation -> {
            HealthWarningRule inserted = invocation.getArgument(0);
            inserted.setId(10L);
            return 1;
        }).when(warningRuleMapper).insert(any(HealthWarningRule.class));

        WarningConditionExprDTO expr = new WarningConditionExprDTO();
        expr.setPrimaryGte(new BigDecimal("150"));
        expr.setSecondaryGte(new BigDecimal("95"));
        expr.setLogic("or");

        CreateWarningRuleDTO dto = new CreateWarningRuleDTO();
        dto.setRuleCode(" bp_custom_warn ");
        dto.setMetricType("BLOOD_PRESSURE");
        dto.setRiskLevel("MEDIUM");
        dto.setConditionExpr(expr);
        dto.setTitleTemplate("血压偏高提醒");
        dto.setAdviceTemplate("建议静坐休息后复测，如持续偏高请咨询医生。");
        dto.setVersion("v1.1");
        dto.setStatus("ENABLED");

        HealthWarningRuleVO created = adminWarningRuleService.createRule(2L, dto);

        assertThat(created.id()).isEqualTo(10L);
        assertThat(created.ruleCode()).isEqualTo("BP_CUSTOM_WARN");
        assertThat(created.conditionExpr().getLogic()).isEqualTo("OR");
        assertThat(created.reviewedBy()).isEqualTo(2L);
        assertThat(created.effectiveAt()).isNotBlank();
        verify(warningRuleMapper).insert(any(HealthWarningRule.class));
    }

    @Test
    @DisplayName("规则编码重复时应拒绝新增并抛出参数异常")
    void shouldRejectDuplicateRuleCode() {
        when(warningRuleMapper.selectCount(any())).thenReturn(1L);

        CreateWarningRuleDTO dto = new CreateWarningRuleDTO();
        dto.setRuleCode("BP_HIGH_HIGH");
        dto.setMetricType("BLOOD_PRESSURE");
        dto.setRiskLevel("HIGH");
        WarningConditionExprDTO expr = new WarningConditionExprDTO();
        expr.setPrimaryGte(new BigDecimal("160"));
        dto.setConditionExpr(expr);
        dto.setTitleTemplate("血压升高提示");
        dto.setAdviceTemplate("请静坐后复测。");

        assertThatThrownBy(() -> adminWarningRuleService.createRule(1L, dto))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("规则编码已存在");
        verify(warningRuleMapper, never()).insert(any(HealthWarningRule.class));
    }

    @Test
    @DisplayName("单值指标携带副指标阈值条件时应校验拦截")
    void shouldRejectSecondaryConditionOnSingleValueMetric() {
        when(warningRuleMapper.selectCount(any())).thenReturn(0L);

        WarningConditionExprDTO expr = new WarningConditionExprDTO();
        expr.setPrimaryGt(new BigDecimal("100"));
        expr.setSecondaryGte(new BigDecimal("60"));

        CreateWarningRuleDTO dto = new CreateWarningRuleDTO();
        dto.setRuleCode("HR_INVALID_RULE");
        dto.setMetricType("HEART_RATE");
        dto.setRiskLevel("MEDIUM");
        dto.setConditionExpr(expr);
        dto.setTitleTemplate("心率规则");
        dto.setAdviceTemplate("仅供参考。");

        assertThatThrownBy(() -> adminWarningRuleService.createRule(1L, dto))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不支持配置副指标触发条件");
    }

    @Test
    @DisplayName("主指标阈值超出合理生理区间时应校验拒绝")
    void shouldRejectOutOfRangePrimaryThreshold() {
        when(warningRuleMapper.selectCount(any())).thenReturn(0L);

        WarningConditionExprDTO expr = new WarningConditionExprDTO();
        expr.setPrimaryGte(new BigDecimal("500"));

        CreateWarningRuleDTO dto = new CreateWarningRuleDTO();
        dto.setRuleCode("BP_OUT_RANGE");
        dto.setMetricType("BLOOD_PRESSURE");
        dto.setRiskLevel("HIGH");
        dto.setConditionExpr(expr);
        dto.setTitleTemplate("异常高压");
        dto.setAdviceTemplate("仅供参考。");

        assertThatThrownBy(() -> adminWarningRuleService.createRule(1L, dto))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不能高于 260");
    }

    @Test
    @DisplayName("编辑规则与切换启停状态应更新内容及首次生效时间")
    void shouldUpdateRuleAndToggleStatus() {
        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 1, 8, 0, 0);
        HealthWarningRule existing = HealthWarningRule.builder()
                .id(5L)
                .ruleCode("BG_HIGH_MEDIUM")
                .metricType("BLOOD_GLUCOSE")
                .riskLevel("MEDIUM")
                .conditionExpr("{\"primaryGte\":7.0}")
                .titleTemplate("血糖偏高提示")
                .adviceTemplate("原建议文案")
                .version("v1.0")
                .status("DISABLED")
                .reviewedBy(1L)
                .effectiveAt(null)
                .createdAt(createdAt)
                .updatedAt(createdAt)
                .build();
        when(warningRuleMapper.selectById(5L)).thenReturn(existing);

        WarningConditionExprDTO updatedExpr = new WarningConditionExprDTO();
        updatedExpr.setPrimaryGte(new BigDecimal("7.8"));

        UpdateWarningRuleDTO updateDto = new UpdateWarningRuleDTO();
        updateDto.setMetricType("BLOOD_GLUCOSE");
        updateDto.setRiskLevel("HIGH");
        updateDto.setConditionExpr(updatedExpr);
        updateDto.setTitleTemplate("血糖明显偏高关注");
        updateDto.setAdviceTemplate("建议持续监测并结合餐前餐后情况线下咨询医生。");
        updateDto.setVersion("v1.2");
        updateDto.setStatus("DISABLED");

        HealthWarningRuleVO updated = adminWarningRuleService.updateRule(3L, 5L, updateDto);
        assertThat(updated.riskLevel()).isEqualTo("HIGH");
        assertThat(updated.conditionExpr().getPrimaryGte()).isEqualByComparingTo("7.8");
        assertThat(updated.effectiveAt()).isNull();

        HealthWarningRuleVO enabled = adminWarningRuleService.updateStatus(3L, 5L, "ENABLED");
        assertThat(enabled.status()).isEqualTo("ENABLED");
        assertThat(enabled.effectiveAt()).isNotBlank();
    }

    @Test
    @DisplayName("编辑不存在的规则应抛出 BAD_REQUEST 业务异常")
    void shouldThrowBadRequestWhenRuleMissing() {
        when(warningRuleMapper.selectById(999L)).thenReturn(null);

        assertThatThrownBy(() -> adminWarningRuleService.updateStatus(1L, 999L, "ENABLED"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getCode())
                .isEqualTo(ErrorCode.BAD_REQUEST.getCode());
    }
}
