package com.aihealth.module.consult.client;

import com.aihealth.module.consult.vo.ConsultSummaryCardVO;

/**
 * 内部调用 Python ai-service (/internal/ai/consult) 的响应体
 *
 * @param answerText  AI 健康参考正文
 * @param summaryCard 结构化健康参考卡片
 * @param disclaimer  医疗免责声明
 * @param provider    实际执行提供方标识（mock / openai / rag）
 * @param degraded    是否走安全降级兜底路径
 * @author xiaoqi
 * @date 2026-12-01
 */
public record AiConsultGatewayResponse(
        String answerText,
        ConsultSummaryCardVO summaryCard,
        String disclaimer,
        String provider,
        boolean degraded
) {
}
