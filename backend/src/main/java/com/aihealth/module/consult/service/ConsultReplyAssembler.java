package com.aihealth.module.consult.service;

import com.aihealth.module.consult.client.AiConsultGatewayClient;
import com.aihealth.module.consult.client.AiConsultGatewayResponse;
import com.aihealth.module.consult.enums.ConsultReplyType;
import com.aihealth.module.consult.vo.ConsultSummaryCardVO;

/**
 * AI 回复最终规范化工具：同步与流式共用同一套回复类型、卡片、紧急提示与免责声明判定
 *
 * @author xiaoqi
 * @date 2026-12-16
 */
public final class ConsultReplyAssembler {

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
     * @author xiaoqi
     * @date 2026-12-16
     */
    public record AssembledReply(
            String answerText,
            String replyType,
            ConsultSummaryCardVO summaryCard,
            String urgentNotice,
            String disclaimer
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
        return new AssembledReply(answerText, replyType.name(), summaryCard, urgentNotice, disclaimer);
    }
}
