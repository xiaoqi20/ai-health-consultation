package com.aihealth.module.expert.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 专家咨询对话消息实体
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("expert_consult_message")
public class ExpertConsultMessage {

    /** 消息主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属专家咨询订单 ID */
    private Long orderId;

    /** 发送方角色（用户、专家、系统） */
    private String senderRole;

    /** 消息内容类型（文本或图片） */
    private String msgType;

    /** 消息正文或图片标识 */
    private String content;

    /** 消息发送状态 */
    private String sendStatus;

    /** 消息发送时间 */
    private LocalDateTime createdAt;
}
