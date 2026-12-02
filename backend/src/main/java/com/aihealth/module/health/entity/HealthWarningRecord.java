package com.aihealth.module.health.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户健康预警记录实体
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("health_warning_record")
public class HealthWarningRecord {

    /** 预警主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属用户 ID */
    private Long userId;

    /** 命中的规则 ID */
    private Long ruleId;

    /** 触发本次预警的指标记录 ID */
    private Long metricRecordId;

    /** 指标类型快照 */
    private String metricType;

    /** 风险级别：LOW / MEDIUM / HIGH */
    private String riskLevel;

    /** 预警标题 */
    private String title;

    /** 预警详情与参考建议文案 */
    private String detailText;

    /** 触发数值展示 */
    private String triggerValue;

    /** 阅读状态：UNREAD / READ */
    private String readStatus;

    /** 预警触发时间 */
    private LocalDateTime triggeredAt;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /**
     * 根据命中的预警规则与触发记录生成待落库预警实体
     *
     * @param userId       所属用户 ID
     * @param rule         命中的规则
     * @param record       触发本次预警的指标记录
     * @param triggerValue 格式化后的触发数值文本
     * @param now          当前时间
     * @return 待落库的预警记录实体
     */
    public static HealthWarningRecord fromRule(
            Long userId,
            HealthWarningRule rule,
            HealthMetricRecord record,
            String triggerValue,
            LocalDateTime now
    ) {
        return HealthWarningRecord.builder()
                .userId(userId)
                .ruleId(rule.getId())
                .metricRecordId(record.getId())
                .metricType(record.getMetricType())
                .riskLevel(rule.getRiskLevel())
                .title(rule.getTitleTemplate())
                .detailText(rule.getAdviceTemplate())
                .triggerValue(triggerValue)
                .readStatus("UNREAD")
                .triggeredAt(record.getMeasuredAt() != null ? record.getMeasuredAt() : now)
                .createdAt(now)
                .build();
    }
}
