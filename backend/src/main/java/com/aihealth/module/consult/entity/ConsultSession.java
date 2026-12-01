package com.aihealth.module.consult.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 问诊会话实体（对应 consult_session 表）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("consult_session")
public class ConsultSession {

    /** 会话主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属患者用户 ID */
    private Long userId;

    /** 会话标题（首条提问摘要） */
    private String title;

    /** 会话类型：GENERAL_QA / SYMPTOM_ANALYSIS / RECORD_ANALYSIS */
    private String sessionType;

    /** 末条消息摘要 */
    private String lastMessagePreview;

    /** 消息总条数 */
    private Integer messageCount;

    /** 最近活跃时间 */
    private LocalDateTime lastActiveAt;

    /** 逻辑删除标记：0 未删 / 1 已删 */
    @TableLogic
    private Integer deleted;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /**
     * 创建新的问诊会话实体并填充默认初始状态
     *
     * @param userId      所属患者用户 ID
     * @param title       会话标题
     * @param sessionType 会话模式
     * @param now         当前时间
     * @return 初始化完毕的会话实体
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static ConsultSession create(Long userId, String title, String sessionType, LocalDateTime now) {
        return ConsultSession.builder()
                .userId(userId)
                .title(title)
                .sessionType(sessionType)
                .lastMessagePreview("")
                .messageCount(0)
                .lastActiveAt(now)
                .deleted(0)
                .createdAt(now)
                .updatedAt(now)
                .build();
    }
}
