package com.aihealth.module.expert.vo;

import java.util.List;

/**
 * 专家咨询对话页完整上下文视图
 *
 * @param order             当前咨询订单信息
 * @param expert            当前咨询专家摘要信息
 * @param messages          历史与当前对话消息列表
 * @param quickQuestions    快捷咨询问题标签列表
 * @param serviceNotice     顶部及服务规则提示文案
 * @param userPointsBalance 当前登录用户最新可用积分余额
 * @author xiaoqi
 * @date 2026-12-03
 */
public record ExpertOrderDetailVO(
        ExpertOrderVO order,
        ExpertSummaryVO expert,
        List<ExpertMessageVO> messages,
        List<String> quickQuestions,
        String serviceNotice,
        Integer userPointsBalance
) {
}
