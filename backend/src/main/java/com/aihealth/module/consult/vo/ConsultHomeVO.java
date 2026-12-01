package com.aihealth.module.consult.vo;

import java.util.List;

/**
 * 问一问首页初始化视图
 *
 * @param warningText      预警摘要（无有效预警时为空字符串）
 * @param dailyTip         每日药物小常识卡片
 * @param quickPrompts     常见推荐提问列表
 * @param aiReadAuthorized 当前用户是否已授权 AI 读取本人健康档案
 * @author xiaoqi
 * @date 2026-12-01
 */
public record ConsultHomeVO(
        String warningText,
        DailyTipVO dailyTip,
        List<String> quickPrompts,
        boolean aiReadAuthorized
) {
}
