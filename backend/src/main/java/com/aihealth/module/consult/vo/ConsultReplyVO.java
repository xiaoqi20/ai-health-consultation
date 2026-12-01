package com.aihealth.module.consult.vo;

import lombok.Builder;

/**
 * AI 健康问答同步返回视图
 *
 * @param sessionId     所属问诊会话 ID
 * @param userMessageId 落库后的用户提问消息 ID
 * @param messageId     落库后的 AI 答复消息 ID
 * @param sessionTitle  会话标题
 * @param sessionType   会话模式
 * @param answerText    AI 参考答复正文
 * @param summaryCard   结构化健康参考卡片
 * @param disclaimer    医疗免责声明
 * @param degraded      是否为安全降级模板回复
 * @param createdAt     生成时间（yyyy-MM-dd HH:mm:ss）
 * @author xiaoqi
 * @date 2026-12-01
 */
@Builder
public record ConsultReplyVO(
        Long sessionId,
        Long userMessageId,
        Long messageId,
        String sessionTitle,
        String sessionType,
        String answerText,
        ConsultSummaryCardVO summaryCard,
        String disclaimer,
        boolean degraded,
        String createdAt
) {
}
