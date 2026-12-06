package com.aihealth.module.consult.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.cache.HotspotRedisClient;
import com.aihealth.common.result.PageVO;
import com.aihealth.config.AppProperties;
import com.aihealth.module.consult.entity.DailyHealthTip;
import com.aihealth.module.consult.mapper.DailyHealthTipMapper;
import com.aihealth.module.consult.vo.AdminDailyTipVO;
import com.aihealth.module.consult.vo.DailyTipVO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
 * 每日小常识与推荐提问两级缓存专项单元测试（覆盖 L1/L2 命中、跨天切换、NULL 排序、6 条截断与降级）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class DailyHealthTipCacheTest {

    @Mock
    private DailyHealthTipMapper dailyHealthTipMapper;
    @Mock
    private ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private ObjectMapper objectMapper;
    private AppProperties appProperties;
    private MutableClock clock;
    private DailyHealthTipCache dailyHealthTipCache;

    @BeforeAll
    static void initMyBatisPlusLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, DailyHealthTip.class);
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
        dailyHealthTipCache = new DailyHealthTipCache(dailyHealthTipMapper, redisClient, appProperties, objectMapper, clock);
    }

    @Test
    @DisplayName("今日小常识应优先按展示日期倒序且空日期排末尾，并支持跨零点自动切换")
    void shouldSwitchDailyTipAcrossMidnightAndKeepNullDateLast() {
        List<DailyHealthTip> rows = List.of(
                buildTip(1L, "DAILY_TIP", "兜底无日期常识", "内容1", "", null, 1, "ENABLED"),
                buildTip(2L, "DAILY_TIP", "昨日小常识", "内容2", "科普库", LocalDate.of(2026, 12, 5), 2, "ENABLED"),
                buildTip(3L, "DAILY_TIP", "今日小常识", "内容3", "指南", LocalDate.of(2026, 12, 6), 3, "ENABLED"),
                buildTip(4L, "DAILY_TIP", "明日预告常识", "内容4", "指南", LocalDate.of(2026, 12, 7), 4, "ENABLED"),
                buildTip(5L, "DAILY_TIP", "已停用未来常识", "内容5", "指南", LocalDate.of(2026, 12, 6), 0, "DISABLED")
        );
        when(valueOperations.get(DailyHealthTipCache.REDIS_KEY)).thenReturn(null);
        when(dailyHealthTipMapper.selectList(any())).thenReturn(rows);

        // 12-06 应命中 ID=3（未来 12-07 不提前展示）
        Optional<DailyTipVO> dec6 = dailyHealthTipCache.getTodayDailyTip(LocalDate.of(2026, 12, 6));
        assertThat(dec6).isPresent();
        assertThat(dec6.get().id()).isEqualTo(3L);
        assertThat(dec6.get().title()).isEqualTo("今日小常识");

        // 12-07 跨天无需清缓存直接切换为 ID=4
        Optional<DailyTipVO> dec7 = dailyHealthTipCache.getTodayDailyTip(LocalDate.of(2026, 12, 7));
        assertThat(dec7).isPresent();
        assertThat(dec7.get().id()).isEqualTo(4L);

        // 12-01（早于所有指定日期）应命中唯一无日期的兜底常识 ID=1，且空白来源兜底
        Optional<DailyTipVO> dec1 = dailyHealthTipCache.getTodayDailyTip(LocalDate.of(2026, 12, 1));
        assertThat(dec1).isPresent();
        assertThat(dec1.get().id()).isEqualTo(1L);
        assertThat(dec1.get().source()).isEqualTo("科普资料库（健康参考）");

        verify(dailyHealthTipMapper, times(1)).selectList(any());
    }

    @Test
    @DisplayName("推荐提问应按 sortOrder ASC, id ASC 排序并最多返回前 6 条启用标题")
    void shouldSortQuickPromptsAndLimitSix() {
        List<DailyHealthTip> rows = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            rows.add(buildTip((long) i, "QUICK_PROMPT", "问题" + i, "引导", "", null, 10 - i, "ENABLED"));
        }
        rows.add(buildTip(99L, "QUICK_PROMPT", "停用问题", "引导", "", null, 0, "DISABLED"));

        when(valueOperations.get(DailyHealthTipCache.REDIS_KEY)).thenReturn(null);
        when(dailyHealthTipMapper.selectList(any())).thenReturn(rows);

        List<String> prompts = dailyHealthTipCache.getEnabledQuickPrompts();
        assertThat(prompts).containsExactly("问题8", "问题7", "问题6", "问题5", "问题4", "问题3");
    }

    @Test
    @DisplayName("L1 过期后命中 L2 Redis，Redis 故障时自动降级回源 MySQL")
    void shouldUseL2AfterL1ExpiresAndFallbackOnRedisError() throws Exception {
        DailyHealthTip tip = buildTip(1L, "DAILY_TIP", "标题", "正文", "来源", LocalDate.of(2026, 12, 6), 1, "ENABLED");
        String cachedJson = objectMapper.writeValueAsString(List.of(tip));

        when(valueOperations.get(DailyHealthTipCache.REDIS_KEY))
                .thenReturn(null)
                .thenReturn(cachedJson)
                .thenThrow(new QueryTimeoutException("Redis down"));
        when(dailyHealthTipMapper.selectList(any())).thenReturn(List.of(tip));

        // 第 1 次查 DB 并写入 L2
        assertThat(dailyHealthTipCache.getTodayDailyTip(LocalDate.of(2026, 12, 6))).isPresent();
        verify(valueOperations).set(eq(DailyHealthTipCache.REDIS_KEY), anyString(), eq(Duration.ofSeconds(1800L)));

        // L1 过期 -> 命中 L2，不查 DB
        clock.advanceSeconds(181L);
        assertThat(dailyHealthTipCache.getTodayDailyTip(LocalDate.of(2026, 12, 6))).isPresent();
        verify(dailyHealthTipMapper, times(1)).selectList(any());

        // 写后失效 + Redis 抛异常 -> 安全降级查 DB
        dailyHealthTipCache.evict();
        assertThat(dailyHealthTipCache.getTodayDailyTip(LocalDate.of(2026, 12, 6))).isPresent();
        verify(dailyHealthTipMapper, times(2)).selectList(any());
    }

    @Test
    @DisplayName("管理端分页筛选应按 sortOrder ASC, id DESC 排序并支持大小写不敏感搜索")
    void shouldPageAndFilterInMemoryForAdmin() {
        List<DailyHealthTip> rows = List.of(
                buildTip(1L, "DAILY_TIP", "Blood Pressure Tip", "血压监测", "CDC", LocalDate.of(2026, 12, 5), 2, "ENABLED"),
                buildTip(2L, "DAILY_TIP", "Blood Glucose Tip", "血糖监测", "WHO", LocalDate.of(2026, 12, 6), 1, "ENABLED"),
                buildTip(3L, "QUICK_PROMPT", "Blood Pressure Prompt", "提问", "", null, 1, "DISABLED")
        );
        when(valueOperations.get(DailyHealthTipCache.REDIS_KEY)).thenReturn(null);
        when(dailyHealthTipMapper.selectList(any())).thenReturn(rows);

        PageVO<AdminDailyTipVO> page = dailyHealthTipCache.pageTips("blood", "DAILY_TIP", "ENABLED", 1, 10);
        assertThat(page.total()).isEqualTo(2L);
        assertThat(page.list()).extracting(AdminDailyTipVO::id).containsExactly(2L, 1L);
    }

    private DailyHealthTip buildTip(
            Long id,
            String tipType,
            String title,
            String content,
            String source,
            LocalDate publishDate,
            Integer sortOrder,
            String status
    ) {
        LocalDateTime now = LocalDateTime.of(2026, 12, 6, 8, 0);
        DailyHealthTip tip = new DailyHealthTip();
        tip.setId(id);
        tip.setTipType(tipType);
        tip.setTitle(title);
        tip.setContent(content);
        tip.setSource(source);
        tip.setPublishDate(publishDate);
        tip.setSortOrder(sortOrder);
        tip.setStatus(status);
        tip.setCreatedBy(1L);
        tip.setCreatedAt(now);
        tip.setUpdatedAt(now);
        return tip;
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
