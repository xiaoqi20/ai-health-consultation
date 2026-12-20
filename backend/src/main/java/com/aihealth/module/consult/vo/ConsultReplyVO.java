package com.aihealth.module.consult.vo;

import java.util.List;
import lombok.Builder;

/**
 * AI 健康问答同步返回视图
 *
 * @param sessionId     所属问诊会话 ID
 * @param userMessageId 落库后的用户提问消息 ID
 * @param messageId     落库后的 AI 答复消息 ID
 * @param sessionTitle  会话标题
 * @param sessionType   会话模式
 * @param replyType     单次回复类型（TEXT / CLARIFICATION / ANALYSIS / URGENT）
 * @param answerText    AI 参考答复正文
 * @param summaryCard   结构化健康参考卡片（仅 ANALYSIS 类型有值，其余为 null）
 * @param urgentNotice  独立紧急风险提示文案（仅 URGENT 场景有值）
 * @param disclaimer    医疗免责声明
 * @param degraded      是否为安全降级模板回复
 * @param createdAt     生成时间（yyyy-MM-dd HH:mm:ss）
 * @param requestId     回显客户端本次提问唯一标识（旧客户端未传时为空，流式接口 done 事件必带）
 * @param quickReplies  供患者一键点击直接回复的快捷选项列表（最多 3 条）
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
        String replyType,
        String answerText,
        ConsultSummaryCardVO summaryCard,
        String urgentNotice,
        String disclaimer,
        boolean degraded,
        String createdAt,
        String requestId,
        List<String> quickReplies
) {

    /**
     * 兼容既有 13 参构造（默认无快捷回复）
     *
     * @param sessionId     所属问诊会话 ID
     * @param userMessageId 落库后的用户提问消息 ID
     * @param messageId     落库后的 AI 答复消息 ID
     * @param sessionTitle  会话标题
     * @param sessionType   会话模式
     * @param replyType     单次回复类型
     * @param answerText    AI 参考答复正文
     * @param summaryCard   结构化健康参考卡片
     * @param urgentNotice  独立紧急风险提示文案
     * @param disclaimer    医疗免责声明
     * @param degraded      是否为安全降级模板回复
     * @param createdAt     生成时间
     * @param requestId     回显客户端本次提问唯一标识
     * @author xiaoqi
     * @date 2026-12-20
     */
    public ConsultReplyVO(
            Long sessionId,
            Long userMessageId,
            Long messageId,
            String sessionTitle,
            String sessionType,
            String replyType,
            String answerText,
            ConsultSummaryCardVO summaryCard,
            String urgentNotice,
            String disclaimer,
            boolean degraded,
            String createdAt,
            String requestId
    ) {
        this(
                sessionId,
                userMessageId,
                messageId,
                sessionTitle,
                sessionType,
                replyType,
                answerText,
                summaryCard,
                urgentNotice,
                disclaimer,
                degraded,
                createdAt,
                requestId,
                List.of()
        );
    }
}
