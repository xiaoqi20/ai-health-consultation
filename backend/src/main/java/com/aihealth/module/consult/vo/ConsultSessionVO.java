package com.aihealth.module.consult.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.consult.entity.ConsultSession;
import lombok.Builder;

/**
 * 历史问诊会话列表项视图
 *
 * @param id                 会话主键 ID
 * @param title              会话标题
 * @param sessionType        会话模式
 * @param lastMessagePreview 末条消息摘要
 * @param messageCount       消息条数
 * @param lastActiveAt       最近活跃时间（yyyy-MM-dd HH:mm:ss）
 * @param createdAt          创建时间（yyyy-MM-dd HH:mm:ss）
 * @author xiaoqi
 * @date 2026-12-01
 */
@Builder
public record ConsultSessionVO(
        Long id,
        String title,
        String sessionType,
        String lastMessagePreview,
        int messageCount,
        String lastActiveAt,
        String createdAt
) {

    /**
     * 从问诊会话实体转换为前端列表项视图
     *
     * @param session 问诊会话实体
     * @return 会话列表项视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static ConsultSessionVO from(ConsultSession session) {
        if (session == null) {
            return null;
        }
        return ConsultSessionVO.builder()
                .id(session.getId())
                .title(session.getTitle())
                .sessionType(session.getSessionType())
                .lastMessagePreview(session.getLastMessagePreview() == null ? "" : session.getLastMessagePreview())
                .messageCount(session.getMessageCount() == null ? 0 : session.getMessageCount())
                .lastActiveAt(DateTimeUtil.formatDateTime(session.getLastActiveAt()))
                .createdAt(DateTimeUtil.formatDateTime(session.getCreatedAt()))
                .build();
    }
}
