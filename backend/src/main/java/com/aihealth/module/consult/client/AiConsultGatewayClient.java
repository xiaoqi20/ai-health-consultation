package com.aihealth.module.consult.client;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.config.AppProperties;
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

    /** 急危重症关键词清单：用户提问包含任意词时，在参考卡片中触发醒目的线下急诊提醒 */
    private static final List<String> URGENT_KEYWORDS = List.of(
            "胸痛", "胸闷", "呼吸困难", "喘不上气", "昏迷",
            "意识模糊", "抽搐", "咯血", "大出血", "剧烈头痛",
            "持续高热", "休克"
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
            if (remote != null && remote.answerText() != null && !remote.answerText().isBlank()
                    && remote.summaryCard() != null) {
                return remote;
            }
            log.warn("ai-service 返回结构不完整，按配置执行降级: userId={}", request.userId());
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
     * 构建确定性医疗安全参考模板（仅基于已授权/已上传的明确资料，绝不编造确诊结论或虚构概率）
     */
    private AiConsultGatewayResponse buildLocalSafeReply(
            AiConsultGatewayRequest request,
            String providerTag,
            boolean degraded
    ) {
        String question = request.question() == null ? "" : request.question().trim();
        boolean urgent = containsUrgentSignal(question);

        // 1、严格按本次实际传入的已授权信息构造引用溯源列表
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

        // 2、构造合规回答正文（明确区分已关联资料与未提供资料边界）
        StringBuilder answer = new StringBuilder();
        if (urgent) {
            answer.append("您描述的症状包含需要优先线下排查的风险信号，请避免独自等待或剧烈活动，尽快前往附近医院急诊科或拨打 120 获取专业医疗评估。");
        } else {
            answer.append("已收到您的健康咨询“")
                    .append(abbreviate(question, 40))
                    .append("”。");
        }

        if (!references.isEmpty()) {
            String refNames = references.stream()
                    .map(ConsultReferenceVO::title)
                    .filter(Objects::nonNull)
                    .reduce((a, b) -> a + "、" + b)
                    .orElse("");
            answer.append("本次参考了您明确授权提供的信息（").append(refNames).append("）。");
        } else {
            answer.append("本次未关联个人健康档案或病历附件，以下仅基于您的文字描述提供通用健康科普参考。");
        }

        if (request.uploadedFiles() != null && !request.uploadedFiles().isEmpty()) {
            answer.append("当前上传附件已纳入参考清单，若需由专业医生精准解读影像或检验数值，建议携带原件进行面诊。");
        }

        if (!urgent) {
            answer.append("日常建议留意症状持续时间、体温或血压变化，注意休息补水并避免自行叠加多种同类药物；若症状持续加重或超过 3 天未缓解，请及时线下就医。");
        }

        // 3、构造结构化参考卡片（无诊断名称、无虚构概率、无处方建议）
        String cardTitle = "RECORD_ANALYSIS".equals(request.sessionType())
                ? "病历资料参考梳理"
                : "健康参考分析";

        List<String> focusPoints = new ArrayList<>();
        if (urgent) {
            focusPoints.add("出现胸痛、呼吸困难、意识异常等信号时请立即前往急诊就医");
            focusPoints.add("就医前尽量保持平卧或半卧位休息，避免自行驾车前往");
            focusPoints.add("可携带近期病历与正在服用的药物清单供接诊医生参考");
        } else {
            focusPoints.add("记录本次不适的起始时间、诱因及体温/血压等变化趋势");
            if (request.profileSummary() != null
                    && request.profileSummary().allergies() != null
                    && !request.profileSummary().allergies().isEmpty()) {
                focusPoints.add("您档案中记录有过敏史（"
                        + String.join("、", request.profileSummary().allergies())
                        + "），用药前请主动告知医生与药师");
            } else {
                focusPoints.add("使用非处方药前请仔细核对说明书成分与禁忌，避免重复用药");
            }
            focusPoints.add("如伴随持续发热或症状反复加重，请及时前往医疗机构面诊");
        }

        String urgentNotice = urgent
                ? "检测到急危重症风险提示词，请立即前往附近医院急诊或联系急救人员！"
                : "若出现持续高热、胸痛、呼吸困难或意识异常，请立即线下急诊就医。";

        ConsultSummaryCardVO summaryCard = new ConsultSummaryCardVO(
                cardTitle,
                focusPoints,
                references,
                List.of("NEARBY_HOSPITAL", "EXP_CONSULT"),
                urgentNotice
        );

        return new AiConsultGatewayResponse(
                answer.toString(),
                summaryCard,
                STANDARD_DISCLAIMER,
                providerTag,
                degraded
        );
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
