package com.aihealth.module.consult.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.cache.HotspotRedisClient;
import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.config.AppProperties;
import com.aihealth.module.consult.dto.SaveDailyTipDTO;
import com.aihealth.module.consult.entity.DailyHealthTip;
import com.aihealth.module.consult.mapper.DailyHealthTipMapper;
import com.aihealth.module.consult.service.DailyHealthTipCache;
import com.aihealth.module.consult.vo.AdminDailyTipVO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.time.LocalDate;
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
 * 管理端每日小常识与推荐提问服务单元测试（覆盖分页查询、新增、显式清空日期编辑、启停与删除）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class AdminDailyTipServiceImplTest {

    @Mock
    private DailyHealthTipMapper dailyHealthTipMapper;
    @Mock
    private ObjectProvider<StringRedisTemplate> redisTemplateProvider;

    private DailyHealthTipCache dailyHealthTipCache;
    private AdminDailyTipServiceImpl adminDailyTipService;

    /**
     * 初始化 MyBatis-Plus Lambda 缓存
     *
     * @author xiaoqi
     * @date 2026-12-06
     */
    @BeforeAll
    static void initMyBatisPlusLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, DailyHealthTip.class);
    }

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        AppProperties appProperties = new AppProperties();
        appProperties.getCache().setRedisEnabled(false);
        HotspotRedisClient redisClient = new HotspotRedisClient(redisTemplateProvider, appProperties, objectMapper, Runnable::run);
        dailyHealthTipCache = new DailyHealthTipCache(dailyHealthTipMapper, redisClient, appProperties, objectMapper);
        adminDailyTipService = new AdminDailyTipServiceImpl(dailyHealthTipMapper, dailyHealthTipCache);
    }

    @Test
    @DisplayName("分页查询应通过缓存返回按期望字段格式化的运营内容列表")
    void shouldPageTips() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 6, 8, 30, 0);
        DailyHealthTip tip = new DailyHealthTip();
        tip.setId(1L);
        tip.setTipType("DAILY_TIP");
        tip.setTitle("居家血压测量小贴士");
        tip.setContent("测压前请静坐 5 分钟保持心态平稳。");
        tip.setSource("科普资料库");
        tip.setPublishDate(LocalDate.of(2026, 12, 6));
        tip.setSortOrder(1);
        tip.setStatus("ENABLED");
        tip.setCreatedBy(1L);
        tip.setCreatedAt(now);
        tip.setUpdatedAt(now);

        when(dailyHealthTipMapper.selectList(any())).thenReturn(List.of(tip));

        PageVO<AdminDailyTipVO> result = adminDailyTipService.pageTips("血压", "DAILY_TIP", "ENABLED", 1, 10);
        // 二次查询应命中本地 L1 快照
        adminDailyTipService.pageTips("血压", "DAILY_TIP", "ENABLED", 1, 10);

        verify(dailyHealthTipMapper).selectList(any());
        assertThat(result.total()).isEqualTo(1L);
        assertThat(result.list()).hasSize(1);
        AdminDailyTipVO vo = result.list().get(0);
        assertThat(vo.publishDate()).isEqualTo("2026-12-06");
        assertThat(vo.sortOrder()).isEqualTo(1);
    }

    @Test
    @DisplayName("新增推荐提问时应自动清空展示日期并补齐默认值")
    void shouldClearPublishDateWhenCreatingQuickPrompt() {
        doAnswer(invocation -> {
            DailyHealthTip inserted = invocation.getArgument(0);
            inserted.setId(11L);
            return 1;
        }).when(dailyHealthTipMapper).insert(any(DailyHealthTip.class));

        SaveDailyTipDTO dto = new SaveDailyTipDTO();
        dto.setTipType("QUICK_PROMPT");
        dto.setTitle("如何看懂血常规检查单里的常见指标？");
        dto.setContent("引导结合常见参考范围通俗说明，不替代面诊。");
        dto.setPublishDate(LocalDate.of(2026, 12, 6));
        dto.setSortOrder(2);

        AdminDailyTipVO created = adminDailyTipService.createTip(2L, dto);

        assertThat(created.id()).isEqualTo(11L);
        assertThat(created.publishDate()).isNull();
        assertThat(created.source()).isEmpty();
        assertThat(created.status()).isEqualTo("ENABLED");
        assertThat(created.createdBy()).isEqualTo(2L);
    }

    @Test
    @DisplayName("编辑小常识并清空展示日期时应通过更新包装器同步置空")
    void shouldUpdateTipAndClearPublishDateExplicitly() {
        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 1, 8, 0, 0);
        DailyHealthTip existing = new DailyHealthTip();
        existing.setId(3L);
        existing.setTipType("DAILY_TIP");
        existing.setTitle("原标题");
        existing.setContent("原正文");
        existing.setSource("原出处");
        existing.setPublishDate(LocalDate.of(2026, 12, 1));
        existing.setSortOrder(3);
        existing.setStatus("ENABLED");
        existing.setCreatedBy(1L);
        existing.setCreatedAt(createdAt);
        existing.setUpdatedAt(createdAt);

        when(dailyHealthTipMapper.selectById(3L)).thenReturn(existing);
        when(dailyHealthTipMapper.update(isNull(), any())).thenReturn(1);

        SaveDailyTipDTO updateDto = new SaveDailyTipDTO();
        updateDto.setTipType("DAILY_TIP");
        updateDto.setTitle("新标题");
        updateDto.setContent("新正文");
        updateDto.setSource("新出处");
        updateDto.setPublishDate(null);
        updateDto.setSortOrder(5);
        updateDto.setStatus("DISABLED");

        AdminDailyTipVO updated = adminDailyTipService.updateTip(2L, 3L, updateDto);

        assertThat(updated.title()).isEqualTo("新标题");
        assertThat(updated.publishDate()).isNull();
        assertThat(updated.sortOrder()).isEqualTo(5);
        assertThat(updated.status()).isEqualTo("DISABLED");
        verify(dailyHealthTipMapper).update(isNull(), any());
    }

    @Test
    @DisplayName("切换启停状态与删除条目应正确调用持久化操作并在缺失时抛 BAD_REQUEST")
    void shouldToggleStatusDeleteAndThrowBadRequestWhenMissing() {
        DailyHealthTip existing = new DailyHealthTip();
        existing.setId(8L);
        existing.setTipType("DAILY_TIP");
        existing.setTitle("健康提示");
        existing.setContent("正文");
        existing.setStatus("DISABLED");
        existing.setCreatedAt(LocalDateTime.now());
        existing.setUpdatedAt(LocalDateTime.now());
        when(dailyHealthTipMapper.selectById(8L)).thenReturn(existing);
        when(dailyHealthTipMapper.selectById(999L)).thenReturn(null);

        AdminDailyTipVO enabled = adminDailyTipService.updateStatus(8L, "ENABLED");
        assertThat(enabled.status()).isEqualTo("ENABLED");

        adminDailyTipService.deleteTip(8L);
        verify(dailyHealthTipMapper).deleteById(8L);

        assertThatThrownBy(() -> adminDailyTipService.deleteTip(999L))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getCode())
                .isEqualTo(ErrorCode.BAD_REQUEST.getCode());
    }
}
