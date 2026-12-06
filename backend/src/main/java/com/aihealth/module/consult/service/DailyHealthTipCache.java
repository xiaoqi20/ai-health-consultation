package com.aihealth.module.consult.service;

import com.aihealth.common.cache.HotspotCacheEvictHandler;
import com.aihealth.common.cache.HotspotRedisClient;
import com.aihealth.common.result.PageVO;
import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.config.AppProperties;
import com.aihealth.module.consult.entity.DailyHealthTip;
import com.aihealth.module.consult.enums.DailyTipStatus;
import com.aihealth.module.consult.enums.DailyTipType;
import com.aihealth.module.consult.mapper.DailyHealthTipMapper;
import com.aihealth.module.consult.vo.AdminDailyTipVO;
import com.aihealth.module.consult.vo.DailyTipVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ObjectMapper;

/**
 * 每日健康小常识与推荐提问热点配置两级缓存（L1 本地不可变快照 + L2 Redis + 失效广播）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Component
public class DailyHealthTipCache implements HotspotCacheEvictHandler {

    /** 缓存域标识（用于 Redis Pub/Sub 失效广播匹配） */
    public static final String CACHE_NAME = "daily-tips";

    /** Redis 缓存键 */
    public static final String REDIS_KEY = "aihealth:hotspot:daily-tips:v1";

    /** 问一问首页推荐提问最大展示条数 */
    private static final int QUICK_PROMPT_LIMIT = 6;

    /** 无出处说明时的默认展示来源 */
    private static final String DEFAULT_TIP_SOURCE = "科普资料库（健康参考）";

    /** 管理端列表排序：排序权重升序（空值排末尾），同权重按主键倒序 */
    private static final Comparator<CachedDailyTip> ADMIN_LIST_COMPARATOR = Comparator
            .comparing(CachedDailyTip::sortOrder, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(CachedDailyTip::id, Comparator.nullsLast(Comparator.reverseOrder()));

    /** C 端今日小常识排序：展示日期倒序（空值排末尾，与 MySQL DESC 一致），同日期按主键倒序 */
    private static final Comparator<CachedDailyTip> DAILY_TIP_COMPARATOR = Comparator
            .comparing(CachedDailyTip::publishDate, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(CachedDailyTip::id, Comparator.nullsLast(Comparator.reverseOrder()));

    /** C 端推荐提问排序：排序权重升序（空值排末尾），同权重按主键升序（与原 SQL orderByAsc 一致） */
    private static final Comparator<CachedDailyTip> QUICK_PROMPT_COMPARATOR = Comparator
            .comparing(CachedDailyTip::sortOrder, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(CachedDailyTip::id, Comparator.nullsLast(Comparator.naturalOrder()));

    private final DailyHealthTipMapper dailyHealthTipMapper;
    private final HotspotRedisClient hotspotRedisClient;
    private final AppProperties appProperties;
    private final JavaType tipListType;
    private final Clock clock;
    private final Object loadLock = new Object();

    private volatile TipSnapshot snapshot;

    /**
     * Spring 默认注入构造器，使用系统默认时钟
     *
     * @param dailyHealthTipMapper 每日小常识数据访问接口
     * @param hotspotRedisClient   热点缓存 Redis 客户端
     * @param appProperties        系统业务配置属性
     * @param objectMapper         Jackson 3 JSON 序列化器
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Autowired
    public DailyHealthTipCache(
            DailyHealthTipMapper dailyHealthTipMapper,
            HotspotRedisClient hotspotRedisClient,
            AppProperties appProperties,
            ObjectMapper objectMapper
    ) {
        this(dailyHealthTipMapper, hotspotRedisClient, appProperties, objectMapper, Clock.systemDefaultZone());
    }

    /**
     * 支持自定义时钟的包级构造器，便于单元测试验证 L1 TTL 过期与跨天切换行为
     *
     * @param dailyHealthTipMapper 每日小常识数据访问接口
     * @param hotspotRedisClient   热点缓存 Redis 客户端
     * @param appProperties        系统业务配置属性
     * @param objectMapper         Jackson 3 JSON 序列化器
     * @param clock                时间源
     * @author xiaoqi
     * @date 2026-12-06
     */
    DailyHealthTipCache(
            DailyHealthTipMapper dailyHealthTipMapper,
            HotspotRedisClient hotspotRedisClient,
            AppProperties appProperties,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.dailyHealthTipMapper = dailyHealthTipMapper;
        this.hotspotRedisClient = hotspotRedisClient;
        this.appProperties = appProperties;
        this.tipListType = objectMapper.getTypeFactory().constructCollectionType(List.class, DailyHealthTip.class);
        this.clock = clock;
    }

    /**
     * 返回当前缓存域标识
     *
     * @return daily-tips
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public String cacheName() {
        return CACHE_NAME;
    }

    /**
     * 仅清空本机 L1 快照（供 Redis 广播回调使用）
     *
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public void evictLocalOnly() {
        this.snapshot = null;
    }

    /**
     * 写后主动失效 L2 Redis 缓存、清空本机 L1 快照并向集群广播失效消息（事务内自动延迟至提交后执行）
     *
     * @author xiaoqi
     * @date 2026-12-06
     */
    public void evict() {
        hotspotRedisClient.runAfterCommitOrNow(() -> {
            hotspotRedisClient.deleteKey(REDIS_KEY);
            this.snapshot = null;
            hotspotRedisClient.publishEvict(CACHE_NAME);
        });
    }

    /**
     * 获取指定日期最匹配的一条启用每日健康小常识（展示日期不晚于当天或未指定日期；支持午夜零点自动切换）
     *
     * @param today 当前日期
     * @return 命中的每日小常识卡片视图，无启用数据时返回 Optional.empty()
     * @author xiaoqi
     * @date 2026-12-06
     */
    public Optional<DailyTipVO> getTodayDailyTip(LocalDate today) {
        LocalDate effectiveDate = today == null ? LocalDate.now(clock) : today;
        return getSnapshot().enabledDailyTipsSorted().stream()
                .filter(tip -> tip.publishDate() == null || !tip.publishDate().isAfter(effectiveDate))
                .findFirst()
                .map(CachedDailyTip::toDailyTipVO);
    }

    /**
     * O(1) 获取已启用的首页推荐提问标题列表（最多 6 条）
     *
     * @return 不可变推荐提问文案列表
     * @author xiaoqi
     * @date 2026-12-06
     */
    public List<String> getEnabledQuickPrompts() {
        return getSnapshot().enabledQuickPrompts();
    }

    /**
     * 基于全量内存快照按条件过滤并分页返回管理端运营内容视图（消除 COUNT(*) 与重复查库）
     *
     * @param keyword  可选关键词（大小写不敏感匹配标题、正文或出处）
     * @param tipType  可选内容类型编码
     * @param status   可选启停状态编码
     * @param pageNum  当前页码
     * @param pageSize 每页条数
     * @return 标准化分页视图对象
     * @author xiaoqi
     * @date 2026-12-06
     */
    public PageVO<AdminDailyTipVO> pageTips(
            String keyword,
            String tipType,
            String status,
            int pageNum,
            int pageSize
    ) {
        // 1、规范化关键词，统一转为小写以对齐 MySQL 默认大小写不敏感模糊检索
        String normalizedKeyword = (keyword != null && !keyword.isBlank())
                ? keyword.trim().toLowerCase(Locale.ROOT)
                : null;

        // 2、基于预排序的全量快照在内存中筛选匹配记录
        List<CachedDailyTip> filtered = getSnapshot().allTipsSorted().stream()
                .filter(tip -> matchesKeyword(tip, normalizedKeyword))
                .filter(tip -> tipType == null || tipType.equals(tip.tipType()))
                .filter(tip -> status == null || status.equals(tip.status()))
                .toList();

        // 3、计算分页切片边界并映射为管理端视图列表
        long total = filtered.size();
        int fromIndex = Math.max(0, (pageNum - 1) * pageSize);
        if (fromIndex >= filtered.size()) {
            return new PageVO<>(List.of(), total, pageNum, pageSize);
        }
        int toIndex = Math.min(filtered.size(), fromIndex + pageSize);
        List<AdminDailyTipVO> pageList = filtered.subList(fromIndex, toIndex).stream()
                .map(CachedDailyTip::toAdminVO)
                .toList();
        return new PageVO<>(pageList, total, pageNum, pageSize);
    }

    /**
     * 获取有效的 L1 不可变快照；未命中或过期时通过双检锁依次回源 L2 Redis 与 MySQL
     *
     * @return 最新有效的每日小常识与推荐提问只读快照
     * @author xiaoqi
     * @date 2026-12-06
     */
    private TipSnapshot getSnapshot() {
        Instant now = clock.instant();
        TipSnapshot current = this.snapshot;
        if (current != null && !now.isAfter(current.expireAt())) {
            return current;
        }
        synchronized (loadLock) {
            now = clock.instant();
            current = this.snapshot;
            if (current != null && !now.isAfter(current.expireAt())) {
                return current;
            }
            List<DailyHealthTip> rows = loadTipsFromL2OrDb();
            TipSnapshot rebuilt = buildSnapshot(rows, now);
            this.snapshot = rebuilt;
            return rebuilt;
        }
    }

    /**
     * 优先从 Redis 读取全量运营内容；未命中或降级时回源 MySQL 并回填 Redis
     *
     * @return 全量每日小常识与推荐提问实体列表
     * @author xiaoqi
     * @date 2026-12-06
     */
    private List<DailyHealthTip> loadTipsFromL2OrDb() {
        Optional<List<DailyHealthTip>> cached = hotspotRedisClient.getList(REDIS_KEY, tipListType);
        if (cached.isPresent()) {
            return cached.get();
        }
        List<DailyHealthTip> dbRows = dailyHealthTipMapper.selectList(
                new LambdaQueryWrapper<DailyHealthTip>()
                        .orderByAsc(DailyHealthTip::getSortOrder)
                        .orderByDesc(DailyHealthTip::getId)
        );
        List<DailyHealthTip> safeRows = dbRows == null ? List.of() : dbRows;
        hotspotRedisClient.setList(REDIS_KEY, safeRows);
        return safeRows;
    }

    /**
     * 将实体列表一次性构建为包含管理端与 C 端多视图的不可变快照
     *
     * @param rows 全量运营内容实体列表
     * @param now  当前时间点
     * @return 不可变运营内容快照
     * @author xiaoqi
     * @date 2026-12-06
     */
    private TipSnapshot buildSnapshot(List<DailyHealthTip> rows, Instant now) {
        List<CachedDailyTip> allSorted = rows.stream()
                .map(CachedDailyTip::fromEntity)
                .sorted(ADMIN_LIST_COMPARATOR)
                .toList();

        List<CachedDailyTip> enabledDailySorted = allSorted.stream()
                .filter(tip -> DailyTipType.DAILY_TIP.getCode().equals(tip.tipType()))
                .filter(tip -> DailyTipStatus.ENABLED.getCode().equals(tip.status()))
                .sorted(DAILY_TIP_COMPARATOR)
                .toList();

        List<String> enabledQuickPrompts = allSorted.stream()
                .filter(tip -> DailyTipType.QUICK_PROMPT.getCode().equals(tip.tipType()))
                .filter(tip -> DailyTipStatus.ENABLED.getCode().equals(tip.status()))
                .sorted(QUICK_PROMPT_COMPARATOR)
                .limit(QUICK_PROMPT_LIMIT)
                .map(CachedDailyTip::title)
                .filter(title -> title != null && !title.isBlank())
                .toList();

        long l1Ttl = Math.max(1L, appProperties.getCache().getL1TtlSeconds());
        return new TipSnapshot(allSorted, enabledDailySorted, enabledQuickPrompts, now.plusSeconds(l1Ttl));
    }

    /**
     * 判断缓存条目是否匹配搜索关键词
     *
     * @param tip               缓存运营内容条目
     * @param normalizedKeyword 已转为小写的关键词（为 null 时全部放行）
     * @return true 表示匹配
     * @author xiaoqi
     * @date 2026-12-06
     */
    private boolean matchesKeyword(CachedDailyTip tip, String normalizedKeyword) {
        if (normalizedKeyword == null) {
            return true;
        }
        return containsIgnoreCase(tip.title(), normalizedKeyword)
                || containsIgnoreCase(tip.content(), normalizedKeyword)
                || containsIgnoreCase(tip.source(), normalizedKeyword);
    }

    /**
     * 判断源文本是否包含已转小写的子串
     *
     * @param source            源文本
     * @param normalizedKeyword 小写子串
     * @return true 表示包含
     * @author xiaoqi
     * @date 2026-12-06
     */
    private boolean containsIgnoreCase(String source, String normalizedKeyword) {
        return source != null && source.toLowerCase(Locale.ROOT).contains(normalizedKeyword);
    }

    /**
     * 每日小常识与推荐提问 L1 不可变全量快照
     *
     * @param allTipsSorted          按排序权重升序与主键倒序排列的全量条目（服务管理端分页）
     * @param enabledDailyTipsSorted 已启用的每日小常识列表（按展示日期倒序且空值排末尾）
     * @param enabledQuickPrompts    已启用的前 6 条推荐提问标题列表
     * @param expireAt               本地快照过期时间戳
     * @author xiaoqi
     * @date 2026-12-06
     */
    private record TipSnapshot(
            List<CachedDailyTip> allTipsSorted,
            List<CachedDailyTip> enabledDailyTipsSorted,
            List<String> enabledQuickPrompts,
            Instant expireAt
    ) {
    }

    /**
     * 不可变运营内容缓存条目
     *
     * @param id          内容主键 ID
     * @param tipType     内容类型编码
     * @param title       标题或推荐提问文案
     * @param content     科普正文或引导说明
     * @param source      内容出处说明
     * @param publishDate 指定展示日期
     * @param sortOrder   展示排序权重
     * @param status      启停状态编码
     * @param createdBy   维护管理员 ID
     * @param createdAt   创建时间
     * @param updatedAt   最近更新时间
     * @author xiaoqi
     * @date 2026-12-06
     */
    private record CachedDailyTip(
            Long id,
            String tipType,
            String title,
            String content,
            String source,
            LocalDate publishDate,
            Integer sortOrder,
            String status,
            Long createdBy,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {

        /**
         * 从持久化实体构造不可变缓存条目
         *
         * @param entity 每日小常识或推荐提问持久化实体
         * @return 不可变缓存条目
         * @author xiaoqi
         * @date 2026-12-06
         */
        private static CachedDailyTip fromEntity(DailyHealthTip entity) {
            return new CachedDailyTip(
                    entity.getId(),
                    entity.getTipType(),
                    entity.getTitle(),
                    entity.getContent(),
                    entity.getSource(),
                    entity.getPublishDate(),
                    entity.getSortOrder(),
                    entity.getStatus(),
                    entity.getCreatedBy(),
                    entity.getCreatedAt(),
                    entity.getUpdatedAt()
            );
        }

        /**
         * 转换为管理端运营内容视图对象
         *
         * @return 管理端视图对象
         * @author xiaoqi
         * @date 2026-12-06
         */
        private AdminDailyTipVO toAdminVO() {
            String formattedDate = publishDate == null
                    ? null
                    : publishDate.format(DateTimeFormatter.ISO_LOCAL_DATE);
            return new AdminDailyTipVO(
                    id,
                    tipType,
                    title,
                    content,
                    source == null ? "" : source,
                    formattedDate,
                    sortOrder == null ? 0 : sortOrder,
                    status,
                    createdBy,
                    DateTimeUtil.formatDateTime(createdAt),
                    DateTimeUtil.formatDateTime(updatedAt)
            );
        }

        /**
         * 转换为患者端每日药物小常识卡片视图（空来源自动兜底）
         *
         * @return 患者端小常识卡片视图
         * @author xiaoqi
         * @date 2026-12-06
         */
        private DailyTipVO toDailyTipVO() {
            String safeSource = (source == null || source.isBlank()) ? DEFAULT_TIP_SOURCE : source;
            return DailyTipVO.builder()
                    .id(id)
                    .title(title)
                    .content(content)
                    .source(safeSource)
                    .build();
        }
    }
}
