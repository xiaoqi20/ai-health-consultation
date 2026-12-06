package com.aihealth.module.health.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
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
import java.time.Duration;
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
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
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
    private HotspotRedisClient redisClient;
    private ObjectMapper objectMapper;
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
        objectMapper = new ObjectMapper();
        AppProperties appProperties = new AppProperties();
        appProperties.getCache().setRedisEnabled(false);
        redisClient = new HotspotRedisClient(redisTemplateProvider, appProperties, objectMapper, Runnable::run);
        warningRuleCache = new WarningRuleCache(warningRuleMapper, redisClient, appProperties, objectMapper);
        adminWarningRuleService = new AdminWarningRuleServiceImpl(
                warningRuleMapper, warningRuleCache, redisClient, objectMapper
        );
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
        verify(warningRuleMapper, never()).selectCount(any());
    }

    @Test
    @DisplayName("主指标阈值超出合理生理区间时应校验拒绝")
    void shouldRejectOutOfRangePrimaryThreshold() {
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
        verify(warningRuleMapper, never()).selectCount(any());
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

    @Test
    @DisplayName("并发插入触发唯一索引冲突时应转为 BAD_REQUEST 业务异常")
    void shouldConvertDuplicateKeyExceptionToBadRequestOnConcurrentInsert() {
        when(warningRuleMapper.selectCount(any())).thenReturn(0L);
        when(warningRuleMapper.insert(any(HealthWarningRule.class)))
                .thenThrow(new DuplicateKeyException("Duplicate entry 'BP_DUP_RACE'"));

        CreateWarningRuleDTO dto = validRuleDto("bp_dup_race");

        assertThatThrownBy(() -> adminWarningRuleService.createRule(1L, dto))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException bizEx = (BusinessException) ex;
                    assertThat(bizEx.getCode()).isEqualTo(ErrorCode.BAD_REQUEST.getCode());
                    assertThat(bizEx.getMessage()).contains("规则编码已存在：BP_DUP_RACE");
                });
    }

    @Test
    @DisplayName("Redis 编码级创建锁已被占用时应直接拒绝，不查库也不释放他人锁")
    @SuppressWarnings("unchecked")
    void shouldRejectImmediatelyWhenRedisCreateLockOccupied() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redisTemplateProvider.getIfAvailable()).thenReturn(redisTemplate);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(eq("aihealth:lock:warning-rule:create:BP_LOCKED"), anyString(), any(Duration.class)))
                .thenReturn(Boolean.FALSE);

        AdminWarningRuleServiceImpl redisProtectedService = buildServiceWithRedisEnabled();
        CreateWarningRuleDTO dto = validRuleDto("bp_locked");

        assertThatThrownBy(() -> redisProtectedService.createRule(1L, dto))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException bizEx = (BusinessException) ex;
                    assertThat(bizEx.getCode()).isEqualTo(ErrorCode.BAD_REQUEST.getCode());
                    assertThat(bizEx.getMessage()).contains("规则编码已存在或正在创建中：BP_LOCKED");
                });
        verify(warningRuleMapper, never()).selectCount(any());
        verify(warningRuleMapper, never()).insert(any(HealthWarningRule.class));
        verify(redisTemplate, never()).execute(any(RedisScript.class), anyList(), any());
    }

    @Test
    @DisplayName("Redis 抢锁成功且落库完成后应通过 Lua 脚本安全释放互斥锁")
    @SuppressWarnings("unchecked")
    void shouldAcquireAndReleaseRedisLockWhenCreateRuleSucceeds() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redisTemplateProvider.getIfAvailable()).thenReturn(redisTemplate);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(eq("aihealth:lock:warning-rule:create:BP_LOCK_OK"), anyString(), any(Duration.class)))
                .thenReturn(Boolean.TRUE);
        when(warningRuleMapper.selectCount(any())).thenReturn(0L);
        doAnswer(invocation -> {
            HealthWarningRule inserted = invocation.getArgument(0);
            inserted.setId(88L);
            return 1;
        }).when(warningRuleMapper).insert(any(HealthWarningRule.class));

        AdminWarningRuleServiceImpl redisProtectedService = buildServiceWithRedisEnabled();
        HealthWarningRuleVO created = redisProtectedService.createRule(2L, validRuleDto("bp_lock_ok"));

        assertThat(created.id()).isEqualTo(88L);
        assertThat(created.ruleCode()).isEqualTo("BP_LOCK_OK");
        verify(redisTemplate).execute(any(RedisScript.class), eq(List.of("aihealth:lock:warning-rule:create:BP_LOCK_OK")), any());
    }

    @Test
    @DisplayName("Redis 加锁异常时应降级放行，并由数据库唯一索引异常兜底转为 BAD_REQUEST")
    @SuppressWarnings("unchecked")
    void shouldDegradeToDatabaseWhenRedisLockThrowsException() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redisTemplateProvider.getIfAvailable()).thenReturn(redisTemplate);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenThrow(new RuntimeException("redis timeout"));
        when(warningRuleMapper.selectCount(any())).thenReturn(0L);
        when(warningRuleMapper.insert(any(HealthWarningRule.class)))
                .thenThrow(new DuplicateKeyException("Duplicate entry"));

        AdminWarningRuleServiceImpl redisProtectedService = buildServiceWithRedisEnabled();
        CreateWarningRuleDTO dto = validRuleDto("bp_redis_down");

        assertThatThrownBy(() -> redisProtectedService.createRule(1L, dto))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException bizEx = (BusinessException) ex;
                    assertThat(bizEx.getCode()).isEqualTo(ErrorCode.BAD_REQUEST.getCode());
                    assertThat(bizEx.getMessage()).contains("规则编码已存在：BP_REDIS_DOWN");
                });
        verify(redisTemplate, never()).execute(any(RedisScript.class), anyList(), any());
    }

    private AdminWarningRuleServiceImpl buildServiceWithRedisEnabled() {
        AppProperties enabledProps = new AppProperties();
        enabledProps.getCache().setRedisEnabled(true);
        HotspotRedisClient enabledRedisClient = new HotspotRedisClient(
                redisTemplateProvider, enabledProps, objectMapper, Runnable::run
        );
        WarningRuleCache enabledCache = new WarningRuleCache(
                warningRuleMapper, enabledRedisClient, enabledProps, objectMapper
        );
        return new AdminWarningRuleServiceImpl(warningRuleMapper, enabledCache, enabledRedisClient, objectMapper);
    }

    private CreateWarningRuleDTO validRuleDto(String ruleCode) {
        WarningConditionExprDTO expr = new WarningConditionExprDTO();
        expr.setPrimaryGte(new BigDecimal("160"));
        CreateWarningRuleDTO dto = new CreateWarningRuleDTO();
        dto.setRuleCode(ruleCode);
        dto.setMetricType("BLOOD_PRESSURE");
        dto.setRiskLevel("HIGH");
        dto.setConditionExpr(expr);
        dto.setTitleTemplate("血压升高提示");
        dto.setAdviceTemplate("请静坐后复测。");
        return dto;
    }
}
