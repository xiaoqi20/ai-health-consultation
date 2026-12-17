package com.aihealth.module.consult.client;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.config.AppProperties;
import com.aihealth.module.consult.enums.ConsultReplyType;
import com.aihealth.module.consult.vo.ConsultReferenceVO;
import com.aihealth.module.consult.vo.ConsultSummaryCardVO;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * AI 问诊内部网关客户端：通过 RestClient 代理调用 Python ai-service，并在 mock 或降级场景提供合规安全兜底
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Slf4j
@Component
public class AiConsultGatewayClient {

    /** 统一医疗安全免责声明（每次 AI 回复与降级模板都会附带） */
    public static final String STANDARD_DISCLAIMER =
            "以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。";

    /** 急危重症独立警示文案 */
    public static final String HIGH_RISK_URGENT_NOTICE =
            "检测到急危重症风险提示词，请立即前往附近医院急诊或拨打 120 急救！";

    /** 急危重症关键词清单：用户提问包含任意词时，触发独立醒目的线下急诊提醒 */
    private static final List<String> URGENT_KEYWORDS = List.of(
            "胸痛", "胸闷", "呼吸困难", "喘不上气", "昏迷",
            "意识模糊", "抽搐", "咯血", "大出血", "剧烈头痛",
            "持续高热", "休克"
    );

    /** 主动请求结构化分析的意图关键词 */
    private static final List<String> EXPLICIT_ANALYSIS_MARKERS = List.of(
            "综合分析", "全面分析", "帮我分析", "系统分析", "分析一下",
            "梳理一下", "帮我梳理", "重新总结", "整理成建议", "评估一下"
    );

    /** 结合个人健康数据/档案分析的关键词 */
    private static final List<String> PERSONAL_DATA_MARKERS = List.of(
            "血压", "血糖", "血脂", "心率", "体温", "档案", "慢病", "病史", "体检", "指标", "记录"
    );

    /** 症状细节维度特征词 */
    private static final List<String> SYMPTOM_DETAIL_MARKERS = List.of(
            "天", "周", "月", "小时", "分钟", "开始", "持续", "反复",
            "伴有", "伴随", "同时", "还", "发烧", "发热", "恶心", "呕吐", "头晕", "咳嗽", "℃", "度"
    );

    private final RestClient aiServiceRestClient;
    private final AppProperties appProperties;

    public AiConsultGatewayClient(
            @Qualifier("aiServiceRestClient") RestClient aiServiceRestClient,
            AppProperties appProperties
    ) {
        this.aiServiceRestClient = aiServiceRestClient;
        this.appProperties = appProperties;
    }

    /**
     * 执行 AI 问诊推理（Java 层仅负责网关代理与异常安全降级，严禁直连大模型或执行向量检索）
     *
     * @param request 脱敏后的问诊上下文请求
     * @return 合规结构化答复结果
     * @author xiaoqi
     * @date 2026-12-01
     */
    public AiConsultGatewayResponse consult(AiConsultGatewayRequest request) {
        String provider = appProperties.getAi().getProvider();
        boolean useMock = provider == null || provider.isBlank() || "mock".equalsIgnoreCase(provider.trim());
        if (useMock) {
            return buildLocalSafeReply(request, "mock", false);
        }

        String targetPath = "RECORD_ANALYSIS".equalsIgnoreCase(request.sessionType())
                ? "/internal/ai/analyze-record"
                : "/internal/ai/consult";
        try {
            // 只读推理具备幂等性：瞬时故障（网络抖动、异常响应类型等）允许快速重试一次
            AiConsultGatewayResponse remote = callRemoteWithRetry(request, targetPath);
            if (remote != null && remote.answerText() != null && !remote.answerText().isBlank()) {
                return normalizeRemoteResponse(remote);
            }
            log.warn("ai-service 返回正文为空，按配置执行降级: userId={}", request.userId());
        } catch (Exception ex) {
            log.warn("调用 ai-service 失败: userId={}, reason={}", request.userId(), ex.getMessage());
            if (!appProperties.getAi().isFallbackEnabled()) {
                throw new BusinessException(ErrorCode.INTERNAL_ERROR, "AI 健康助手响应超时或暂不可用，请稍后重试");
            }
        }

        if (!appProperties.getAi().isFallbackEnabled()) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "AI 健康助手暂不可用，请稍后重试");
        }
        return buildLocalSafeReply(request, "fallback", true);
    }

    /**
     * 构造流式链路上游不可用时的安全降级模板响应（不调用远端模型）
     *
     * @param request 脱敏后的问诊上下文请求
     * @return 标记降级的合规文本响应
     * @author xiaoqi
     * @date 2026-12-16
     */
    public AiConsultGatewayResponse fallback(AiConsultGatewayRequest request) {
        return buildLocalSafeReply(request, "fallback", true);
    }

    /**
     * 调用 ai-service，首次失败后对可重试错误快速重试一次（4xx 配置类错误不重试）
     *
     * @param request    问诊请求上下文
     * @param targetPath 目标内部接口路径
     * @return 远端结构化响应
     * @author xiaoqi
     * @date 2026-12-07
     */
    private AiConsultGatewayResponse callRemoteWithRetry(AiConsultGatewayRequest request, String targetPath) {
        try {
            return callRemote(request, targetPath);
        } catch (RestClientResponseException ex) {
            // 内部令牌不匹配、参数错误等 4xx 属于配置问题，重试没有意义
            if (ex.getStatusCode().is4xxClientError()) {
                throw ex;
            }
            log.warn("调用 ai-service 失败（将重试一次）: userId={}, status={}",
                    request.userId(), ex.getStatusCode().value());
        } catch (Exception ex) {
            log.warn("调用 ai-service 失败（将重试一次）: userId={}, reason={}", request.userId(), ex.getMessage());
        }
        return callRemote(request, targetPath);
    }

    /**
     * 执行单次 ai-service HTTP 调用，并强制要求 JSON 响应类型
     *
     * @param request    问诊请求上下文
     * @param targetPath 目标内部接口路径
     * @return 远端结构化响应
     * @author xiaoqi
     * @date 2026-12-07
     */
    private AiConsultGatewayResponse callRemote(AiConsultGatewayRequest request, String targetPath) {
        return aiServiceRestClient.post()
                .uri(targetPath)
                .accept(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(AiConsultGatewayResponse.class);
    }

    /**
     * 规范化远端响应的回复类型、独立紧急提醒与可空分析卡片，杜绝普通问答附带冗余红框或结构错位
     *
     * @param remote 远端原始结构化响应
     * @return 规范化后的安全响应
     * @author xiaoqi
     * @date 2026-12-15
     */
    private AiConsultGatewayResponse normalizeRemoteResponse(AiConsultGatewayResponse remote) {
        String rawUrgent = remote.urgentNotice() == null ? "" : remote.urgentNotice().trim();
        ConsultReplyType replyType = ConsultReplyType.resolveOrFallback(
                remote.replyType(),
                remote.summaryCard(),
                rawUrgent
        );
        String disclaimer = (remote.disclaimer() == null || remote.disclaimer().isBlank())
                ? STANDARD_DISCLAIMER
                : remote.disclaimer().trim();

        if (replyType == ConsultReplyType.URGENT) {
            String urgentText = !rawUrgent.isBlank()
                    ? rawUrgent
                    : (remote.summaryCard() != null && remote.summaryCard().urgentNotice() != null
                            && !remote.summaryCard().urgentNotice().isBlank()
                            ? remote.summaryCard().urgentNotice().trim()
                            : HIGH_RISK_URGENT_NOTICE);
            return new AiConsultGatewayResponse(
                    ConsultReplyType.URGENT.name(),
                    remote.answerText().trim(),
                    null,
                    urgentText,
                    disclaimer,
                    remote.provider(),
                    remote.degraded()
            );
        }

        if (replyType == ConsultReplyType.ANALYSIS) {
            if (remote.summaryCard() == null) {
                return new AiConsultGatewayResponse(
                        ConsultReplyType.TEXT.name(),
                        remote.answerText().trim(),
                        null,
                        "",
                        disclaimer,
                        remote.provider(),
                        remote.degraded()
                );
            }
            ConsultSummaryCardVO rawCard = remote.summaryCard();
            ConsultSummaryCardVO cleanCard = new ConsultSummaryCardVO(
                    rawCard.title(),
                    rawCard.focusPoints() == null ? List.of() : rawCard.focusPoints(),
                    rawCard.references() == null ? List.of() : rawCard.references(),
                    rawCard.nextStepActions() == null ? List.of() : rawCard.nextStepActions(),
                    rawCard.visitAdvice() == null ? "" : rawCard.visitAdvice().trim(),
                    ""
            );
            return new AiConsultGatewayResponse(
                    ConsultReplyType.ANALYSIS.name(),
                    remote.answerText().trim(),
                    cleanCard,
                    "",
                    disclaimer,
                    remote.provider(),
                    remote.degraded()
            );
        }

        return new AiConsultGatewayResponse(
                replyType.name(),
                remote.answerText().trim(),
                null,
                "",
                disclaimer,
                remote.provider(),
                remote.degraded()
        );
    }

    /**
     * 构建确定性医疗安全参考模板（仅基于已授权/已上传的明确资料，绝不编造确诊结论或虚构概率）
     */
    private AiConsultGatewayResponse buildLocalSafeReply(
            AiConsultGatewayRequest request,
            String providerTag,
            boolean degraded
    ) {
        String question = request.question() == null ? "" : request.question().trim();
        boolean urgent = containsUrgentSignal(question);

        // 1、急危重症短路：最高优先级，不受会话模式限制，独立返回醒目安全提醒
        if (urgent) {
            String urgentAnswer = "您描述的症状包含需要优先线下排查的风险信号，请避免独自等待、剧烈活动或自行驾车，"
                    + "建议立即前往附近医院急诊科或拨打 120 获取专业医疗急救评估；"
                    + "条件允许时可携带既往病历及近期在服药物清单。";
            return new AiConsultGatewayResponse(
                    ConsultReplyType.URGENT.name(),
                    urgentAnswer,
                    null,
                    HIGH_RISK_URGENT_NOTICE,
                    STANDARD_DISCLAIMER,
                    providerTag,
                    degraded
            );
        }

        // 2、远端异常降级路径：只返回纯文本提示，不输出伪造卡片
        if (degraded) {
            String fallbackText = "当前智能分析服务暂不可用或响应超时，为避免提供不完整信息，本次暂未生成结构化健康分析。"
                    + "建议您稍后重试；如身体存在明显不适或持续加重，请及时前往医疗机构线下就诊。";
            return new AiConsultGatewayResponse(
                    ConsultReplyType.TEXT.name(),
                    fallbackText,
                    null,
                    "",
                    STANDARD_DISCLAIMER,
                    providerTag,
                    true
            );
        }

        // 3、严格按本次实际传入的已授权信息构造引用溯源列表
        List<ConsultReferenceVO> references = collectAuthorizedReferences(request);
        String sessionType = request.sessionType() == null ? "GENERAL_QA" : request.sessionType().trim().toUpperCase();
        boolean hasDocs = request.libraryDocs() != null && !request.libraryDocs().isEmpty();
        boolean hasFiles = request.uploadedFiles() != null && !request.uploadedFiles().isEmpty();
        boolean hasProfile = request.profileSummary() != null && request.profileSummary().hasMeaningfulContent();

        // 4、病历分析分支：无资料时先引导补充，有资料时返回病历梳理卡片
        if ("RECORD_ANALYSIS".equals(sessionType)) {
            if (!hasDocs && !hasFiles) {
                return new AiConsultGatewayResponse(
                        ConsultReplyType.CLARIFICATION.name(),
                        "当前尚未关联需要分析的病历或检查报告。请点击左下角上传清晰的检查单/报告，或从健康资料库选择记录后再发送。",
                        null,
                        "",
                        STANDARD_DISCLAIMER,
                        providerTag,
                        false
                );
            }
            StringBuilder answer = new StringBuilder();
            answer.append("已围绕您的健康问题“").append(abbreviate(question, 40)).append("”对关联病历资料完成参考梳理。");
            if (!references.isEmpty()) {
                String refNames = references.stream()
                        .map(ConsultReferenceVO::title)
                        .filter(Objects::nonNull)
                        .reduce((a, b) -> a + "、" + b)
                        .orElse("");
                answer.append("本次纳入参考：").append(refNames).append("。");
            }
            if (hasFiles) {
                answer.append("附件具体检验数值与影像结论需由接诊医生结合报告原件评估。");
            }
            List<String> focusPoints = new ArrayList<>();
            focusPoints.add("复诊时请按时间顺序携带完整化验单、报告或胶片原件供医生对比评估");
            focusPoints.add("记录异常指标伴随的日常症状、用药清单及既往检查变化趋势");
            if (hasProfile && request.profileSummary().allergies() != null
                    && !request.profileSummary().allergies().isEmpty()) {
                focusPoints.add("您档案中记录有过敏史（"
                        + String.join("、", request.profileSummary().allergies())
                        + "），复诊或用药前请主动告知医生与药师");
            }
            ConsultSummaryCardVO card = new ConsultSummaryCardVO(
                    "病历资料参考梳理",
                    focusPoints,
                    references,
                    List.of("NEARBY_HOSPITAL", "EXP_CONSULT"),
                    "涉及临界值或持续异常项目，建议预约对应专科门诊由接诊医生结合原件评估。",
                    ""
            );
            return new AiConsultGatewayResponse(
                    ConsultReplyType.ANALYSIS.name(),
                    answer.toString(),
                    card,
                    "",
                    STANDARD_DISCLAIMER,
                    providerTag,
                    false
            );
        }

        // 5、症状分析分支：信息不足先追问，信息相对充分后形成阶段性健康参考分析卡片
        boolean explicitAnalysis = hasAnyMarker(question, EXPLICIT_ANALYSIS_MARKERS);
        if ("SYMPTOM_ANALYSIS".equals(sessionType)) {
            if (!explicitAnalysis && !isSymptomInfoSufficient(question, request.history())) {
                String clarifyText = "为了更准确地帮您梳理当前症状，想先进一步了解以下情况：\n"
                        + "1. 这个不适是从什么时候开始的？持续还是阵发？\n"
                        + "2. 具体是哪个部位不舒服，程度如何？\n"
                        + "3. 是否伴随发热、头晕、恶心等其他表现或明显诱因？";
                return new AiConsultGatewayResponse(
                        ConsultReplyType.CLARIFICATION.name(),
                        clarifyText,
                        null,
                        "",
                        STANDARD_DISCLAIMER,
                        providerTag,
                        false
                );
            }
            return buildAnalysisMockReply(request, question, references, true, providerTag);
        }

        // 6、普通问一问分支：默认纯对话回复，仅明确请求分析或结合已授权档案/资料分析时生成卡片
        boolean personalDataAnalysis = (hasProfile || hasDocs || hasFiles)
                && (explicitAnalysis || hasAnyMarker(question, PERSONAL_DATA_MARKERS));
        if (explicitAnalysis || personalDataAnalysis) {
            return buildAnalysisMockReply(request, question, references, explicitAnalysis, providerTag);
        }

        StringBuilder plainAnswer = new StringBuilder();
        plainAnswer.append("针对您咨询的“").append(abbreviate(question, 40)).append("”：");
        if (hasProfile && request.profileSummary().allergies() != null && !request.profileSummary().allergies().isEmpty()) {
            plainAnswer.append("（已结合您授权档案中的过敏史：")
                    .append(String.join("、", request.profileSummary().allergies()))
                    .append("）");
        }
        plainAnswer.append("日常建议结合自身既往体质、饮食耐受情况及观察变化综合判断；若伴有明显不适或持续加重，请及时咨询专业医师。");

        return new AiConsultGatewayResponse(
                ConsultReplyType.TEXT.name(),
                plainAnswer.toString(),
                null,
                "",
                STANDARD_DISCLAIMER,
                providerTag,
                false
        );
    }

    private AiConsultGatewayResponse buildAnalysisMockReply(
            AiConsultGatewayRequest request,
            String question,
            List<ConsultReferenceVO> references,
            boolean needMedicalGuidance,
            String providerTag
    ) {
        StringBuilder answer = new StringBuilder();
        answer.append("根据您目前提供的信息，为您梳理了以下健康参考内容（围绕“")
                .append(abbreviate(question, 36))
                .append("”）。");
        if (!references.isEmpty()) {
            String refNames = references.stream()
                    .map(ConsultReferenceVO::title)
                    .filter(Objects::nonNull)
                    .reduce((a, b) -> a + "、" + b)
                    .orElse("");
            answer.append("本次参考了您明确授权提供的信息（").append(refNames).append("）。");
        }

        List<String> focusPoints = new ArrayList<>();
        focusPoints.add("记录主要不适的起始时间、部位变化及伴随表现");
        if (request.profileSummary() != null
                && request.profileSummary().allergies() != null
                && !request.profileSummary().allergies().isEmpty()) {
            focusPoints.add("您档案中记录有过敏史（"
                    + String.join("、", request.profileSummary().allergies())
                    + "），用药前请主动告知医生与药师");
        } else {
            focusPoints.add("注意休息与合理补水，使用非处方药前先核对说明书成分与禁忌");
        }

        List<String> actions = needMedicalGuidance
                ? List.of("NEARBY_HOSPITAL", "EXP_CONSULT")
                : List.of("EXP_CONSULT");
        String visitAdvice = needMedicalGuidance
                ? "如症状持续超过 3 天未见好转或反复加重，建议预约相关科室面诊评估。"
                : "";

        ConsultSummaryCardVO summaryCard = new ConsultSummaryCardVO(
                "健康参考分析",
                focusPoints,
                references,
                actions,
                visitAdvice,
                ""
        );
        return new AiConsultGatewayResponse(
                ConsultReplyType.ANALYSIS.name(),
                answer.toString(),
                summaryCard,
                "",
                STANDARD_DISCLAIMER,
                providerTag,
                false
        );
    }

    private List<ConsultReferenceVO> collectAuthorizedReferences(AiConsultGatewayRequest request) {
        List<ConsultReferenceVO> references = new ArrayList<>();
        if (request.libraryDocs() != null) {
            for (AiConsultGatewayRequest.DocContext doc : request.libraryDocs()) {
                references.add(new ConsultReferenceVO("LIBRARY_DOC", doc.docId(), doc.title()));
            }
        }
        if (request.uploadedFiles() != null) {
            for (AiConsultGatewayRequest.FileContext file : request.uploadedFiles()) {
                references.add(new ConsultReferenceVO("UPLOAD_FILE", file.fileId(), file.fileName()));
            }
        }
        if (request.profileSummary() != null && request.profileSummary().hasMeaningfulContent()) {
            references.add(new ConsultReferenceVO("PROFILE", null, buildProfileRefTitle(request.profileSummary())));
        }
        return references;
    }

    private boolean isSymptomInfoSufficient(String question, List<AiConsultGatewayRequest.HistoryItem> history) {
        long userHistoryCount = history == null ? 0L : history.stream()
                .filter(item -> item != null && "user".equalsIgnoreCase(item.role())
                        && item.content() != null && !item.content().isBlank())
                .count();
        long detailHits = SYMPTOM_DETAIL_MARKERS.stream().filter(question::contains).count();
        if (userHistoryCount >= 1 && (detailHits >= 1 || question.length() >= 12)) {
            return true;
        }
        return detailHits >= 2 || question.length() >= 28;
    }

    private boolean hasAnyMarker(String text, List<String> markers) {
        if (text == null || text.isBlank()) {
            return false;
        }
        return markers.stream().anyMatch(text::contains);
    }

    private boolean containsUrgentSignal(String text) {
        if (text.isBlank()) {
            return false;
        }
        return URGENT_KEYWORDS.stream().anyMatch(text::contains);
    }

    private String buildProfileRefTitle(AiConsultGatewayRequest.ProfileSummary profile) {
        List<String> tags = new ArrayList<>();
        long allergyCount = countNonBlank(profile.allergies());
        long chronicCount = countNonBlank(profile.chronicDiseases());
        long familyCount = countNonBlank(profile.familyHistories());
        if (allergyCount > 0) {
            tags.add("过敏史 " + allergyCount + " 项");
        }
        if (chronicCount > 0) {
            tags.add("慢病史 " + chronicCount + " 项");
        }
        if (familyCount > 0) {
            tags.add("家族史 " + familyCount + " 项");
        }
        if (tags.isEmpty()) {
            return "本人健康档案（已授权参考）";
        }
        return "本人健康档案（" + String.join("、", tags) + "）";
    }

    /**
     * 统计字符串列表中非空且非纯空白的有效条目数
     *
     * @param items 待统计字符串列表
     * @return 有效条目数量
     * @author xiaoqi
     * @date 2026-12-07
     */
    private long countNonBlank(List<String> items) {
        if (items == null || items.isEmpty()) {
            return 0L;
        }
        return items.stream().filter(item -> item != null && !item.isBlank()).count();
    }

    private String abbreviate(String text, int maxLen) {
        if (text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen) + "...";
    }
}
