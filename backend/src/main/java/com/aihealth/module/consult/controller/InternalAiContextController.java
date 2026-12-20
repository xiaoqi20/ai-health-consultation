package com.aihealth.module.consult.controller;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.common.result.Result;
import com.aihealth.config.AppProperties;
import com.aihealth.module.consult.vo.InternalAiContextVO.CareResourcesContextVO;
import com.aihealth.module.consult.vo.InternalAiContextVO.ExpertItem;
import com.aihealth.module.consult.vo.InternalAiContextVO.HealthMetricsContextVO;
import com.aihealth.module.consult.vo.InternalAiContextVO.HistoryDocItem;
import com.aihealth.module.consult.vo.InternalAiContextVO.HistoryDocsContextVO;
import com.aihealth.module.consult.vo.InternalAiContextVO.HospitalItem;
import com.aihealth.module.consult.vo.InternalAiContextVO.MedicationItem;
import com.aihealth.module.consult.vo.InternalAiContextVO.MedicationsContextVO;
import com.aihealth.module.consult.vo.InternalAiContextVO.MetricSnapshotItem;
import com.aihealth.module.consult.vo.InternalAiContextVO.WarningSnapshotItem;
import com.aihealth.module.expert.service.ExpertService;
import com.aihealth.module.expert.service.HospitalService;
import com.aihealth.module.expert.vo.ExpertSummaryVO;
import com.aihealth.module.expert.vo.HospitalListVO;
import com.aihealth.module.health.service.HealthDataService;
import com.aihealth.module.health.vo.HealthWarningVO;
import com.aihealth.module.health.vo.RealtimeHealthVO;
import com.aihealth.module.library.service.HealthLibraryService;
import com.aihealth.module.library.vo.HealthDocDetailVO;
import com.aihealth.module.library.vo.HealthDocVO;
import com.aihealth.module.medication.service.MedicationService;
import com.aihealth.module.medication.vo.MedicationListVO;
import com.aihealth.module.profile.service.HealthProfileService;
import com.aihealth.module.profile.vo.HealthArchiveVO;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.constraints.Positive;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 仅供内网 AI 服务受限只读工具回调的上下文聚合控制器（fail-closed 令牌校验 + 二次档案授权守卫）
 *
 * @author xiaoqi
 * @date 2026-12-20
 */
@Hidden
@RestController
@RequestMapping("/internal/ai/context")
public class InternalAiContextController {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";
    private static final int MAX_METRICS = 6;
    private static final int MAX_WARNINGS = 5;
    private static final int MAX_MEDICATIONS = 8;
    private static final int MAX_HISTORY_DOCS = 3;
    private static final int MAX_SUMMARY_CHARS = 300;
    private static final int MAX_CARE_ITEMS = 3;

    private final AppProperties appProperties;
    private final HealthProfileService healthProfileService;
    private final HealthDataService healthDataService;
    private final MedicationService medicationService;
    private final HealthLibraryService healthLibraryService;
    private final ExpertService expertService;
    private final HospitalService hospitalService;

    public InternalAiContextController(
            AppProperties appProperties,
            HealthProfileService healthProfileService,
            HealthDataService healthDataService,
            MedicationService medicationService,
            HealthLibraryService healthLibraryService,
            ExpertService expertService,
            HospitalService hospitalService
    ) {
        this.appProperties = appProperties;
        this.healthProfileService = healthProfileService;
        this.healthDataService = healthDataService;
        this.medicationService = medicationService;
        this.healthLibraryService = healthLibraryService;
        this.expertService = expertService;
        this.hospitalService = hospitalService;
    }

    /**
     * 查询患者近期有效体征指标快照与健康预警摘要
     *
     * @param token  内部共享鉴权令牌
     * @param userId 目标患者用户标识（由 AI 服务可信上下文强注入）
     * @return 脱敏体征与预警上下文视图
     * @author xiaoqi
     * @date 2026-12-20
     */
    @GetMapping("/health-metrics")
    public Result<HealthMetricsContextVO> getHealthMetrics(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String token,
            @RequestParam("userId") @Positive(message = "用户 ID 必须为正整数") Long userId
    ) {
        verifyInternalToken(token);
        if (!isProfileAuthorized(userId)) {
            return Result.ok(new HealthMetricsContextVO(false, 0, List.of(), List.of()));
        }

        RealtimeHealthVO realtime = healthDataService.getRealtimeHealth(userId);
        List<MetricSnapshotItem> metrics = (realtime == null || realtime.metrics() == null)
                ? List.of()
                : realtime.metrics().stream()
                        .filter(m -> m != null && m.hasData())
                        .limit(MAX_METRICS)
                        .map(m -> new MetricSnapshotItem(
                                nullToEmpty(m.metricType()),
                                nullToEmpty(m.metricLabel()),
                                nullToEmpty(m.displayValue()),
                                nullToEmpty(m.unit()),
                                nullToEmpty(m.trendLabel()),
                                nullToEmpty(m.measuredAt())
                        ))
                        .toList();

        PageVO<HealthWarningVO> warningPage = healthDataService.pageWarnings(userId, 1, MAX_WARNINGS, null);
        List<WarningSnapshotItem> warnings = (warningPage == null || warningPage.list() == null)
                ? List.of()
                : warningPage.list().stream()
                        .limit(MAX_WARNINGS)
                        .map(w -> new WarningSnapshotItem(
                                nullToEmpty(w.metricLabel()),
                                nullToEmpty(w.riskLevelLabel()),
                                nullToEmpty(w.title()),
                                nullToEmpty(w.triggerValue()),
                                nullToEmpty(w.triggeredAt())
                        ))
                        .toList();

        int unreadCount = realtime == null ? 0 : realtime.unreadWarningCount();
        return Result.ok(new HealthMetricsContextVO(true, unreadCount, metrics, warnings));
    }

    /**
     * 查询患者当前在服药物清单摘要
     *
     * @param token  内部共享鉴权令牌
     * @param userId 目标患者用户标识
     * @return 脱敏在服药物上下文视图
     * @author xiaoqi
     * @date 2026-12-20
     */
    @GetMapping("/medications")
    public Result<MedicationsContextVO> getMedications(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String token,
            @RequestParam("userId") @Positive(message = "用户 ID 必须为正整数") Long userId
    ) {
        verifyInternalToken(token);
        if (!isProfileAuthorized(userId)) {
            return Result.ok(new MedicationsContextVO(false, 0L, List.of()));
        }

        MedicationListVO listVO = medicationService.listPlans(userId, "ACTIVE");
        List<MedicationItem> items = (listVO == null || listVO.list() == null)
                ? List.of()
                : listVO.list().stream()
                        .limit(MAX_MEDICATIONS)
                        .map(p -> new MedicationItem(
                                nullToEmpty(p.drugName()),
                                nullToEmpty(p.dosage()),
                                nullToEmpty(p.startDate()),
                                nullToEmpty(p.endDate())
                        ))
                        .toList();
        long activeCount = listVO == null ? 0L : listVO.activeCount();
        return Result.ok(new MedicationsContextVO(true, activeCount, items));
    }

    /**
     * 检索患者本人已完成解析的历史健康资料摘要
     *
     * @param token   内部共享鉴权令牌
     * @param userId  目标患者用户标识
     * @param keyword 可选关键词
     * @return 脱敏历史资料摘要视图
     * @author xiaoqi
     * @date 2026-12-20
     */
    @GetMapping("/history-docs")
    public Result<HistoryDocsContextVO> getHistoryDocs(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String token,
            @RequestParam("userId") @Positive(message = "用户 ID 必须为正整数") Long userId,
            @RequestParam(value = "keyword", required = false) String keyword
    ) {
        verifyInternalToken(token);
        if (!isProfileAuthorized(userId)) {
            return Result.ok(new HistoryDocsContextVO(false, List.of()));
        }

        String normalizedKeyword = normalizeBlankToNull(keyword);
        PageVO<HealthDocVO> docPage = healthLibraryService.listDocs(userId, normalizedKeyword, null, null, 1, 5);
        List<HistoryDocItem> items = new ArrayList<>();
        if (docPage != null && docPage.list() != null) {
            for (HealthDocVO doc : docPage.list()) {
                if (doc == null || !"PARSED".equalsIgnoreCase(doc.ocrStatus())) {
                    continue;
                }
                HealthDocDetailVO detail = healthLibraryService.getDocDetail(userId, doc.id());
                String rawSummary = (detail != null && detail.ocrText() != null && !detail.ocrText().isBlank())
                        ? detail.ocrText()
                        : doc.remark();
                items.add(new HistoryDocItem(
                        doc.id(),
                        nullToEmpty(doc.title()),
                        nullToEmpty(doc.docTypeLabel()),
                        nullToEmpty(doc.visitDate()),
                        truncate(rawSummary, MAX_SUMMARY_CHARS)
                ));
                if (items.size() >= MAX_HISTORY_DOCS) {
                    break;
                }
            }
        }
        return Result.ok(new HistoryDocsContextVO(true, items));
    }

    /**
     * 查询公开推荐专家与医院目录（不依赖个人健康档案授权）
     *
     * @param token      内部共享鉴权令牌
     * @param department 可选科室筛选
     * @param keyword    可选关键词
     * @param city       可选城市筛选
     * @return 公共医疗资源推荐视图
     * @author xiaoqi
     * @date 2026-12-20
     */
    @GetMapping("/care-resources")
    public Result<CareResourcesContextVO> getCareResources(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String token,
            @RequestParam(value = "department", required = false) String department,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "city", required = false) String city
    ) {
        verifyInternalToken(token);
        String deptParam = normalizeBlankToNull(department);
        String kwParam = normalizeBlankToNull(keyword);
        String cityParam = normalizeBlankToNull(city);

        PageVO<ExpertSummaryVO> expertPage = expertService.listExperts(
                cityParam, deptParam, null, kwParam, 1, MAX_CARE_ITEMS);
        // 细科室或长症状关键词无命中时，自动回退为预置大科再查，仍为空则放宽筛选兜底返回
        if (isEmptyPage(expertPage) && (deptParam != null || kwParam != null)) {
            String broadDept = resolveBroadDepartment(deptParam);
            if (broadDept != null) {
                expertPage = expertService.listExperts(cityParam, broadDept, null, null, 1, MAX_CARE_ITEMS);
            }
            if (isEmptyPage(expertPage)) {
                expertPage = expertService.listExperts(cityParam, null, null, null, 1, MAX_CARE_ITEMS);
            }
        }
        List<ExpertItem> experts = (expertPage == null || expertPage.list() == null)
                ? List.of()
                : expertPage.list().stream()
                        .limit(MAX_CARE_ITEMS)
                        .map(e -> new ExpertItem(
                                e.id(),
                                nullToEmpty(e.name()),
                                nullToEmpty(e.title()),
                                nullToEmpty(e.department()),
                                nullToEmpty(e.hospitalName()),
                                nullToEmpty(e.city())
                        ))
                        .toList();

        HospitalListVO hospitalList = hospitalService.listNearbyHospitals(
                null, null, cityParam, kwParam, 1, MAX_CARE_ITEMS);
        if ((hospitalList == null || hospitalList.list() == null || hospitalList.list().isEmpty())
                && kwParam != null) {
            hospitalList = hospitalService.listNearbyHospitals(null, null, cityParam, null, 1, MAX_CARE_ITEMS);
        }
        List<HospitalItem> hospitals = (hospitalList == null || hospitalList.list() == null)
                ? List.of()
                : hospitalList.list().stream()
                        .limit(MAX_CARE_ITEMS)
                        .map(h -> new HospitalItem(
                                h.id(),
                                nullToEmpty(h.name()),
                                nullToEmpty(h.levelTag()),
                                nullToEmpty(h.city()),
                                nullToEmpty(h.address())
                        ))
                        .toList();

        return Result.ok(new CareResourcesContextVO(experts, hospitals));
    }

    private static boolean isEmptyPage(PageVO<?> page) {
        return page == null || page.list() == null || page.list().isEmpty();
    }

    /**
     * 将细科室名称归一化为预置专家大科分类，避免“心血管内科”等细名无法命中“内科”
     *
     * @param department 原始科室筛选词
     * @return 归一化大科名称（无法映射时返回 null）
     * @author xiaoqi
     * @date 2026-12-20
     */
    private static String resolveBroadDepartment(String department) {
        if (department == null || department.isBlank()) {
            return null;
        }
        if (department.contains("中医")) {
            return "中医科";
        }
        if (department.contains("内科")) {
            return "内科";
        }
        if (department.contains("外科")) {
            return "外科";
        }
        if (department.contains("妇产")) {
            return "妇产科";
        }
        if (department.contains("儿科")) {
            return "儿科";
        }
        if (department.contains("皮肤")) {
            return "皮肤科";
        }
        if (department.contains("眼科")) {
            return "眼科";
        }
        return null;
    }

    /**
     * 常量时间校验内部共享令牌，服务端未配置密钥时按 fail-closed 拒绝所有请求
     *
     * @param token 请求头携带的内部令牌
     * @author xiaoqi
     * @date 2026-12-20
     */
    private void verifyInternalToken(String token) {
        String configured = appProperties.getAi() == null ? null : appProperties.getAi().getInternalToken();
        if (configured == null || configured.isBlank() || token == null || token.isBlank()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "内部鉴权令牌无效或未配置");
        }
        byte[] expectedBytes = configured.trim().getBytes(StandardCharsets.UTF_8);
        byte[] actualBytes = token.trim().getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "内部鉴权令牌无效或未配置");
        }
    }

    /**
     * 二次校验患者是否已显式授权 AI 读取本人健康档案与历史数据
     *
     * @param userId 目标患者用户标识
     * @return true 表示允许读取，false 表示拒绝并返回空视图
     * @author xiaoqi
     * @date 2026-12-20
     */
    private boolean isProfileAuthorized(Long userId) {
        HealthArchiveVO archive = healthProfileService.getHealthArchive(userId);
        return archive != null && archive.basicInfo() != null && archive.basicInfo().aiReadAuthorized();
    }

    private static String normalizeBlankToNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim();
    }

    private static String nullToEmpty(String raw) {
        return raw == null ? "" : raw;
    }

    private static String truncate(String raw, int maxLen) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen) + "...";
    }
}
