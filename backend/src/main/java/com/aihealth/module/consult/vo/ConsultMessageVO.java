package com.aihealth.module.consult.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.consult.entity.ConsultMessage;
import com.aihealth.module.consult.enums.ConsultReplyType;
import java.util.List;
import lombok.Builder;

/**
 * 问诊会话消息明细视图
 *
 * @param id           消息主键 ID
 * @param sessionId    会话 ID
 * @param role         角色：USER / ASSISTANT
 * @param content      文本正文
 * @param replyType    单次回复类型（TEXT / CLARIFICATION / ANALYSIS / URGENT；USER 消息为 null）
 * @param attachments  关联资料/附件快照（USER 消息填充）
 * @param summaryCard  结构化参考卡片（仅 ANALYSIS 填充）
 * @param urgentNotice 独立紧急风险提示文案（仅 URGENT 填充）
 * @param disclaimer   免责声明快照
 * @param status       状态：PENDING / SUCCESS / FAILED / TIMEOUT
 * @param createdAt    消息时间（yyyy-MM-dd HH:mm:ss）
 * @author xiaoqi
 * @date 2026-12-01
 */
@Builder
public record ConsultMessageVO(
        Long id,
        Long sessionId,
        String role,
        String content,
        String replyType,
        List<ConsultAttachmentVO> attachments,
        ConsultSummaryCardVO summaryCard,
        String urgentNotice,
        String disclaimer,
        String status,
        String createdAt
) {

    /**
     * 从问诊消息实体及关联附件/参考卡片组装前端消息明细视图（兼容未记录回复类型的历史消息）
     *
     * @param msg         消息实体
     * @param attachments 关联附件快照列表
     * @param summaryCard 反序列化后的结构化参考卡片
     * @return 消息明细视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static ConsultMessageVO from(
            ConsultMessage msg,
            List<ConsultAttachmentVO> attachments,
            ConsultSummaryCardVO summaryCard
    ) {
        if (msg == null) {
            return null;
        }
        boolean isUser = "USER".equalsIgnoreCase(msg.getRole());
        if (isUser) {
            return ConsultMessageVO.builder()
                    .id(msg.getId())
                    .sessionId(msg.getSessionId())
                    .role(msg.getRole())
                    .content(msg.getContent())
                    .replyType(null)
                    .attachments(attachments == null ? List.of() : attachments)
                    .summaryCard(null)
                    .urgentNotice("")
                    .disclaimer(msg.getDisclaimer() == null ? "" : msg.getDisclaimer())
                    .status(msg.getStatus())
                    .createdAt(DateTimeUtil.formatDateTime(msg.getCreatedAt()))
                    .build();
        }

        String rawUrgent = msg.getUrgentNotice() == null ? "" : msg.getUrgentNotice().trim();
        ConsultReplyType resolvedType = ConsultReplyType.resolveOrFallback(
                msg.getReplyType(),
                summaryCard,
                rawUrgent
        );
        String resolvedUrgentNotice = "";
        ConsultSummaryCardVO resolvedCard = null;
        if (resolvedType == ConsultReplyType.URGENT) {
            if (!rawUrgent.isBlank()) {
                resolvedUrgentNotice = rawUrgent;
            } else if (summaryCard != null && summaryCard.urgentNotice() != null) {
                resolvedUrgentNotice = summaryCard.urgentNotice().trim();
            }
        } else if (resolvedType == ConsultReplyType.ANALYSIS && summaryCard != null) {
            resolvedCard = new ConsultSummaryCardVO(
                    summaryCard.title(),
                    summaryCard.focusPoints() == null ? List.of() : summaryCard.focusPoints(),
                    summaryCard.references() == null ? List.of() : summaryCard.references(),
                    summaryCard.nextStepActions() == null ? List.of() : summaryCard.nextStepActions(),
                    summaryCard.visitAdvice() == null ? "" : summaryCard.visitAdvice(),
                    ""
            );
        }

        return ConsultMessageVO.builder()
                .id(msg.getId())
                .sessionId(msg.getSessionId())
                .role(msg.getRole())
                .content(msg.getContent())
                .replyType(resolvedType.name())
                .attachments(attachments == null ? List.of() : attachments)
                .summaryCard(resolvedCard)
                .urgentNotice(resolvedUrgentNotice)
                .disclaimer(msg.getDisclaimer() == null ? "" : msg.getDisclaimer())
                .status(msg.getStatus())
                .createdAt(DateTimeUtil.formatDateTime(msg.getCreatedAt()))
                .build();
    }
}
