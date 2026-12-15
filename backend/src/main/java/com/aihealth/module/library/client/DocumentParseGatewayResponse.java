package com.aihealth.module.library.client;

import java.util.List;

/**
 * 内部调用 AI 服务执行医疗文档多模态解析的响应模型
 *
 * @param status           解析整体状态（SUCCESS / BLOCKED / FAILED）
 * @param contentCategory  识别出的文档内容分类
 * @param qualityLevel     图像或扫描件清晰度分级
 * @param examDate         提取出的报告检查日期
 * @param totalPages       文件总页数
 * @param parsedPages      实际完成解析页数
 * @param pageCoverage     页码解析覆盖率说明
 * @param summaryText      脱敏后的内容摘要
 * @param formattedText    可直接展示并喂给问诊模型的结构化汇总文本
 * @param guardrailBlocked 是否触发原始医学影像安全护栏
 * @param guardrailReason  安全护栏拦截原因说明
 * @param warnings         解析警告或降级提醒列表
 * @param provider         实际执行模式标识
 * @param degraded         是否发生视觉模型降级
 * @author xiaoqi
 * @date 2026-12-15
 */
public record DocumentParseGatewayResponse(
        String status,
        String contentCategory,
        String qualityLevel,
        String examDate,
        Integer totalPages,
        Integer parsedPages,
        String pageCoverage,
        String summaryText,
        String formattedText,
        Boolean guardrailBlocked,
        String guardrailReason,
        List<String> warnings,
        String provider,
        Boolean degraded
) {
}
