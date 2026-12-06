package com.aihealth.module.health.service;

import com.aihealth.common.cache.HotspotCacheEvictHandler;
import com.aihealth.common.cache.HotspotRedisClient;
import com.aihealth.common.result.PageVO;
import com.aihealth.config.AppProperties;
import com.aihealth.module.health.entity.HealthWarningRule;
import com.aihealth.module.health.enums.HealthMetricType;
import com.aihealth.module.health.enums.RuleStatus;
import com.aihealth.module.health.enums.WarningRiskLevel;
import com.aihealth.module.health.mapper.HealthWarningRuleMapper;
import com.aihealth.module.health.vo.HealthWarningRuleVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ObjectMapper;

/**
 * 健康预警规则热点配置两级缓存（L1 本地不可变预解析快照 + L2 Redis + 失效广播）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Component
public class WarningRuleCache implements HotspotCacheEvictHandler {

    /** 缓存域标识（用于 Redis Pub/Sub 失效广播匹配） */
    public static final String CACHE_NAME = "warning-rules";

    /** Redis 缓存键 */
    public static final String REDIS_KEY = "aihealth:hotspot:warning-rules:v1";

    /** 按更新时间与主键倒序排列比较器，空值排末尾，与管理端列表排序语义保持一致 */
    private static final Comparator<CompiledWarningRule> ADMIN_LIST_COMPARATOR = Comparator
            .comparing(CompiledWarningRule::updatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(CompiledWarningRule::id, Comparator.nullsLast(Comparator.reverseOrder()));

    /** 启用规则按风险级别优先级降序、主键升序排列比较器 */
    private static final Comparator<CompiledWarningRule> ENABLED_PRIORITY_COMPARATOR = Comparator
            .comparingInt(CompiledWarningRule::riskPriority)
            .reversed()
            .thenComparing(CompiledWarningRule::id, Comparator.nullsLast(Comparator.naturalOrder()));

    private final HealthWarningRuleMapper warningRuleMapper;
    private final HotspotRedisClient hotspotRedisClient;
    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private final JavaType ruleListType;
    private final Clock clock;
    private final Object loadLock = new Object();

    private volatile RuleSnapshot snapshot;

    /**
     * Spring 默认注入构造器，使用系统默认时钟
     *
     * @param warningRuleMapper  预警规则数据访问接口
     * @param hotspotRedisClient 热点缓存 Redis 客户端
     * @param appProperties      系统业务配置属性
     * @param objectMapper       Jackson 3 JSON 序列化器
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Autowired
    public WarningRuleCache(
            HealthWarningRuleMapper warningRuleMapper,
            HotspotRedisClient hotspotRedisClient,
            AppProperties appProperties,
            ObjectMapper objectMapper
    ) {
        this(warningRuleMapper, hotspotRedisClient, appProperties, objectMapper, Clock.systemDefaultZone());
    }

    /**
     * 支持自定义时钟的包级构造器，便于单元测试精确验证 L1 TTL 过期行为
     *
     * @param warningRuleMapper  预警规则数据访问接口
     * @param hotspotRedisClient 热点缓存 Redis 客户端
     * @param appProperties      系统业务配置属性
     * @param objectMapper       Jackson 3 JSON 序列化器
     * @param clock              时间源
     * @author xiaoqi
     * @date 2026-12-06
     */
    WarningRuleCache(
            HealthWarningRuleMapper warningRuleMapper,
            HotspotRedisClient hotspotRedisClient,
            AppProperties appProperties,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.warningRuleMapper = warningRuleMapper;
        this.hotspotRedisClient = hotspotRedisClient;
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
        this.ruleListType = objectMapper.getTypeFactory().constructCollectionType(List.class, HealthWarningRule.class);
        this.clock = clock;
    }

    /**
     * 返回当前缓存域标识
     *
     * @return warning-rules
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
     * 按健康指标类型 O(1) 获取已启用的预解析规则列表（已按风险等级 HIGH > MEDIUM > LOW 排好序）
     *
     * @param metricType 健康指标类型枚举
     * @return 预解析且按优先级降序排列的只读规则列表
     * @author xiaoqi
     * @date 2026-12-06
     */
    public List<CompiledWarningRule> getEnabledRulesByMetric(HealthMetricType metricType) {
        if (metricType == null) {
            return List.of();
        }
        return getSnapshot().enabledByMetric().getOrDefault(metricType.name(), List.of());
    }

    /**
     * 按规则主键 O(1) 解析规则版本号，未命中或版本号为空时回退默认值 v1.0
     *
     * @param ruleId 预警规则主键 ID
     * @return 规则版本号
     * @author xiaoqi
     * @date 2026-12-06
     */
    public String resolveRuleVersion(Long ruleId) {
        if (ruleId == null) {
            return "v1.0";
        }
        CompiledWarningRule rule = getSnapshot().byId().get(ruleId);
        return (rule != null && rule.version() != null && !rule.version().isBlank())
                ? rule.version()
                : "v1.0";
    }

    /**
     * 基于全量内存快照按条件过滤并分页返回管理端预警规则视图（消除 COUNT(*) 与重复 JSON 反序列化）
     *
     * @param keyword    可选关键词（大小写不敏感匹配规则编码、标题模板与建议模板）
     * @param metricType 可选监测指标编码
     * @param riskLevel  可选风险级别编码
     * @param status     可选启停状态编码
     * @param pageNum    当前页码
     * @param pageSize   每页条数
     * @return 标准化分页视图对象
     * @author xiaoqi
     * @date 2026-12-06
     */
    public PageVO<HealthWarningRuleVO> pageRules(
            String keyword,
            String metricType,
            String riskLevel,
            String status,
            int pageNum,
            int pageSize
    ) {
        // 1、规范化关键词，统一转为小写以对齐 MySQL 默认大小写不敏感模糊检索
        String normalizedKeyword = (keyword != null && !keyword.isBlank())
                ? keyword.trim().toLowerCase(Locale.ROOT)
                : null;

        // 2、基于预排序的全量快照在内存中筛选匹配记录
        List<CompiledWarningRule> filtered = getSnapshot().allRulesSorted().stream()
                .filter(rule -> matchesKeyword(rule, normalizedKeyword))
                .filter(rule -> metricType == null || metricType.equals(rule.metricType()))
                .filter(rule -> riskLevel == null || riskLevel.equals(rule.riskLevel()))
                .filter(rule -> status == null || status.equals(rule.status()))
                .toList();

        // 3、计算分页切片边界并映射为对外视图列表
        long total = filtered.size();
        int fromIndex = Math.max(0, (pageNum - 1) * pageSize);
        if (fromIndex >= filtered.size()) {
            return new PageVO<>(List.of(), total, pageNum, pageSize);
        }
        int toIndex = Math.min(filtered.size(), fromIndex + pageSize);
        List<HealthWarningRuleVO> pageList = filtered.subList(fromIndex, toIndex).stream()
                .map(CompiledWarningRule::toRuleVO)
                .toList();
        return new PageVO<>(pageList, total, pageNum, pageSize);
    }

    /**
     * 获取有效的 L1 不可变快照；未命中或过期时通过双检锁依次回源 L2 Redis 与 MySQL
     *
     * @return 最新有效的预警规则只读快照
     * @author xiaoqi
     * @date 2026-12-06
     */
    private RuleSnapshot getSnapshot() {
        Instant now = clock.instant();
        RuleSnapshot current = this.snapshot;
        if (current != null && !now.isAfter(current.expireAt())) {
            return current;
        }
        synchronized (loadLock) {
            now = clock.instant();
            current = this.snapshot;
            if (current != null && !now.isAfter(current.expireAt())) {
                return current;
            }
            List<HealthWarningRule> rows = loadRulesFromL2OrDb();
            RuleSnapshot rebuilt = buildSnapshot(rows, now);
            this.snapshot = rebuilt;
            return rebuilt;
        }
    }

    /**
     * 优先从 Redis 读取全量预警规则；未命中或降级时回源 MySQL 并回填 Redis
     *
     * @return 全量预警规则实体列表
     * @author xiaoqi
     * @date 2026-12-06
     */
    private List<HealthWarningRule> loadRulesFromL2OrDb() {
        Optional<List<HealthWarningRule>> cached = hotspotRedisClient.getList(REDIS_KEY, ruleListType);
        if (cached.isPresent()) {
            return cached.get();
        }
        List<HealthWarningRule> dbRows = warningRuleMapper.selectList(
                new LambdaQueryWrapper<HealthWarningRule>()
                        .orderByDesc(HealthWarningRule::getUpdatedAt, HealthWarningRule::getId)
        );
        List<HealthWarningRule> safeRows = dbRows == null ? List.of() : dbRows;
        hotspotRedisClient.setList(REDIS_KEY, safeRows);
        return safeRows;
    }

    /**
     * 将实体列表一次性预解析并构建只读索引快照
     *
     * @param rows 全量规则实体列表
     * @param now  当前时间点
     * @return 不可变预警规则快照
     * @author xiaoqi
     * @date 2026-12-06
     */
    private RuleSnapshot buildSnapshot(List<HealthWarningRule> rows, Instant now) {
        List<CompiledWarningRule> allSorted = rows.stream()
                .map(this::compileRule)
                .sorted(ADMIN_LIST_COMPARATOR)
                .toList();

        Map<String, List<CompiledWarningRule>> groupedEnabled = allSorted.stream()
                .filter(rule -> RuleStatus.ENABLED.getCode().equalsIgnoreCase(rule.status()))
                .filter(rule -> rule.metricType() != null)
                .collect(Collectors.groupingBy(
                        CompiledWarningRule::metricType,
                        Collectors.collectingAndThen(
                                Collectors.toList(),
                                list -> list.stream().sorted(ENABLED_PRIORITY_COMPARATOR).toList()
                        )
                ));

        Map<Long, CompiledWarningRule> byId = allSorted.stream()
                .filter(rule -> rule.id() != null)
                .collect(Collectors.toUnmodifiableMap(
                        CompiledWarningRule::id,
                        Function.identity(),
                        (first, second) -> first
                ));

        long l1Ttl = Math.max(1L, appProperties.getCache().getL1TtlSeconds());
        return new RuleSnapshot(allSorted, Map.copyOf(groupedEnabled), byId, now.plusSeconds(l1Ttl));
    }

    /**
     * 将单条数据库规则实体预编译为不可变缓存条目（一次性解析阈值 JSON）
     *
     * @param entity 预警规则实体
     * @return 预编译不可变规则条目
     * @author xiaoqi
     * @date 2026-12-06
     */
    private CompiledWarningRule compileRule(HealthWarningRule entity) {
        ParsedWarningCondition condition = ParsedWarningCondition.fromJson(entity.getConditionExpr(), objectMapper);
        int priority = WarningRiskLevel.fromCode(entity.getRiskLevel()).getPriority();
        return new CompiledWarningRule(
                entity.getId(),
                entity.getRuleCode(),
                entity.getMetricType(),
                entity.getRiskLevel(),
                entity.getConditionExpr(),
                condition,
                entity.getTitleTemplate(),
                entity.getAdviceTemplate(),
                entity.getVersion(),
                entity.getStatus(),
                entity.getReviewedBy(),
                entity.getEffectiveAt(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                priority
        );
    }

    /**
     * 判断编译规则是否匹配搜索关键词
     *
     * @param rule              预编译规则条目
     * @param normalizedKeyword 已转为小写的关键词（为 null 时全部放行）
     * @return true 表示匹配
     * @author xiaoqi
     * @date 2026-12-06
     */
    private boolean matchesKeyword(CompiledWarningRule rule, String normalizedKeyword) {
        if (normalizedKeyword == null) {
            return true;
        }
        return containsIgnoreCase(rule.ruleCode(), normalizedKeyword)
                || containsIgnoreCase(rule.titleTemplate(), normalizedKeyword)
                || containsIgnoreCase(rule.adviceTemplate(), normalizedKeyword);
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
     * 预警规则 L1 不可变全量快照
     *
     * @param allRulesSorted  按更新时间与主键倒序排列的全量预编译规则
     * @param enabledByMetric 按指标编码分组并按风险等级降序排列的启用规则索引
     * @param byId            按规则主键建立的 O(1) 查找索引
     * @param expireAt        本地快照过期时间戳
     * @author xiaoqi
     * @date 2026-12-06
     */
    private record RuleSnapshot(
            List<CompiledWarningRule> allRulesSorted,
            Map<String, List<CompiledWarningRule>> enabledByMetric,
            Map<Long, CompiledWarningRule> byId,
            Instant expireAt
    ) {
    }

    /**
     * 预编译健康预警规则不可变视图（含预解析后的阈值条件对象）
     *
     * @param id             规则主键 ID
     * @param ruleCode       规则唯一编码
     * @param metricType     适用监测指标编码
     * @param riskLevel      风险级别编码
     * @param conditionExpr  原始阈值条件 JSON 字符串
     * @param condition      预解析后的不可变阈值条件对象
     * @param titleTemplate  预警标题模板
     * @param adviceTemplate 健康提示与就医建议模板
     * @param version        规则版本号
     * @param status         启停状态编码
     * @param reviewedBy     审核管理员 ID
     * @param effectiveAt    首次生效时间
     * @param createdAt      创建时间
     * @param updatedAt      最近更新时间
     * @param riskPriority   风险等级优先级权重（HIGH=3, MEDIUM=2, LOW=1）
     * @author xiaoqi
     * @date 2026-12-06
     */
    public record CompiledWarningRule(
            Long id,
            String ruleCode,
            String metricType,
            String riskLevel,
            String conditionExpr,
            ParsedWarningCondition condition,
            String titleTemplate,
            String adviceTemplate,
            String version,
            String status,
            Long reviewedBy,
            LocalDateTime effectiveAt,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            int riskPriority
    ) {

        /**
         * 构造管理端响应视图对象，内部返回独立的条件 DTO 副本以防缓存污染
         *
         * @return 管理端健康预警规则视图对象
         * @author xiaoqi
         * @date 2026-12-06
         */
        public HealthWarningRuleVO toRuleVO() {
            return HealthWarningRuleVO.from(toRuleEntity(), condition.toDto());
        }

        /**
         * 复制为独立的持久化实体副本供业务记录快照组装
         *
         * @return 健康预警规则实体副本
         * @author xiaoqi
         * @date 2026-12-06
         */
        public HealthWarningRule toRuleEntity() {
            return HealthWarningRule.builder()
                    .id(id)
                    .ruleCode(ruleCode)
                    .metricType(metricType)
                    .riskLevel(riskLevel)
                    .conditionExpr(conditionExpr)
                    .titleTemplate(titleTemplate)
                    .adviceTemplate(adviceTemplate)
                    .version(version)
                    .status(status)
                    .reviewedBy(reviewedBy)
                    .effectiveAt(effectiveAt)
                    .createdAt(createdAt)
                    .updatedAt(updatedAt)
                    .build();
        }
    }
}
