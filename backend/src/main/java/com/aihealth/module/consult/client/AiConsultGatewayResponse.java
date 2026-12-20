package com.aihealth.module.consult.client;

import com.aihealth.module.consult.vo.ConsultSummaryCardVO;
import java.util.List;

/**
 * 内部调用 Python ai-service (/internal/ai/consult) 的响应体
 *
 * @param replyType    单次回复类型（TEXT / CLARIFICATION / ANALYSIS / URGENT）
 * @param answerText   AI 健康参考正文
 * @param summaryCard  结构化健康参考卡片（仅 ANALYSIS 类型有值，其余可为 null）
 * @param urgentNotice 独立紧急风险提示文案（仅命中急危重症规则时有值）
 * @param disclaimer   医疗免责声明
 * @param provider     实际执行提供方标识（mock / openai / rag）
 * @param degraded     是否走安全降级兜底路径
 * @param quickReplies 供患者一键点击直接回复的快捷选项列表（最多 3 条）
 * @author xiaoqi
 * @date 2026-12-01
 */
public record AiConsultGatewayResponse(
        String replyType,
        String answerText,
        ConsultSummaryCardVO summaryCard,
        String urgentNotice,
        String disclaimer,
        String provider,
        boolean degraded,
        List<String> quickReplies
) {

    /**
     * 兼容既有 7 参构造（默认无快捷回复）
     *
     * @param replyType    单次回复类型
     * @param answerText   AI 健康参考正文
     * @param summaryCard  结构化健康参考卡片
     * @param urgentNotice 独立紧急风险提示文案
     * @param disclaimer   医疗免责声明
     * @param provider     实际执行提供方标识
     * @param degraded     是否走安全降级兜底路径
     * @author xiaoqi
     * @date 2026-12-20
     */
    public AiConsultGatewayResponse(
            String replyType,
            String answerText,
            ConsultSummaryCardVO summaryCard,
            String urgentNotice,
            String disclaimer,
            String provider,
            boolean degraded
    ) {
        this(replyType, answerText, summaryCard, urgentNotice, disclaimer, provider, degraded, List.of());
    }
}
