package com.aihealth.module.consult.vo;

import java.util.List;

/**
 * AI 健康参考分析结构化卡片视图（严格不包含诊断概率与处方结论）
 *
 * @param title           卡片标题
 * @param focusPoints     建议关注要点列表
 * @param references      本次实际使用的参考来源追溯列表
 * @param nextStepActions 进一步就医推荐动作（EXP_CONSULT / NEARBY_HOSPITAL）
 * @param visitAdvice     常规按需就医建议（非紧急红色警示）
 * @param urgentNotice    历史兼容急诊警示文案字段（常规分析卡片留空）
 * @author xiaoqi
 * @date 2026-12-01
 */
public record ConsultSummaryCardVO(
        String title,
        List<String> focusPoints,
        List<ConsultReferenceVO> references,
        List<String> nextStepActions,
        String visitAdvice,
        String urgentNotice
) {
}
