package com.aihealth.module.consult.enums;

import com.aihealth.module.consult.vo.ConsultSummaryCardVO;

/**
 * AI 问诊单次回复展示类型枚举
 *
 * @author xiaoqi
 * @date 2026-12-15
 */
public enum ConsultReplyType {

    /** 普通科普、饮食习惯、简单追问或文本说明（纯对话气泡） */
    TEXT,
    /** 症状信息不足或病历缺失时的引导追问（纯对话气泡） */
    CLARIFICATION,
    /** 信息充分且已完成结构化梳理（对话气泡 + 健康参考分析卡片） */
    ANALYSIS,
    /** 命中急危重症规则的紧急线下就医提示（独立醒目红色安全提醒） */
    URGENT;

    /**
     * 解析或兜底推断单次回复展示类型（兼容未记录回复类型的历史消息）
     *
     * @param raw          原始回复类型字符串
     * @param card         结构化健康参考卡片（可为 null）
     * @param urgentNotice 独立紧急风险提示文案（可为空）
     * @return 标准化回复类型枚举值
     * @author xiaoqi
     * @date 2026-12-15
     */
    public static ConsultReplyType resolveOrFallback(
            String raw,
            ConsultSummaryCardVO card,
            String urgentNotice
    ) {
        if (raw != null && !raw.isBlank()) {
            String normalized = raw.trim().toUpperCase();
            for (ConsultReplyType value : values()) {
                if (value.name().equals(normalized)) {
                    return value;
                }
            }
        }
        if (urgentNotice != null && !urgentNotice.isBlank()) {
            return URGENT;
        }
        if (card != null && "紧急线下就医提醒".equals(card.title())) {
            return URGENT;
        }
        if (card != null) {
            return ANALYSIS;
        }
        return TEXT;
    }
}
