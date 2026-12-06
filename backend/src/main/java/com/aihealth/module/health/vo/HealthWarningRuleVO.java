package com.aihealth.module.health.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.health.dto.WarningConditionExprDTO;
import com.aihealth.module.health.entity.HealthWarningRule;

/**
 * 管理端健康预警规则视图对象
 *
 * @param id             规则主键 ID
 * @param ruleCode       规则唯一编码
 * @param metricType     适用监测指标类型
 * @param riskLevel      预警风险级别
 * @param conditionExpr  结构化阈值触发条件对象
 * @param titleTemplate  预警标题模板
 * @param adviceTemplate 健康提示与就医建议模板
 * @param version        规则版本号
 * @param status         规则启停状态
 * @param reviewedBy     审核管理员 ID
 * @param effectiveAt    生效时间（未生效时为 null）
 * @param createdAt      创建时间（yyyy-MM-dd HH:mm:ss）
 * @param updatedAt      最近更新时间（yyyy-MM-dd HH:mm:ss）
 * @author xiaoqi
 * @date 2026-12-06
 */
public record HealthWarningRuleVO(
        Long id,
        String ruleCode,
        String metricType,
        String riskLevel,
        WarningConditionExprDTO conditionExpr,
        String titleTemplate,
        String adviceTemplate,
        String version,
        String status,
        Long reviewedBy,
        String effectiveAt,
        String createdAt,
        String updatedAt
) {

    /**
     * 从健康预警规则持久化实体及解析后的条件对象构造管理端视图
     *
     * @param rule          健康预警规则持久化实体
     * @param conditionExpr 结构化阈值条件表达式对象
     * @return 健康预警规则视图对象
     * @author xiaoqi
     * @date 2026-12-06
     */
    public static HealthWarningRuleVO from(HealthWarningRule rule, WarningConditionExprDTO conditionExpr) {
        String effectiveTime = rule.getEffectiveAt() == null
                ? null
                : DateTimeUtil.formatDateTime(rule.getEffectiveAt());
        return new HealthWarningRuleVO(
                rule.getId(),
                rule.getRuleCode(),
                rule.getMetricType(),
                rule.getRiskLevel(),
                conditionExpr,
                rule.getTitleTemplate(),
                rule.getAdviceTemplate(),
                rule.getVersion() == null ? "v1.0" : rule.getVersion(),
                rule.getStatus(),
                rule.getReviewedBy(),
                effectiveTime,
                DateTimeUtil.formatDateTime(rule.getCreatedAt()),
                DateTimeUtil.formatDateTime(rule.getUpdatedAt())
        );
    }
}
