package com.aihealth.module.consult.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 问诊消息明细实体（对应 consult_message 表）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("consult_message")
public class ConsultMessage {

    /** 消息主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属问诊会话 ID */
    private Long sessionId;

    /** 冗余患者用户 ID（强归属隔离） */
    private Long userId;

    /** 消息角色：USER / ASSISTANT */
    private String role;

    /** 消息正文内容 */
    private String content;

    /** 单次回复展示类型：TEXT / CLARIFICATION / ANALYSIS / URGENT（用户消息为空串） */
    private String replyType;

    /** 结构化参考卡片 JSON 字符串 */
    private String summaryCardJson;

    /** 独立紧急风险提示文案（仅 URGENT 场景有值） */
    private String urgentNotice;

    /** 医疗免责声明文案快照 */
    private String disclaimer;

    /** 消息状态：PENDING / SUCCESS / FAILED / TIMEOUT */
    private String status;

    /** 模型提供方：mock / openai / remote 等 */
    private String aiProvider;

    /** AI 响应耗时（毫秒） */
    private Integer latencyMs;

    /** 发送/生成时间 */
    private LocalDateTime createdAt;

    /**
     * 创建患者提问消息实体
     *
     * @param sessionId 所属会话 ID
     * @param userId    患者用户 ID
     * @param content   提问正文
     * @param now       发送时间
     * @return 初始化完毕的用户消息实体
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static ConsultMessage ofUser(Long sessionId, Long userId, String content, LocalDateTime now) {
        return ConsultMessage.builder()
                .sessionId(sessionId)
                .userId(userId)
                .role("USER")
                .content(content)
                .replyType("")
                .summaryCardJson(null)
                .urgentNotice("")
                .disclaimer("")
                .status("SUCCESS")
                .aiProvider("")
                .latencyMs(0)
                .createdAt(now)
                .build();
    }

    /**
     * 创建 AI 回复消息实体
     *
     * @param sessionId       所属会话 ID
     * @param userId          患者用户 ID
     * @param content         回复正文
     * @param replyType       单次回复展示类型（TEXT / CLARIFICATION / ANALYSIS / URGENT）
     * @param summaryCardJson 结构化参考卡片 JSON（仅 ANALYSIS 填充）
     * @param urgentNotice    独立紧急风险提示文案（仅 URGENT 填充）
     * @param disclaimer      免责声明
     * @param aiProvider      模型提供方（为空时默认 "mock"）
     * @param latencyMs       响应耗时（毫秒）
     * @param now             生成时间
     * @return 初始化完毕的 AI 回复消息实体
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static ConsultMessage ofAssistant(
            Long sessionId,
            Long userId,
            String content,
            String replyType,
            String summaryCardJson,
            String urgentNotice,
            String disclaimer,
            String aiProvider,
            int latencyMs,
            LocalDateTime now
    ) {
        return ConsultMessage.builder()
                .sessionId(sessionId)
                .userId(userId)
                .role("ASSISTANT")
                .content(content)
                .replyType(replyType == null ? "TEXT" : replyType)
                .summaryCardJson(summaryCardJson)
                .urgentNotice(urgentNotice == null ? "" : urgentNotice)
                .disclaimer(disclaimer)
                .status("SUCCESS")
                .aiProvider(aiProvider == null ? "mock" : aiProvider)
                .latencyMs(latencyMs)
                .createdAt(now)
                .build();
    }
}
