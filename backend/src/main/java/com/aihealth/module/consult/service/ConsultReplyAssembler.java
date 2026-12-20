package com.aihealth.module.consult.service;

import com.aihealth.module.consult.client.AiConsultGatewayClient;
import com.aihealth.module.consult.client.AiConsultGatewayResponse;
import com.aihealth.module.consult.enums.ConsultReplyType;
import com.aihealth.module.consult.vo.ConsultSummaryCardVO;
import java.util.ArrayList;
import java.util.List;

/**
 * AI 回复最终规范化工具：同步与流式共用同一套回复类型、卡片、紧急提示、快捷回复与免责声明判定
 *
 * @author xiaoqi
 * @date 2026-12-16
 */
public final class ConsultReplyAssembler {

    /** 单条 AI 回复允许透传的快捷回复数量上限 */
    private static final int MAX_QUICK_REPLIES = 3;

    /** 单条快捷回复最大字符长度 */
    private static final int MAX_QUICK_REPLY_LENGTH = 40;

    private ConsultReplyAssembler() {
    }

    /**
     * 规范化后的 AI 回复成品字段
     *
     * @param answerText   健康参考正文
     * @param replyType    单次回复类型
     * @param summaryCard  结构化分析卡片（仅 ANALYSIS 有值）
     * @param urgentNotice 独立紧急提示（仅 URGENT 有值）
     * @param disclaimer   医疗免责声明
     * @param quickReplies 供患者一键点击直接回复的快捷选项列表（最多 3 条）
     * @author xiaoqi
     * @date 2026-12-16
     */
    public record AssembledReply(
            String answerText,
            String replyType,
            ConsultSummaryCardVO summaryCard,
            String urgentNotice,
            String disclaimer,
            List<String> quickReplies
    ) {
    }

    /**
     * 对网关响应执行统一的回复类型与安全字段校准
     *
     * @param response AI 网关结构化响应
     * @return 规范化后的回复字段
     * @author xiaoqi
     * @date 2026-12-16
     */
    public static AssembledReply assemble(AiConsultGatewayResponse response) {
        String answerText = response.answerText() == null ? "" : response.answerText().trim();
        String rawUrgent = response.urgentNotice() == null ? "" : response.urgentNotice().trim();
        ConsultReplyType replyType = ConsultReplyType.resolveOrFallback(
                response.replyType(),
                response.summaryCard(),
                rawUrgent
        );
        ConsultSummaryCardVO summaryCard = replyType == ConsultReplyType.ANALYSIS
                ? response.summaryCard()
                : null;
        if (replyType == ConsultReplyType.ANALYSIS && summaryCard == null) {
            replyType = ConsultReplyType.TEXT;
        }
        String urgentNotice = replyType == ConsultReplyType.URGENT
                ? (rawUrgent.isBlank() ? AiConsultGatewayClient.HIGH_RISK_URGENT_NOTICE : rawUrgent)
                : "";
        String disclaimer = response.disclaimer() == null || response.disclaimer().isBlank()
                ? AiConsultGatewayClient.STANDARD_DISCLAIMER
                : response.disclaimer();
        List<String> quickReplies = replyType == ConsultReplyType.URGENT
                ? List.of()
                : normalizeQuickReplies(response.quickReplies());
        return new AssembledReply(answerText, replyType.name(), summaryCard, urgentNotice, disclaimer, quickReplies);
    }

    /**
     * 过滤空串、超长与重复项，规范化快捷回复列表
     *
     * @param rawReplies 原始快捷回复候选列表
     * @return 最多 3 条的有效快捷回复列表
     * @author xiaoqi
     * @date 2026-12-20
     */
    public static List<String> normalizeQuickReplies(List<String> rawReplies) {
        if (rawReplies == null || rawReplies.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String raw : rawReplies) {
            if (raw == null) {
                continue;
            }
            String cleaned = raw.trim().replaceAll("\\s+", " ");
            if (cleaned.isEmpty() || cleaned.length() > MAX_QUICK_REPLY_LENGTH) {
                continue;
            }
            if (!result.contains(cleaned)) {
                result.add(cleaned);
                if (result.size() >= MAX_QUICK_REPLIES) {
                    break;
                }
            }
        }
        return List.copyOf(result);
    }
}
