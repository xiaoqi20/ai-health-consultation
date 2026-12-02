package com.aihealth.module.medication.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.config.AppProperties;
import com.aihealth.module.medication.dto.SaveMedicationPlanDTO;
import com.aihealth.module.medication.dto.UpdateMedicationReminderDTO;
import com.aihealth.module.medication.entity.MedicationPlan;
import com.aihealth.module.medication.entity.MedicationRemindLog;
import com.aihealth.module.medication.enums.MedicationFreqType;
import com.aihealth.module.medication.enums.MedicationFreqUnit;
import com.aihealth.module.medication.enums.MedicationPlanStatus;
import com.aihealth.module.medication.enums.RemindSendStatus;
import com.aihealth.module.medication.enums.WxSubscribeStatus;
import com.aihealth.module.medication.mapper.MedicationPlanMapper;
import com.aihealth.module.medication.mapper.MedicationRemindLogMapper;
import com.aihealth.module.medication.service.MedicationService;
import com.aihealth.module.medication.vo.BatchReminderUpdateVO;
import com.aihealth.module.medication.vo.MedicationListVO;
import com.aihealth.module.medication.vo.MedicationPlanVO;
import com.aihealth.module.medication.vo.MedicationRemindLogVO;
import com.aihealth.module.medication.vo.TodayMedicationVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * 患者端用药计划与提醒核心业务实现类
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MedicationServiceImpl implements MedicationService {

    /** 服药时间点格式校验正则（24小时制 HH:mm） */
    private static final Pattern HH_MM_PATTERN = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");

    /** 提醒扫描匹配时分格式 */
    private static final DateTimeFormatter HH_MM_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    /** 提醒时间列表反序列化泛型引用 */
    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};

    private final MedicationPlanMapper medicationPlanMapper;
    private final MedicationRemindLogMapper medicationRemindLogMapper;
    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;

    /**
     * 查询当前用户的用药计划列表，并统计当前有效数、过期停用数以及今日应服清单
     *
     * @param userId       当前登录患者用户 ID
     * @param statusFilter 列表筛选条件（ALL 全部 / ACTIVE 当前用药 / EXPIRED 已过期或停用）
     * @return 用药列表聚合视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    public MedicationListVO listPlans(Long userId, String statusFilter) {
        // 1、查询本人名下所有有效用药计划，按更新时间和主键倒序排列
        String filter = statusFilter == null ? "ALL" : statusFilter.trim().toUpperCase();
        List<MedicationPlan> entities = medicationPlanMapper.selectList(
                new LambdaQueryWrapper<MedicationPlan>()
                        .eq(MedicationPlan::getUserId, userId)
                        .orderByDesc(MedicationPlan::getUpdatedAt)
                        .orderByDesc(MedicationPlan::getId)
        );

        LocalDate today = LocalDate.now();
        List<MedicationPlanVO> allVos = new ArrayList<>();
        List<MedicationPlanVO> activeList = new ArrayList<>();
        List<MedicationPlanVO> expiredList = new ArrayList<>();
        List<TodayMedicationVO> todayPlans = new ArrayList<>();

        // 2、按实际生效状态分组，同时筛选出今天需要服用的药物加入今日摘要
        for (MedicationPlan plan : entities) {
            MedicationPlanVO vo = toVO(plan, today);
            allVos.add(vo);
            if (MedicationPlanStatus.ACTIVE.name().equals(vo.status())) {
                activeList.add(vo);
                if (vo.dueToday()) {
                    todayPlans.add(TodayMedicationVO.from(vo));
                }
            } else {
                expiredList.add(vo);
            }
        }

        // 3、根据页签筛选条件返回对应列表，同时保留全量计数供页面角标显示
        List<MedicationPlanVO> resultList = switch (filter) {
            case "ACTIVE" -> activeList;
            case "EXPIRED" -> expiredList;
            default -> allVos;
        };

        return MedicationListVO.builder()
                .activeCount(activeList.size())
                .expiredCount(expiredList.size())
                .list(resultList)
                .todayPlans(todayPlans)
                .build();
    }

    /**
     * 查看本人单条用药计划详情
     *
     * @param userId 当前登录患者用户 ID
     * @param planId 用药计划 ID
     * @return 用药计划详情视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    public MedicationPlanVO getPlanDetail(Long userId, Long planId) {
        MedicationPlan plan = requireOwnedPlan(userId, planId);
        return toVO(plan, LocalDate.now());
    }

    /**
     * 新增一条个人用药计划
     *
     * @param userId 当前登录患者用户 ID
     * @param dto    前端提交的用药表单入参
     * @return 保存后的用药计划视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MedicationPlanVO createPlan(Long userId, SaveMedicationPlanDTO dto) {
        // 1、清洗并校验表单各项必填参数、周期步长与时间点格式
        ValidatedMedicationInput input = validateAndNormalizeInput(dto);
        LocalDateTime now = LocalDateTime.now();

        // 2、构造计划实体；若补录的结束日期已早于今天则直接标为已过期
        MedicationPlan entity = MedicationPlan.create(
                userId,
                input.drugName(),
                input.dosage(),
                input.startDate(),
                input.endDate(),
                input.freqType(),
                input.freqInterval(),
                input.freqUnit(),
                serializeTimes(input.remindTimes()),
                input.remark(),
                input.remindEnabled(),
                now
        );
        if (input.endDate() != null && input.endDate().isBefore(now.toLocalDate())) {
            entity.setStatus(MedicationPlanStatus.EXPIRED.name());
        }

        // 3、写入数据并返回完整视图供前端即时刷新
        medicationPlanMapper.insert(entity);
        return toVO(entity, now.toLocalDate());
    }

    /**
     * 编辑本人已有用药计划，支持频率切换归一及停用恢复状态调整
     *
     * @param userId 当前登录患者用户 ID
     * @param planId 用药计划 ID
     * @param dto    修改后的用药表单入参
     * @return 更新后的用药计划视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MedicationPlanVO updatePlan(Long userId, Long planId, SaveMedicationPlanDTO dto) {
        // 1、校验计划存在且属于当前登录用户
        MedicationPlan plan = requireOwnedPlan(userId, planId);

        // 2、校验并规范化修改后的用药字段（非自定义频率会强制清理旧自定义步长）
        ValidatedMedicationInput input = validateAndNormalizeInput(dto);
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();

        plan.setDrugName(input.drugName());
        plan.setDosage(input.dosage());
        plan.setStartDate(input.startDate());
        plan.setEndDate(input.endDate());
        plan.setFreqType(input.freqType().name());
        plan.setFreqInterval(input.freqInterval());
        plan.setFreqUnit(input.freqUnit().name());
        plan.setRemindTimesJson(serializeTimes(input.remindTimes()));
        plan.setRemark(input.remark());
        plan.setRemindEnabled(input.remindEnabled() ? 1 : 0);

        // 3、结合最新结束日期与状态操作推导最终生效状态并保存
        MedicationPlanStatus nextStatus = resolveUpdatedStatus(plan.getStatus(), dto.getStatus(), input.endDate(), today);
        plan.setStatus(nextStatus.name());
        plan.setUpdatedAt(now);

        medicationPlanMapper.updateById(plan);
        return toVO(plan, today);
    }

    /**
     * 删除本人指定的用药计划
     *
     * @param userId 当前登录患者用户 ID
     * @param planId 用药计划 ID
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deletePlan(Long userId, Long planId) {
        requireOwnedPlan(userId, planId);
        medicationPlanMapper.deleteById(planId);
    }

    /**
     * 更新单条用药计划的提醒开关或微信订阅消息授权状态
     *
     * @param userId 当前登录患者用户 ID
     * @param planId 用药计划 ID
     * @param dto    提醒配置参数
     * @return 更新后的用药计划视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MedicationPlanVO updateReminder(Long userId, Long planId, UpdateMedicationReminderDTO dto) {
        MedicationPlan plan = requireOwnedPlan(userId, planId);
        applyReminderUpdate(plan, dto, LocalDateTime.now());
        medicationPlanMapper.updateById(plan);
        return toVO(plan, LocalDate.now());
    }

    /**
     * 批量更新当前用户全部有效用药计划的提醒开关或微信订阅授权状态
     *
     * @param userId 当前登录患者用户 ID
     * @param dto    批量提醒配置参数
     * @return 本次受影响的计划数量与最新列表
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BatchReminderUpdateVO batchUpdateReminder(Long userId, UpdateMedicationReminderDTO dto) {
        // 1、校验至少传入一个待更新项，且订阅状态值合法，避免执行一半失败
        if (dto.getRemindEnabled() == null && (dto.getWxSubscribeStatus() == null || dto.getWxSubscribeStatus().isBlank())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请提供需要更新的提醒开关或订阅授权状态");
        }
        if (dto.getWxSubscribeStatus() != null && !dto.getWxSubscribeStatus().isBlank()
                && WxSubscribeStatus.fromCode(dto.getWxSubscribeStatus()) == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "微信订阅授权状态值不合法");
        }

        // 2、查询本人计划并逐条筛选出当前有效用药执行同步更新
        List<MedicationPlan> entities = medicationPlanMapper.selectList(
                new LambdaQueryWrapper<MedicationPlan>()
                        .eq(MedicationPlan::getUserId, userId)
                        .orderByDesc(MedicationPlan::getUpdatedAt)
        );

        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        int updatedCount = 0;
        List<MedicationPlanVO> updatedActivePlans = new ArrayList<>();

        for (MedicationPlan plan : entities) {
            MedicationPlanStatus effectiveStatus = resolveEffectiveStatus(plan, today);
            if (effectiveStatus != MedicationPlanStatus.ACTIVE) {
                continue;
            }
            applyReminderUpdate(plan, dto, now);
            medicationPlanMapper.updateById(plan);
            updatedCount += 1;
            updatedActivePlans.add(toVO(plan, today));
        }

        // 3、返回受影响数量及最新当前用药列表供提醒设置页刷新
        return BatchReminderUpdateVO.builder()
                .updatedCount(updatedCount)
                .plans(updatedActivePlans)
                .build();
    }

    /**
     * 查询当前用户近期用药提醒触发历史日志，并补充对应的药品名称
     *
     * @param userId 当前登录患者用户 ID
     * @param limit  返回条数上限（自动收敛在 1~50 之间）
     * @return 按创建时间倒序排列的提醒日志列表
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    public List<MedicationRemindLogVO> listRemindLogs(Long userId, int limit) {
        // 1、限制查询条数范围，按创建时间倒序读取本人近期触发记录
        int safeLimit = Math.min(50, Math.max(1, limit));
        List<MedicationRemindLog> logs = medicationRemindLogMapper.selectList(
                new LambdaQueryWrapper<MedicationRemindLog>()
                        .eq(MedicationRemindLog::getUserId, userId)
                        .orderByDesc(MedicationRemindLog::getCreatedAt)
                        .orderByDesc(MedicationRemindLog::getId)
                        .last("LIMIT " + safeLimit)
        );
        if (logs.isEmpty()) {
            return List.of();
        }

        // 2、提取关联计划 ID，批量查回对应的药品名称减少重复查询
        Set<Long> planIds = new LinkedHashSet<>();
        for (MedicationRemindLog item : logs) {
            if (item.getPlanId() != null) {
                planIds.add(item.getPlanId());
            }
        }

        Map<Long, String> drugNameMap = new HashMap<>();
        if (!planIds.isEmpty()) {
            List<MedicationPlan> plans = medicationPlanMapper.selectList(
                    new LambdaQueryWrapper<MedicationPlan>()
                            .eq(MedicationPlan::getUserId, userId)
                            .in(MedicationPlan::getId, planIds)
            );
            for (MedicationPlan plan : plans) {
                drugNameMap.put(plan.getId(), plan.getDrugName());
            }
        }

        // 3、组装并返回提醒日志视图列表
        List<MedicationRemindLogVO> result = new ArrayList<>(logs.size());
        for (MedicationRemindLog item : logs) {
            result.add(MedicationRemindLogVO.from(item, drugNameMap.get(item.getPlanId())));
        }
        return result;
    }

    /**
     * 扫描到达当前分钟点的有效用药计划并记录提醒日志（依托唯一约束保证同日同分只触发一次）
     *
     * @param now 当前扫描时间
     * @return 本次实际新写入的提醒日志条数
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Override
    public int scanAndDispatchDueReminders(LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        String currentHm = now.format(HH_MM_FORMATTER);

        // 1、查出已到开始服用日期、状态有效且开启了提醒的候选计划
        List<MedicationPlan> candidatePlans = medicationPlanMapper.selectList(
                new LambdaQueryWrapper<MedicationPlan>()
                        .eq(MedicationPlan::getStatus, MedicationPlanStatus.ACTIVE.name())
                        .eq(MedicationPlan::getRemindEnabled, 1)
                        .le(MedicationPlan::getStartDate, today)
        );

        int dispatchedCount = 0;
        String templateId = appProperties.getMedication().getWxTemplateId();
        boolean hasWxTemplate = templateId != null && !templateId.isBlank();

        for (MedicationPlan plan : candidatePlans) {
            // 2、若计划结束日期已过，顺便同步更新为已过期并跳过本轮提醒
            if (plan.getEndDate() != null && plan.getEndDate().isBefore(today)) {
                plan.setStatus(MedicationPlanStatus.EXPIRED.name());
                plan.setUpdatedAt(now);
                medicationPlanMapper.updateById(plan);
                continue;
            }
            if (!isDueOnDate(plan, today)) {
                continue;
            }
            List<String> times = parseTimes(plan.getRemindTimesJson());
            if (!times.contains(currentHm)) {
                continue;
            }

            // 3、按微信模板配置与用户授权状态决定触发通道和结果状态
            WxSubscribeStatus subStatus = WxSubscribeStatus.fromCode(plan.getWxSubscribeStatus());
            if (subStatus == null) {
                subStatus = WxSubscribeStatus.NOT_ASKED;
            }

            String channel;
            RemindSendStatus sendStatus;
            String failReason;
            LocalDateTime sentAt = null;

            if (hasWxTemplate && subStatus == WxSubscribeStatus.ACCEPTED) {
                channel = "WX_SUBSCRIBE";
                sendStatus = RemindSendStatus.SENT;
                failReason = "";
                sentAt = now;
            } else if (!hasWxTemplate) {
                channel = "IN_APP_MOCK";
                sendStatus = RemindSendStatus.SENT;
                failReason = "未配置正式微信订阅模板，已记录系统内提醒安排";
                sentAt = now;
            } else {
                channel = "WX_SUBSCRIBE";
                sendStatus = RemindSendStatus.SKIPPED;
                failReason = "用户未完成本次微信订阅消息授权（" + subStatus.getLabel() + "）";
            }

            // 4、写入触发日志；若同日同分已写入过则捕获唯一冲突并幂等跳过
            MedicationRemindLog remindLog = MedicationRemindLog.create(
                    plan.getId(),
                    plan.getUserId(),
                    today,
                    currentHm,
                    channel,
                    sendStatus,
                    failReason,
                    sentAt,
                    now
            );
            try {
                medicationRemindLogMapper.insert(remindLog);
                dispatchedCount += 1;
            } catch (DuplicateKeyException ignored) {
                // 同一计划同一日期时分已存在日志，直接忽略避免重复打扰用户
            }
        }
        return dispatchedCount;
    }

    /**
     * 判断指定用药计划在目标日期是否应该服药
     *
     * @param plan       用药计划实体
     * @param targetDate 目标日期
     * @return true 表示当日需服药，false 表示当日无需服药
     * @author xiaoqi
     * @date 2026-12-02
     */
    public boolean isDueOnDate(MedicationPlan plan, LocalDate targetDate) {
        if (plan == null || targetDate == null || plan.getStartDate() == null) {
            return false;
        }
        LocalDate start = plan.getStartDate();
        if (targetDate.isBefore(start)) {
            return false;
        }
        if (plan.getEndDate() != null && targetDate.isAfter(plan.getEndDate())) {
            return false;
        }

        MedicationFreqType freqType = MedicationFreqType.fromCode(plan.getFreqType());
        if (freqType == null) {
            return false;
        }

        long diffDays = ChronoUnit.DAYS.between(start, targetDate);
        return switch (freqType) {
            case DAILY -> true;
            case WEEKLY -> diffDays % 7 == 0;
            case MONTHLY -> matchesMonthlyDay(start, targetDate, 1);
            case CUSTOM -> matchesCustomCycle(plan, start, targetDate, diffDays);
        };
    }

    /**
     * 按自定义周期单位和步长判断目标日期是否命中服药日
     *
     * @param plan       用药计划实体
     * @param start      开始服用日期
     * @param targetDate 目标日期
     * @param diffDays   开始日期至目标日期相隔天数
     * @return true 表示命中自定义服药周期
     * @author xiaoqi
     * @date 2026-12-02
     */
    private boolean matchesCustomCycle(
            MedicationPlan plan,
            LocalDate start,
            LocalDate targetDate,
            long diffDays
    ) {
        int interval = plan.getFreqInterval() == null || plan.getFreqInterval() < 1
                ? 1
                : plan.getFreqInterval();
        MedicationFreqUnit unit = MedicationFreqUnit.fromCode(plan.getFreqUnit());
        if (unit == null) {
            unit = MedicationFreqUnit.DAY;
        }
        return switch (unit) {
            case DAY -> diffDays % interval == 0;
            case WEEK -> diffDays % (7L * interval) == 0;
            case MONTH -> matchesMonthlyDay(start, targetDate, interval);
        };
    }

    /**
     * 按月判断是否命中服药日（若起始日为 31 号而当月不足 31 天，则自动对齐至当月最后一天）
     *
     * @param start         开始服用日期
     * @param targetDate    目标日期
     * @param monthInterval 月份间隔步长
     * @return true 表示命中按月周期
     * @author xiaoqi
     * @date 2026-12-02
     */
    private boolean matchesMonthlyDay(LocalDate start, LocalDate targetDate, int monthInterval) {
        long monthsBetween = ChronoUnit.MONTHS.between(
                YearMonth.from(start),
                YearMonth.from(targetDate)
        );
        if (monthsBetween < 0 || monthsBetween % monthInterval != 0) {
            return false;
        }
        int expectedDay = Math.min(start.getDayOfMonth(), targetDate.lengthOfMonth());
        return targetDate.getDayOfMonth() == expectedDay;
    }

    /**
     * 校验计划存在且归属当前登录用户，禁止跨账号查看或操作他人用药记录
     *
     * @param userId 当前登录患者用户 ID
     * @param planId 用药计划 ID
     * @return 校验通过后的用药计划实体
     * @author xiaoqi
     * @date 2026-12-02
     */
    private MedicationPlan requireOwnedPlan(Long userId, Long planId) {
        MedicationPlan plan = medicationPlanMapper.selectById(planId);
        if (plan == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "用药记录不存在");
        }
        if (!Objects.equals(plan.getUserId(), userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问他人的用药记录");
        }
        return plan;
    }

    /**
     * 将提醒开关和微信订阅授权状态更新到计划实体上
     *
     * @param plan 待更新计划实体
     * @param dto  提醒设置参数
     * @param now  当前操作时间
     * @author xiaoqi
     * @date 2026-12-02
     */
    private void applyReminderUpdate(
            MedicationPlan plan,
            UpdateMedicationReminderDTO dto,
            LocalDateTime now
    ) {
        if (dto.getRemindEnabled() != null) {
            plan.setRemindEnabled(dto.getRemindEnabled() ? 1 : 0);
        }
        if (dto.getWxSubscribeStatus() != null && !dto.getWxSubscribeStatus().isBlank()) {
            WxSubscribeStatus subStatus = WxSubscribeStatus.fromCode(dto.getWxSubscribeStatus());
            if (subStatus == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "微信订阅授权状态值不合法");
            }
            plan.setWxSubscribeStatus(subStatus.name());
        }
        plan.setUpdatedAt(now);
    }

    /**
     * 校验并规范化前端提交的用药表单参数
     *
     * @param dto 前端表单参数
     * @return 清洗校验后的不可变参数载体
     * @author xiaoqi
     * @date 2026-12-02
     */
    private ValidatedMedicationInput validateAndNormalizeInput(SaveMedicationPlanDTO dto) {
        // 1、校验药品名与单次剂量非空
        String drugName = dto.getDrugName().trim();
        String dosage = dto.getDosage().trim();
        if (drugName.isEmpty() || dosage.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "药物名称与单次剂量不能为空");
        }

        // 2、解析起止日期，确保结束日期不早于开始日期
        LocalDate startDate = parseDateRequired(dto.getStartDate(), "开始用药日期格式有误，应为 yyyy-MM-dd");
        LocalDate endDate = null;
        if (dto.getEndDate() != null && !dto.getEndDate().isBlank()) {
            endDate = parseDateRequired(dto.getEndDate(), "结束用药日期格式有误，应为 yyyy-MM-dd");
            if (endDate.isBefore(startDate)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "结束日期不能早于开始日期");
            }
        }

        // 3、校验服用频率类型；非自定义频率统一归一步长为 1 并清除无效临时单位
        MedicationFreqType freqType = MedicationFreqType.fromCode(dto.getFreqType());
        if (freqType == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的服用频率类型");
        }

        int freqInterval;
        MedicationFreqUnit freqUnit;
        if (freqType == MedicationFreqType.CUSTOM) {
            if (dto.getFreqInterval() == null || dto.getFreqInterval() < 1 || dto.getFreqInterval() > 365) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "自定义频率间隔必须为 1~365 的正整数");
            }
            freqInterval = dto.getFreqInterval();
            freqUnit = dto.getFreqUnit() == null || dto.getFreqUnit().isBlank()
                    ? MedicationFreqUnit.DAY
                    : MedicationFreqUnit.fromCode(dto.getFreqUnit());
            if (freqUnit == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "自定义周期单位仅支持 DAY / WEEK / MONTH");
            }
        } else {
            freqInterval = 1;
            freqUnit = switch (freqType) {
                case WEEKLY -> MedicationFreqUnit.WEEK;
                case MONTHLY -> MedicationFreqUnit.MONTH;
                default -> MedicationFreqUnit.DAY;
            };
        }

        // 4、逐条校验时间点格式并去重排序
        Set<String> normalizedTimes = new LinkedHashSet<>();
        for (String rawTime : dto.getRemindTimes()) {
            if (rawTime == null) {
                continue;
            }
            String trimmed = rawTime.trim();
            if (!HH_MM_PATTERN.matcher(trimmed).matches()) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "服用时间格式必须为 HH:mm，如 08:00");
            }
            normalizedTimes.add(trimmed);
        }
        if (normalizedTimes.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请至少设置一个有效服用时间点");
        }
        List<String> sortedTimes = normalizedTimes.stream()
                .sorted(Comparator.naturalOrder())
                .toList();

        String remark = dto.getRemark() == null ? "" : dto.getRemark().trim();
        boolean remindEnabled = dto.getRemindEnabled() == null || dto.getRemindEnabled();

        return new ValidatedMedicationInput(
                drugName,
                dosage,
                startDate,
                endDate,
                freqType,
                freqInterval,
                freqUnit,
                sortedTimes,
                remark,
                remindEnabled
        );
    }

    /**
     * 解析必填日期字符串，格式不合法时抛出业务参数异常
     *
     * @param raw    日期文本
     * @param errMsg 格式不合法时的提示文案
     * @return 解析后的日期对象
     * @author xiaoqi
     * @date 2026-12-02
     */
    private LocalDate parseDateRequired(String raw, String errMsg) {
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, errMsg);
        }
    }

    /**
     * 计算用药计划在当前日期下的真实生效状态（优先停用，其次按结束日期判定是否已过期）
     *
     * @param plan  用药计划实体
     * @param today 当前日期
     * @return 生效中的计划状态枚举
     * @author xiaoqi
     * @date 2026-12-02
     */
    private MedicationPlanStatus resolveEffectiveStatus(MedicationPlan plan, LocalDate today) {
        if (MedicationPlanStatus.STOPPED.name().equalsIgnoreCase(plan.getStatus())) {
            return MedicationPlanStatus.STOPPED;
        }
        if (plan.getEndDate() != null && plan.getEndDate().isBefore(today)) {
            return MedicationPlanStatus.EXPIRED;
        }
        if (MedicationPlanStatus.EXPIRED.name().equalsIgnoreCase(plan.getStatus())) {
            return MedicationPlanStatus.EXPIRED;
        }
        return MedicationPlanStatus.ACTIVE;
    }

    /**
     * 在编辑保存时结合目标状态与新结束日期推导最终保存的计划状态
     *
     * @param currentRawStatus   原有计划状态
     * @param requestedRawStatus 本次请求切换的目标状态
     * @param endDate            新的结束日期
     * @param today              当前日期
     * @return 推导后的计划状态枚举
     * @author xiaoqi
     * @date 2026-12-02
     */
    private MedicationPlanStatus resolveUpdatedStatus(
            String currentRawStatus,
            String requestedRawStatus,
            LocalDate endDate,
            LocalDate today
    ) {
        if (requestedRawStatus != null && !requestedRawStatus.isBlank()) {
            MedicationPlanStatus reqStatus = MedicationPlanStatus.fromCode(requestedRawStatus);
            if (reqStatus == null || reqStatus == MedicationPlanStatus.EXPIRED) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "目标用药状态仅支持 ACTIVE 或 STOPPED");
            }
            if (reqStatus == MedicationPlanStatus.STOPPED) {
                return MedicationPlanStatus.STOPPED;
            }
            return endDate != null && endDate.isBefore(today)
                    ? MedicationPlanStatus.EXPIRED
                    : MedicationPlanStatus.ACTIVE;
        }
        if (MedicationPlanStatus.STOPPED.name().equalsIgnoreCase(currentRawStatus)) {
            return MedicationPlanStatus.STOPPED;
        }
        return endDate != null && endDate.isBefore(today)
                ? MedicationPlanStatus.EXPIRED
                : MedicationPlanStatus.ACTIVE;
    }

    /**
     * 将用药计划实体转换为前端展示视图对象，并计算今日是否应服药
     *
     * @param plan  用药计划实体
     * @param today 当前日期
     * @return 用药计划展示视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    private MedicationPlanVO toVO(MedicationPlan plan, LocalDate today) {
        MedicationPlanStatus effectiveStatus = resolveEffectiveStatus(plan, today);
        List<String> times = parseTimes(plan.getRemindTimesJson());
        boolean dueToday = effectiveStatus == MedicationPlanStatus.ACTIVE && isDueOnDate(plan, today);
        return MedicationPlanVO.from(plan, effectiveStatus, times, dueToday);
    }

    /**
     * 把服药时间点列表序列化为字符串，便于持久化与跨端读取
     *
     * @param times 排序后的服药时间点列表
     * @return 序列化后的时间点文本
     * @author xiaoqi
     * @date 2026-12-02
     */
    private String serializeTimes(List<String> times) {
        return objectMapper.writeValueAsString(times);
    }

    /**
     * 把保存的时间点文本解析回字符串列表，异常时降级返回空列表
     *
     * @param json 序列化的时间点文本
     * @return 解析后的时间点列表
     * @author xiaoqi
     * @date 2026-12-02
     */
    private List<String> parseTimes(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> list = objectMapper.readValue(json, STRING_LIST_TYPE);
            return list == null ? List.of() : list;
        } catch (Exception ex) {
            log.warn("解析用药提醒时间列表失败: {}", ex.getMessage());
            return List.of();
        }
    }

    /**
     * 校验清洗后的用药计划输入参数载体
     *
     * @param drugName      药品名称
     * @param dosage        单次剂量
     * @param startDate     开始日期
     * @param endDate       结束日期（可空）
     * @param freqType      频率类型
     * @param freqInterval  周期间隔步长
     * @param freqUnit      周期单位
     * @param remindTimes   已排序的提醒时间点
     * @param remark        服药备注
     * @param remindEnabled 是否开启提醒
     * @author xiaoqi
     * @date 2026-12-02
     */
    private record ValidatedMedicationInput(
            String drugName,
            String dosage,
            LocalDate startDate,
            LocalDate endDate,
            MedicationFreqType freqType,
            int freqInterval,
            MedicationFreqUnit freqUnit,
            List<String> remindTimes,
            String remark,
            boolean remindEnabled
    ) {
    }
}
