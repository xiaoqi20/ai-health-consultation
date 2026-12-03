package com.aihealth.module.expert.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.expert.entity.ExpertConsultMessage;

/**
 * 专家咨询对话消息视图
 *
 * @param id         消息主键 ID
 * @param orderId    所属咨询订单 ID
 * @param senderRole 发送方角色（用户、专家、系统）
 * @param msgType    消息内容类型
 * @param content    消息正文内容
 * @param sendStatus 消息发送状态
 * @param createdAt  消息发送时间
 * @author xiaoqi
 * @date 2026-12-03
 */
public record ExpertMessageVO(
        Long id,
        Long orderId,
        String senderRole,
        String msgType,
        String content,
        String sendStatus,
        String createdAt
) {

    /**
     * 将消息实体转换为前端展示视图
     *
     * @param message 消息实体对象
     * @return 消息展示视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    public static ExpertMessageVO from(ExpertConsultMessage message) {
        return new ExpertMessageVO(
                message.getId(),
                message.getOrderId(),
                message.getSenderRole(),
                message.getMsgType(),
                message.getContent(),
                message.getSendStatus(),
                DateTimeUtil.formatDateTime(message.getCreatedAt())
        );
    }
}
