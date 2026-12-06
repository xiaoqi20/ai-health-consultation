package com.aihealth.module.health.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.cache.HotspotRedisClient;
import com.aihealth.common.result.PageVO;
import com.aihealth.config.AppProperties;
import com.aihealth.module.health.dto.WarningConditionExprDTO;
import com.aihealth.module.health.entity.HealthWarningRule;
import com.aihealth.module.health.enums.HealthMetricType;
import com.aihealth.module.health.mapper.HealthWarningRuleMapper;
import com.aihealth.module.health.vo.HealthWarningRuleVO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.databind.ObjectMapper;

/**
 * 健康预警规则两级缓存专项单元测试（覆盖 L1/L2 命中、Redis 降级、写后失效、防穿透、内存分页与条件匹配）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class WarningRuleCacheTest {

    @Mock
    private HealthWarningRuleMapper warningRuleMapper;
    @Mock
    private ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private ObjectMapper objectMapper;
    private AppProperties appProperties;
    private MutableClock clock;
    private WarningRuleCache warningRuleCache;

    @BeforeAll
    static void initMyBatisPlusLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, HealthWarningRule.class);
    }

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        appProperties = new AppProperties();
        appProperties.getCache().setRedisEnabled(true);
        appProperties.getCache().setL1TtlSeconds(180L);
        appProperties.getCache().setL2TtlSeconds(1800L);
        appProperties.getCache().setL2TtlJitterSeconds(0L);
        clock = new MutableClock(Instant.parse("2026-12-06T01:00:00Z"));

        lenient().when(redisTemplateProvider.getIfAvailable()).thenReturn(stringRedisTemplate);
        lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);

        HotspotRedisClient redisClient = new HotspotRedisClient(redisTemplateProvider, appProperties, objectMapper, Runnable::run);
        warningRuleCache = new WarningRuleCache(warningRuleMapper, redisClient, appProperties, objectMapper, clock);
    }

    @Test
    @DisplayName("首次未命中回源 MySQL 并写入 Redis，L1 有效期内零 Redis 与零 DB 访问")
    void shouldLoadOnceIntoL1AndL2AndServeFromL1() {
        List<HealthWarningRule> rules = List.of(
                buildRule(1L, "BP_HIGH_MEDIUM", "BLOOD_PRESSURE", "MEDIUM",
                        "{\"primaryGte\":140,\"secondaryGte\":90,\"logic\":\"OR\"}", "ENABLED",
                        LocalDateTime.of(2026, 12, 5, 10, 0)),
                buildRule(2L, "BP_HIGH_HIGH", "BLOOD_PRESSURE", "HIGH",
                        "{\"primaryGte\":160,\"secondaryGte\":100,\"logic\":\"OR\"}", "ENABLED",
                        LocalDateTime.of(2026, 12, 6, 10, 0))
        );
        when(valueOperations.get(WarningRuleCache.REDIS_KEY)).thenReturn(null);
        when(warningRuleMapper.selectList(any())).thenReturn(rules);

        List<WarningRuleCache.CompiledWarningRule> first =
                warningRuleCache.getEnabledRulesByMetric(HealthMetricType.BLOOD_PRESSURE);
        List<WarningRuleCache.CompiledWarningRule> second =
                warningRuleCache.getEnabledRulesByMetric(HealthMetricType.BLOOD_PRESSURE);

        // 应按风险等级 HIGH > MEDIUM 预排好序
        assertThat(first).hasSize(2);
        assertThat(first.get(0).ruleCode()).isEqualTo("BP_HIGH_HIGH");
        assertThat(first.get(1).ruleCode()).isEqualTo("BP_HIGH_MEDIUM");
        assertThat(second).hasSize(2);

        verify(warningRuleMapper, times(1)).selectList(any());
        verify(valueOperations, times(1)).get(WarningRuleCache.REDIS_KEY);
        verify(valueOperations, times(1)).set(
                eq(WarningRuleCache.REDIS_KEY), anyString(), eq(Duration.ofSeconds(1800L)));
    }

    @Test
    @DisplayName("L1 过期后应优先命中 L2 Redis 而不回源 MySQL")
    void shouldReadFromL2RedisAfterL1Expires() throws Exception {
        HealthWarningRule rule = buildRule(
                10L, "HR_HIGH_MEDIUM", "HEART_RATE", "MEDIUM",
                "{\"primaryGt\":100}", "ENABLED", LocalDateTime.of(2026, 12, 6, 8, 0));
        String cachedJson = objectMapper.writeValueAsString(List.of(rule));

        when(valueOperations.get(WarningRuleCache.REDIS_KEY))
                .thenReturn(null)
                .thenReturn(cachedJson);
        when(warningRuleMapper.selectList(any())).thenReturn(List.of(rule));

        // 首次加载（写 L1 + L2）
        assertThat(warningRuleCache.getEnabledRulesByMetric(HealthMetricType.HEART_RATE)).hasSize(1);
        // 推进时钟越过 L1 TTL（180s）
        clock.advanceSeconds(181L);
        assertThat(warningRuleCache.getEnabledRulesByMetric(HealthMetricType.HEART_RATE)).hasSize(1);

        // 第二次应命中 L2 Redis，MySQL 全程只查 1 次
        verify(valueOperations, times(2)).get(WarningRuleCache.REDIS_KEY);
        verify(warningRuleMapper, times(1)).selectList(any());
    }

    @Test
    @DisplayName("Redis 读写与删除异常时应无感自动降级回源 MySQL 且不抛出异常")
    void shouldFallbackToDbWhenRedisUnavailable() {
        HealthWarningRule rule = buildRule(
                3L, "SPO2_LOW_HIGH", "BLOOD_OXYGEN", "HIGH",
                "{\"primaryLt\":94}", "ENABLED", LocalDateTime.of(2026, 12, 6, 9, 0));
        when(valueOperations.get(WarningRuleCache.REDIS_KEY)).thenThrow(new QueryTimeoutException("Redis timeout"));
        when(stringRedisTemplate.delete(WarningRuleCache.REDIS_KEY)).thenThrow(new QueryTimeoutException("Redis timeout"));
        when(warningRuleMapper.selectList(any())).thenReturn(List.of(rule));

        List<WarningRuleCache.CompiledWarningRule> loaded =
                warningRuleCache.getEnabledRulesByMetric(HealthMetricType.BLOOD_OXYGEN);
        assertThat(loaded).hasSize(1);
        assertThat(loaded.get(0).condition().matches(new BigDecimal("92"), null)).isTrue();

        // 写后失效在 Redis 宕机时同样安全执行并清空 L1
        warningRuleCache.evict();
        assertThat(warningRuleCache.getEnabledRulesByMetric(HealthMetricType.BLOOD_OXYGEN)).hasSize(1);
        verify(warningRuleMapper, times(2)).selectList(any());
    }

    @Test
    @DisplayName("数据库空表时应缓存空列表防止缓存穿透")
    void shouldCacheEmptyListToPreventPenetration() {
        when(valueOperations.get(WarningRuleCache.REDIS_KEY)).thenReturn(null);
        when(warningRuleMapper.selectList(any())).thenReturn(List.of());

        assertThat(warningRuleCache.getEnabledRulesByMetric(HealthMetricType.BLOOD_GLUCOSE)).isEmpty();
        assertThat(warningRuleCache.getEnabledRulesByMetric(HealthMetricType.BLOOD_GLUCOSE)).isEmpty();

        verify(warningRuleMapper, times(1)).selectList(any());
        verify(valueOperations, times(1)).set(eq(WarningRuleCache.REDIS_KEY), eq("[]"), any(Duration.class));
    }

    @Test
    @DisplayName("写后 evict 应删除 L2 Key、清空本机 L1 并向集群频道广播失效事件")
    void shouldDeleteRedisEvictL1AndBroadcastOnEvict() {
        HealthWarningRule oldRule = buildRule(
                1L, "BG_OLD", "BLOOD_GLUCOSE", "MEDIUM",
                "{\"primaryGte\":7.0}", "ENABLED", LocalDateTime.of(2026, 12, 5, 8, 0));
        HealthWarningRule newRule = buildRule(
                1L, "BG_NEW", "BLOOD_GLUCOSE", "HIGH",
                "{\"primaryGte\":7.8}", "ENABLED", LocalDateTime.of(2026, 12, 6, 8, 0));

        when(valueOperations.get(WarningRuleCache.REDIS_KEY)).thenReturn(null);
        when(warningRuleMapper.selectList(any()))
                .thenReturn(List.of(oldRule))
                .thenReturn(List.of(newRule));

        assertThat(warningRuleCache.getEnabledRulesByMetric(HealthMetricType.BLOOD_GLUCOSE).get(0).ruleCode())
                .isEqualTo("BG_OLD");

        warningRuleCache.evict();

        verify(stringRedisTemplate).delete(WarningRuleCache.REDIS_KEY);
        verify(stringRedisTemplate).convertAndSend(
                eq(appProperties.getCache().getEvictChannel()),
                org.mockito.ArgumentMatchers.endsWith(":" + WarningRuleCache.CACHE_NAME));
        assertThat(warningRuleCache.getEnabledRulesByMetric(HealthMetricType.BLOOD_GLUCOSE).get(0).ruleCode())
                .isEqualTo("BG_NEW");
    }

    @Test
    @DisplayName("内存筛选分页应支持大小写不敏感关键词、多枚举筛选、安全越界翻页与副本防污染")
    void shouldFilterPageInMemoryAndIsolateConditionDto() {
        List<HealthWarningRule> rules = List.of(
                buildRule(1L, "bp_low", "BLOOD_PRESSURE", "LOW",
                        "{\"primaryLte\":90,\"secondaryLte\":60,\"logic\":\"AND\"}", "DISABLED",
                        LocalDateTime.of(2026, 12, 4, 8, 0)),
                buildRule(2L, "BP_MEDIUM", "BLOOD_PRESSURE", "MEDIUM",
                        "{\"primaryGte\":140}", "ENABLED",
                        LocalDateTime.of(2026, 12, 5, 8, 0)),
                buildRule(3L, "BP_HIGH", "BLOOD_PRESSURE", "HIGH",
                        "{\"primaryGte\":160,\"secondaryGte\":100,\"logic\":\"OR\"}", "ENABLED",
                        LocalDateTime.of(2026, 12, 6, 8, 0))
        );
        when(valueOperations.get(WarningRuleCache.REDIS_KEY)).thenReturn(null);
        when(warningRuleMapper.selectList(any())).thenReturn(rules);

        // 大小写不敏感匹配 + 翻页
        PageVO<HealthWarningRuleVO> page1 = warningRuleCache.pageRules(
                "bp_", "BLOOD_PRESSURE", null, "ENABLED", 1, 1);
        assertThat(page1.total()).isEqualTo(2L);
        assertThat(page1.list()).hasSize(1);
        assertThat(page1.list().get(0).ruleCode()).isEqualTo("BP_HIGH");

        // 越界页码应安全返回空列表且保留总数
        PageVO<HealthWarningRuleVO> page3 = warningRuleCache.pageRules(
                "bp_", "BLOOD_PRESSURE", null, "ENABLED", 3, 1);
        assertThat(page3.total()).isEqualTo(2L);
        assertThat(page3.list()).isEmpty();

        // 修改返回 VO 的条件 DTO 不应污染缓存内快照
        WarningConditionExprDTO leakedDto = page1.list().get(0).conditionExpr();
        leakedDto.setPrimaryGte(new BigDecimal("999"));
        PageVO<HealthWarningRuleVO> page1Again = warningRuleCache.pageRules(
                "bp_", "BLOOD_PRESSURE", null, "ENABLED", 1, 1);
        assertThat(page1Again.list().get(0).conditionExpr().getPrimaryGte())
                .isEqualByComparingTo("160");

        // 校验 AND 逻辑
        ParsedWarningCondition andCond = ParsedWarningCondition.fromJson(
                "{\"primaryLte\":90,\"secondaryLte\":60,\"logic\":\"AND\"}", objectMapper);
        assertThat(andCond.matches(new BigDecimal("88"), new BigDecimal("58"))).isTrue();
        assertThat(andCond.matches(new BigDecimal("88"), new BigDecimal("70"))).isFalse();
    }

    private HealthWarningRule buildRule(
            Long id,
            String ruleCode,
            String metricType,
            String riskLevel,
            String conditionExpr,
            String status,
            LocalDateTime updatedAt
    ) {
        return HealthWarningRule.builder()
                .id(id)
                .ruleCode(ruleCode)
                .metricType(metricType)
                .riskLevel(riskLevel)
                .conditionExpr(conditionExpr)
                .titleTemplate(ruleCode + " 标题")
                .adviceTemplate(ruleCode + " 建议")
                .version("v1.0")
                .status(status)
                .reviewedBy(1L)
                .effectiveAt(updatedAt)
                .createdAt(updatedAt)
                .updatedAt(updatedAt)
                .build();
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> current;

        private MutableClock(Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        private void advanceSeconds(long seconds) {
            current.updateAndGet(t -> t.plusSeconds(seconds));
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("Asia/Shanghai");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }
}
