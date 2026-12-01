package com.aihealth.module.consult.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.consult.entity.ConsultMessage;
import java.util.List;
import lombok.Builder;

/**
 * 问诊会话消息明细视图
 *
 * @param id          消息主键 ID
 * @param sessionId   会话 ID
 * @param role        角色：USER / ASSISTANT
 * @param content     文本正文
 * @param attachments 关联资料/附件快照（USER 消息填充）
 * @param summaryCard 结构化参考卡片（ASSISTANT 消息填充）
 * @param disclaimer  免责声明快照
 * @param status      状态：PENDING / SUCCESS / FAILED / TIMEOUT
 * @param createdAt   消息时间（yyyy-MM-dd HH:mm:ss）
 * @author xiaoqi
 * @date 2026-12-01
 */
@Builder
public record ConsultMessageVO(
        Long id,
        Long sessionId,
        String role,
        String content,
        List<ConsultAttachmentVO> attachments,
        ConsultSummaryCardVO summaryCard,
        String disclaimer,
        String status,
        String createdAt
) {

    /**
     * 从问诊消息实体及关联附件/参考卡片组装前端消息明细视图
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
        return ConsultMessageVO.builder()
                .id(msg.getId())
                .sessionId(msg.getSessionId())
                .role(msg.getRole())
                .content(msg.getContent())
                .attachments(attachments == null ? List.of() : attachments)
                .summaryCard(summaryCard)
                .disclaimer(msg.getDisclaimer() == null ? "" : msg.getDisclaimer())
                .status(msg.getStatus())
                .createdAt(DateTimeUtil.formatDateTime(msg.getCreatedAt()))
                .build();
    }
}
