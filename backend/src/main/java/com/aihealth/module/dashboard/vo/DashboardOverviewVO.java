package com.aihealth.module.dashboard.vo;

/**
 * 管理端工作台概览统计结果
 *
 * @param totalUsers             注册用户总数
 * @param totalConsultSessions   AI 问诊会话总数
 * @param pendingFeedbackCount   待处理用户反馈数
 * @param indexedKnowledgeCount  已成功入库的知识文档数
 * @param totalKnowledgeCount    知识文档总数（不含已删除）
 * @param onlineExpertCount      当前在线专家数
 * @param enabledHospitalCount   启用中的附近医院数
 * @param enabledRuleCount       启用中的健康预警规则数
 * @author xiaoqi
 * @date 2026-12-04
 */
public record DashboardOverviewVO(
        long totalUsers,
        long totalConsultSessions,
        long pendingFeedbackCount,
        long indexedKnowledgeCount,
        long totalKnowledgeCount,
        long onlineExpertCount,
        long enabledHospitalCount,
        long enabledRuleCount
) {
}
