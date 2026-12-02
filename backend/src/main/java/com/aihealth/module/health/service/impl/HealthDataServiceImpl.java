package com.aihealth.module.health.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.health.dto.CreateHealthMetricDTO;
import com.aihealth.module.health.entity.HealthMetricRecord;
import com.aihealth.module.health.entity.HealthWarningRecord;
import com.aihealth.module.health.entity.HealthWarningRule;
import com.aihealth.module.health.enums.HealthMetricType;
import com.aihealth.module.health.enums.MetricSourceType;
import com.aihealth.module.health.enums.WarningRiskLevel;
import com.aihealth.module.health.mapper.HealthMetricRecordMapper;
import com.aihealth.module.health.mapper.HealthWarningRecordMapper;
import com.aihealth.module.health.mapper.HealthWarningRuleMapper;
import com.aihealth.module.health.service.HealthDataService;
import com.aihealth.module.health.vo.CreateHealthMetricResultVO;
import com.aihealth.module.health.vo.HealthMetricRecordVO;
import com.aihealth.module.health.vo.HealthTrendSeriesVO;
import com.aihealth.module.health.vo.HealthTrendVO;
import com.aihealth.module.health.vo.HealthWarningDetailVO;
import com.aihealth.module.health.vo.HealthWarningVO;
import com.aihealth.module.health.vo.RealtimeHealthVO;
import com.aihealth.module.health.vo.RealtimeMetricVO;
import com.aihealth.module.health.vo.WarningInsightVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 健康指标数据、趋势分析与预警服务实现类
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HealthDataServiceImpl implements HealthDataService {

    /** 标识已启用的预警规则 */
    private static final String RULE_STATUS_ENABLED = "ENABLED";

    /** 标识未读预警状态 */
    private static final String READ_STATUS_UNREAD = "UNREAD";

    /** 标识已读预警状态 */
    private static final String READ_STATUS_READ = "READ";

    /** 医疗参考与预警信息统一免责声明 */
    private static final String HEALTH_DISCLAIMER =
            "以上健康数据趋势与预警提示仅供日常健康参考，不能替代执业医生的面诊、临床诊断或处方。";

    /** 测量时间输入解析格式 */
    private static final DateTimeFormatter INPUT_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 趋势图日期刻度格式（月/日） */
    private static final DateTimeFormatter AXIS_DATE_FORMATTER =
            DateTimeFormatter.ofPattern("M/d");

    private final HealthMetricRecordMapper metricRecordMapper;
    private final HealthWarningRecordMapper warningRecordMapper;
    private final HealthWarningRuleMapper warningRuleMapper;
    private final ObjectMapper objectMapper;

    /**
     * 获取当前用户的实时健康指标概览与最近测量流水
     *
     * @param currentUserId 当前登录用户 ID
     * @return 实时健康数据视图
     */
    @Override
    public RealtimeHealthVO getRealtimeHealth(Long currentUserId) {
        List<HealthMetricRecord> allRecent = metricRecordMapper.selectList(
                new LambdaQueryWrapper<HealthMetricRecord>()
                        .eq(HealthMetricRecord::getUserId, currentUserId)
                        .orderByDesc(HealthMetricRecord::getMeasuredAt, HealthMetricRecord::getId)
                        .last("LIMIT 40")
        );

        Map<HealthMetricType, List<HealthMetricRecord>> grouped = new LinkedHashMap<>();
        for (HealthMetricType type : HealthMetricType.values()) {
            grouped.put(type, new ArrayList<>());
        }
        for (HealthMetricRecord item : allRecent) {
            HealthMetricType type = HealthMetricType.fromCode(item.getMetricType());
            List<HealthMetricRecord> list = grouped.get(type);
            if (list.size() < 2) {
                list.add(item);
            }
        }

        List<RealtimeMetricVO> metrics = new ArrayList<>();
        for (HealthMetricType type : HealthMetricType.values()) {
            metrics.add(buildRealtimeMetric(type, grouped.get(type)));
        }

        List<HealthMetricRecordVO> recentRecords = allRecent.stream()
                .limit(10)
                .map(HealthMetricRecordVO::from)
                .toList();

        Long unreadCount = warningRecordMapper.selectCount(
                new LambdaQueryWrapper<HealthWarningRecord>()
                        .eq(HealthWarningRecord::getUserId, currentUserId)
                        .eq(HealthWarningRecord::getReadStatus, READ_STATUS_UNREAD)
        );

        String lastSyncAt = allRecent.isEmpty()
                ? ""
                : DateTimeUtil.formatDateTime(allRecent.get(0).getSyncedAt());

        return RealtimeHealthVO.builder()
                .lastSyncAt(lastSyncAt)
                .unreadWarningCount(unreadCount == null ? 0 : unreadCount.intValue())
                .metrics(metrics)
                .recentRecords(recentRecords)
                .build();
    }

    /**
     * 录入一条健康指标测量记录，并按已审核规则实时评估是否触发预警
     *
     * @param currentUserId 当前登录用户 ID
     * @param dto           测量数据请求
     * @return 落库记录与可能触发的预警信息
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreateHealthMetricResultVO createMetricRecord(Long currentUserId, CreateHealthMetricDTO dto) {
        return saveMetricRecordAndEvaluate(currentUserId, null, dto, MetricSourceType.MANUAL);
    }

    /**
     * 供智能设备模块同步一条带设备来源标识的测量记录，并按已审核规则评估预警
     *
     * @param currentUserId 当前登录用户 ID
     * @param deviceId      来源用户设备主键 ID
     * @param dto           测量数据请求
     * @param sourceType    数据来源枚举（为空时默认归类为模拟设备）
     * @return 落库记录与可能触发的预警信息
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreateHealthMetricResultVO recordDeviceMetric(
            Long currentUserId,
            Long deviceId,
            CreateHealthMetricDTO dto,
            MetricSourceType sourceType
    ) {
        MetricSourceType effectiveSource = sourceType == null ? MetricSourceType.SIMULATED : sourceType;
        return saveMetricRecordAndEvaluate(currentUserId, deviceId, dto, effectiveSource);
    }

    /**
     * 校验、持久化单条测量记录并执行已审核预警规则匹配
     *
     * @param currentUserId 当前登录用户 ID
     * @param deviceId      来源设备 ID（手动录入传 null）
     * @param dto           测量数据请求
     * @param sourceType    数据来源枚举
     * @return 落库记录与可能触发的预警信息
     * @author xiaoqi
     * @date 2026-12-02
     */
    private CreateHealthMetricResultVO saveMetricRecordAndEvaluate(
            Long currentUserId,
            Long deviceId,
            CreateHealthMetricDTO dto,
            MetricSourceType sourceType
    ) {
        // 1、校验指标编码与主副生理数值范围
        HealthMetricType metricType = HealthMetricType.fromCode(dto.metricType());
        validateMetricValues(metricType, dto.valuePrimary(), dto.valueSecondary());

        // 2、解析测量时间并在本地生成记录实体落库
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime measuredAt = parseMeasuredAt(dto.measuredAt(), now);

        HealthMetricRecord record = HealthMetricRecord.create(
                currentUserId,
                deviceId,
                metricType,
                dto.valuePrimary(),
                dto.valueSecondary(),
                sourceType.name(),
                measuredAt,
                now
        );
        metricRecordMapper.insert(record);

        // 3、按已启用预警规则实时评估并在触发时记录预警
        HealthWarningRecord warning = evaluateAndSaveWarning(currentUserId, metricType, record, now);

        return CreateHealthMetricResultVO.builder()
                .record(HealthMetricRecordVO.from(record))
                .triggeredWarning(warning == null ? null : HealthWarningVO.from(warning))
                .build();
    }

    /**
     * 查询当前用户指定指标的真实测量趋势（缺失日期保持为空，不伪造插值）
     *
     * @param currentUserId 当前登录用户 ID
     * @param metricTypeCode 指标类型编码
     * @param days          查询天数（7 ~ 90）
     * @return 趋势图视图
     */
    @Override
    public HealthTrendVO getTrend(Long currentUserId, String metricTypeCode, int days) {
        HealthMetricType metricType = HealthMetricType.fromCode(metricTypeCode);
        int safeDays = Math.max(7, Math.min(days, 90));
        LocalDate endDate = LocalDate.now();
        LocalDate startDate = endDate.minusDays(safeDays - 1L);

        List<HealthMetricRecord> records = metricRecordMapper.selectList(
                new LambdaQueryWrapper<HealthMetricRecord>()
                        .eq(HealthMetricRecord::getUserId, currentUserId)
                        .eq(HealthMetricRecord::getMetricType, metricType.name())
                        .ge(HealthMetricRecord::getMeasuredAt, startDate.atStartOfDay())
                        .orderByAsc(HealthMetricRecord::getMeasuredAt, HealthMetricRecord::getId)
        );

        // 同一天有多条记录时保留当天最新实测值；没有测量记录的日期保持为 null
        Map<LocalDate, HealthMetricRecord> dailyLatestMap = new LinkedHashMap<>();
        for (HealthMetricRecord item : records) {
            if (item.getMeasuredAt() != null) {
                dailyLatestMap.put(item.getMeasuredAt().toLocalDate(), item);
            }
        }

        List<String> categories = new ArrayList<>(safeDays);
        List<BigDecimal> primaryValues = new ArrayList<>(safeDays);
        List<BigDecimal> secondaryValues = new ArrayList<>(safeDays);

        for (int i = 0; i < safeDays; i++) {
            LocalDate day = startDate.plusDays(i);
            categories.add(day.format(AXIS_DATE_FORMATTER));
            HealthMetricRecord hit = dailyLatestMap.get(day);
            if (hit == null) {
                primaryValues.add(null);
                secondaryValues.add(null);
            } else {
                primaryValues.add(hit.getValuePrimary());
                secondaryValues.add(hit.getValueSecondary());
            }
        }

        List<HealthTrendSeriesVO> series = buildTrendSeries(metricType, primaryValues, secondaryValues);
        return buildTrendSummary(metricType, safeDays, records, categories, series);
    }

    /**
     * 分页获取当前用户的健康预警列表
     *
     * @param currentUserId 当前登录用户 ID
     * @param pageNum       页码（从 1 开始）
     * @param pageSize      每页条数
     * @param readStatus    可选阅读状态过滤
     * @return 分页预警列表
     */
    @Override
    public PageVO<HealthWarningVO> pageWarnings(Long currentUserId, int pageNum, int pageSize, String readStatus) {
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(Math.max(1, pageSize), 50);

        LambdaQueryWrapper<HealthWarningRecord> wrapper = new LambdaQueryWrapper<HealthWarningRecord>()
                .eq(HealthWarningRecord::getUserId, currentUserId)
                .orderByDesc(HealthWarningRecord::getTriggeredAt, HealthWarningRecord::getId);

        if (readStatus != null && !readStatus.isBlank()) {
            String normalized = readStatus.trim().toUpperCase();
            if (!READ_STATUS_UNREAD.equals(normalized) && !READ_STATUS_READ.equals(normalized)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "无效的阅读状态筛选值");
            }
            wrapper.eq(HealthWarningRecord::getReadStatus, normalized);
        }

        Page<HealthWarningRecord> page = warningRecordMapper.selectPage(
                new Page<>(safePageNum, safePageSize),
                wrapper
        );
        List<HealthWarningVO> list = page.getRecords().stream()
                .map(HealthWarningVO::from)
                .toList();

        return new PageVO<>(list, page.getTotal(), safePageNum, safePageSize);
    }

    /**
     * 查看预警详情（强校验本人归属，未读状态自动标记为已读）
     *
     * @param currentUserId 当前登录用户 ID
     * @param warningId     预警主键 ID
     * @return 预警详情视图
     */
    @Override
    public HealthWarningDetailVO getWarningDetail(Long currentUserId, Long warningId) {
        HealthWarningRecord record = warningRecordMapper.selectById(warningId);
        if (record == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "健康预警记录不存在");
        }
        if (!record.getUserId().equals(currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权查看他人的健康预警记录");
        }

        if (READ_STATUS_UNREAD.equals(record.getReadStatus())) {
            warningRecordMapper.update(
                    null,
                    new LambdaUpdateWrapper<HealthWarningRecord>()
                            .eq(HealthWarningRecord::getId, warningId)
                            .eq(HealthWarningRecord::getUserId, currentUserId)
                            .set(HealthWarningRecord::getReadStatus, READ_STATUS_READ)
            );
            record.setReadStatus(READ_STATUS_READ);
        }

        HealthWarningRule rule = warningRuleMapper.selectById(record.getRuleId());
        String ruleVersion = rule != null && rule.getVersion() != null ? rule.getVersion() : "v1.0";

        HealthWarningVO warningVO = HealthWarningVO.from(record);
        HealthTrendVO trend = getTrend(currentUserId, record.getMetricType(), 30);

        List<WarningInsightVO> insights = buildInsights(warningVO);

        return HealthWarningDetailVO.builder()
                .warning(warningVO)
                .ruleVersion(ruleVersion)
                .trend(trend)
                .analysisLead("根据您近期的" + warningVO.metricLabel() + "测量变化，整理以下健康监测参考要点：")
                .insights(insights)
                .disclaimer(HEALTH_DISCLAIMER)
                .build();
    }

    /**
     * 将当前用户所有未读预警批量标记为已读
     *
     * @param currentUserId 当前登录用户 ID
     */
    @Override
    public void markAllWarningsRead(Long currentUserId) {
        warningRecordMapper.update(
                null,
                new LambdaUpdateWrapper<HealthWarningRecord>()
                        .eq(HealthWarningRecord::getUserId, currentUserId)
                        .eq(HealthWarningRecord::getReadStatus, READ_STATUS_UNREAD)
                        .set(HealthWarningRecord::getReadStatus, READ_STATUS_READ)
        );
    }

    /**
     * 获取当前用户最新一条未读预警摘要（无真实未读预警时返回空字符串）
     *
     * @param currentUserId 当前登录用户 ID
     * @return 预警摘要文案
     */
    @Override
    public String getLatestUnreadWarningSummary(Long currentUserId) {
        List<HealthWarningRecord> unread = warningRecordMapper.selectList(
                new LambdaQueryWrapper<HealthWarningRecord>()
                        .eq(HealthWarningRecord::getUserId, currentUserId)
                        .eq(HealthWarningRecord::getReadStatus, READ_STATUS_UNREAD)
                        .orderByDesc(HealthWarningRecord::getTriggeredAt, HealthWarningRecord::getId)
                        .last("LIMIT 1")
        );
        if (unread.isEmpty()) {
            return "";
        }
        HealthWarningRecord latest = unread.get(0);
        return "健康预警：" + latest.getTitle() + "（" + latest.getTriggerValue() + "）";
    }

    /**
     * 删除指定用户下关联某个监测设备的全部历史健康指标记录
     *
     * @param currentUserId 当前登录用户 ID
     * @param deviceId      来源监测设备 ID
     * @return 实际删除的指标记录条数
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteDeviceMetrics(Long currentUserId, Long deviceId) {
        if (currentUserId == null || deviceId == null) {
            return 0;
        }
        return metricRecordMapper.delete(
                new LambdaQueryWrapper<HealthMetricRecord>()
                        .eq(HealthMetricRecord::getUserId, currentUserId)
                        .eq(HealthMetricRecord::getDeviceId, deviceId)
        );
    }

    private RealtimeMetricVO buildRealtimeMetric(HealthMetricType type, List<HealthMetricRecord> list) {
        if (list == null || list.isEmpty()) {
            return RealtimeMetricVO.builder()
                    .metricType(type.name())
                    .metricLabel(type.getLabel())
                    .unit(type.getUnit())
                    .hasData(false)
                    .displayValue("--")
                    .trendLabel("暂无对比数据")
                    .trendDirection("NONE")
                    .sourceType("")
                    .sourceLabel("暂无数据")
                    .measuredAt("")
                    .syncedAt("")
                    .build();
        }

        HealthMetricRecord latest = list.get(0);
        HealthMetricRecord prev = list.size() > 1 ? list.get(1) : null;

        String trendDirection = "STABLE";
        String trendLabel = "首次测量";
        if (prev != null) {
            BigDecimal diff = latest.getValuePrimary().subtract(prev.getValuePrimary());
            int cmp = diff.compareTo(BigDecimal.ZERO);
            if (cmp > 0) {
                trendDirection = "UP";
                trendLabel = "↑ 较上次 +" + diff.stripTrailingZeros().toPlainString();
            } else if (cmp < 0) {
                trendDirection = "DOWN";
                trendLabel = "↓ 较上次 " + diff.stripTrailingZeros().toPlainString();
            } else {
                trendLabel = "与上次持平";
            }
        }

        return RealtimeMetricVO.builder()
                .metricType(type.name())
                .metricLabel(type.getLabel())
                .unit(type.getUnit())
                .hasData(true)
                .displayValue(HealthMetricRecordVO.formatDisplayValue(
                        type, latest.getValuePrimary(), latest.getValueSecondary()))
                .valuePrimary(latest.getValuePrimary())
                .valueSecondary(latest.getValueSecondary())
                .trendLabel(trendLabel)
                .trendDirection(trendDirection)
                .sourceType(latest.getSourceType())
                .sourceLabel(MetricSourceType.resolveLabel(latest.getSourceType()))
                .measuredAt(DateTimeUtil.formatDateTime(latest.getMeasuredAt()))
                .syncedAt(DateTimeUtil.formatDateTime(latest.getSyncedAt()))
                .build();
    }

    private void validateMetricValues(HealthMetricType type, BigDecimal primary, BigDecimal secondary) {
        if (primary == null
                || primary.compareTo(type.getMinPrimary()) < 0
                || primary.compareTo(type.getMaxPrimary()) > 0) {
            throw new BusinessException(
                    ErrorCode.BAD_REQUEST,
                    String.format("%s测量值需在 %s ~ %s %s 之间",
                            type.getLabel(),
                            type.getMinPrimary().toPlainString(),
                            type.getMaxPrimary().toPlainString(),
                            type.getUnit())
            );
        }

        if (type.isDualValue()) {
            if (secondary == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "录入血压时请同时填写舒张压数值");
            }
            if (secondary.compareTo(type.getMinSecondary()) < 0
                    || secondary.compareTo(type.getMaxSecondary()) > 0) {
                throw new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        String.format("舒张压需在 %s ~ %s mmHg 之间",
                                type.getMinSecondary().toPlainString(),
                                type.getMaxSecondary().toPlainString())
                );
            }
            if (primary.compareTo(secondary) <= 0) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "收缩压必须大于舒张压");
            }
        }
    }

    private LocalDateTime parseMeasuredAt(String measuredAtText, LocalDateTime now) {
        if (measuredAtText == null || measuredAtText.isBlank()) {
            return now;
        }
        try {
            LocalDateTime parsed = LocalDateTime.parse(measuredAtText.trim(), INPUT_TIME_FORMATTER);
            if (parsed.isAfter(now.plusMinutes(5))) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "测量时间不能晚于当前时间");
            }
            return parsed;
        } catch (DateTimeParseException ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "测量时间格式应为 yyyy-MM-dd HH:mm:ss");
        }
    }

    private HealthWarningRecord evaluateAndSaveWarning(
            Long userId,
            HealthMetricType metricType,
            HealthMetricRecord record,
            LocalDateTime now
    ) {
        List<HealthWarningRule> rules = warningRuleMapper.selectList(
                new LambdaQueryWrapper<HealthWarningRule>()
                        .eq(HealthWarningRule::getMetricType, metricType.name())
                        .eq(HealthWarningRule::getStatus, RULE_STATUS_ENABLED)
        );
        if (rules.isEmpty()) {
            return null;
        }

        // 若同一数值命中多条规则，按 HIGH > MEDIUM > LOW 选最高风险规则生成一条预警
        HealthWarningRule matchedRule = rules.stream()
                .filter(rule -> matchesCondition(rule.getConditionExpr(), record))
                .max(Comparator.comparingInt(rule -> WarningRiskLevel.fromCode(rule.getRiskLevel()).getPriority()))
                .orElse(null);

        if (matchedRule == null) {
            return null;
        }

        String display = HealthMetricRecordVO.formatDisplayValue(
                metricType, record.getValuePrimary(), record.getValueSecondary());
        String triggerValue = display + " " + metricType.getUnit();

        HealthWarningRecord warning = HealthWarningRecord.fromRule(userId, matchedRule, record, triggerValue, now);
        warningRecordMapper.insert(warning);
        return warning;
    }

    private boolean matchesCondition(String conditionJson, HealthMetricRecord record) {
        if (conditionJson == null || conditionJson.isBlank()) {
            return false;
        }
        try {
            JsonNode root = objectMapper.readTree(conditionJson);
            String logic = root.path("logic").asString("AND");
            List<Boolean> checks = new ArrayList<>();

            BigDecimal primary = record.getValuePrimary();
            BigDecimal secondary = record.getValueSecondary();

            if (root.hasNonNull("primaryGte")) {
                checks.add(primary.compareTo(readThreshold(root.get("primaryGte"))) >= 0);
            }
            if (root.hasNonNull("primaryGt")) {
                checks.add(primary.compareTo(readThreshold(root.get("primaryGt"))) > 0);
            }
            if (root.hasNonNull("primaryLte")) {
                checks.add(primary.compareTo(readThreshold(root.get("primaryLte"))) <= 0);
            }
            if (root.hasNonNull("primaryLt")) {
                checks.add(primary.compareTo(readThreshold(root.get("primaryLt"))) < 0);
            }
            if (secondary != null && root.hasNonNull("secondaryGte")) {
                checks.add(secondary.compareTo(readThreshold(root.get("secondaryGte"))) >= 0);
            }
            if (secondary != null && root.hasNonNull("secondaryGt")) {
                checks.add(secondary.compareTo(readThreshold(root.get("secondaryGt"))) > 0);
            }
            if (secondary != null && root.hasNonNull("secondaryLte")) {
                checks.add(secondary.compareTo(readThreshold(root.get("secondaryLte"))) <= 0);
            }
            if (secondary != null && root.hasNonNull("secondaryLt")) {
                checks.add(secondary.compareTo(readThreshold(root.get("secondaryLt"))) < 0);
            }

            if (checks.isEmpty()) {
                return false;
            }
            return "OR".equalsIgnoreCase(logic)
                    ? checks.stream().anyMatch(Boolean::booleanValue)
                    : checks.stream().allMatch(Boolean::booleanValue);
        } catch (Exception ex) {
            log.warn("解析预警规则阈值条件失败，已跳过该规则匹配: {}", ex.getMessage());
            return false;
        }
    }

    private BigDecimal readThreshold(JsonNode node) {
        return node.isNumber() ? node.decimalValue() : new BigDecimal(node.asString());
    }

    private List<HealthTrendSeriesVO> buildTrendSeries(
            HealthMetricType type,
            List<BigDecimal> primaryValues,
            List<BigDecimal> secondaryValues
    ) {
        if (type == HealthMetricType.BLOOD_PRESSURE) {
            return List.of(
                    HealthTrendSeriesVO.builder().name("收缩压").color("#D14338").values(primaryValues).build(),
                    HealthTrendSeriesVO.builder().name("舒张压").color("#2C6AE3").values(secondaryValues).build()
            );
        }
        return List.of(
                HealthTrendSeriesVO.builder().name(type.getLabel()).color("#165DFF").values(primaryValues).build()
        );
    }

    private HealthTrendVO buildTrendSummary(
            HealthMetricType type,
            int safeDays,
            List<HealthMetricRecord> records,
            List<String> categories,
            List<HealthTrendSeriesVO> series
    ) {
        if (records.isEmpty()) {
            return HealthTrendVO.builder()
                    .metricType(type.name())
                    .metricLabel(type.getLabel())
                    .unit(type.getUnit())
                    .days(safeDays)
                    .latestValue("--")
                    .latestTrendLabel("暂无对比数据")
                    .averageValue("--")
                    .averageTrendLabel("暂无均值")
                    .categories(categories)
                    .series(series)
                    .hasAnyData(false)
                    .build();
        }

        HealthMetricRecord latest = records.get(records.size() - 1);
        HealthMetricRecord prev = records.size() > 1 ? records.get(records.size() - 2) : null;

        String latestValue = HealthMetricRecordVO.formatDisplayValue(
                type, latest.getValuePrimary(), latest.getValueSecondary());
        String latestTrendLabel;
        if (prev == null) {
            latestTrendLabel = "首次测量记录";
        } else {
            int cmp = latest.getValuePrimary().compareTo(prev.getValuePrimary());
            latestTrendLabel = cmp > 0 ? "↑ 较上次升高" : (cmp < 0 ? "↓ 较上次下降" : "与上次持平");
        }

        BigDecimal count = BigDecimal.valueOf(records.size());
        BigDecimal avgPrimary = records.stream()
                .map(HealthMetricRecord::getValuePrimary)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(count, 2, RoundingMode.HALF_UP);

        BigDecimal avgSecondary = null;
        if (type.isDualValue()) {
            List<BigDecimal> secValues = records.stream()
                    .map(HealthMetricRecord::getValueSecondary)
                    .filter(v -> v != null)
                    .toList();
            if (!secValues.isEmpty()) {
                avgSecondary = secValues.stream()
                        .reduce(BigDecimal.ZERO, BigDecimal::add)
                        .divide(BigDecimal.valueOf(secValues.size()), 2, RoundingMode.HALF_UP);
            }
        }

        String averageValue = HealthMetricRecordVO.formatDisplayValue(type, avgPrimary, avgSecondary);
        String averageTrendLabel = latest.getValuePrimary().compareTo(avgPrimary) > 0 ? "↑ 近期偏高" : "波动平稳";

        return HealthTrendVO.builder()
                .metricType(type.name())
                .metricLabel(type.getLabel())
                .unit(type.getUnit())
                .days(safeDays)
                .latestValue(latestValue)
                .latestTrendLabel(latestTrendLabel)
                .averageValue(averageValue)
                .averageTrendLabel(averageTrendLabel)
                .categories(categories)
                .series(series)
                .hasAnyData(true)
                .build();
    }

    private List<WarningInsightVO> buildInsights(HealthWarningVO warning) {
        return List.of(
                WarningInsightVO.builder()
                        .title(warning.metricLabel() + "指标关注")
                        .description("本次记录数值为 " + warning.triggerValue()
                                + "，建议静息后间隔复测并记录测量前活动及睡眠情况。")
                        .theme("blue")
                        .build(),
                WarningInsightVO.builder()
                        .title("日常监测与就医参考")
                        .description("建议保持规律作息与按医嘱管理；若连续多次偏离参考范围或伴随身体不适，请及时前往医院就诊。")
                        .theme("green")
                        .build()
        );
    }
}
