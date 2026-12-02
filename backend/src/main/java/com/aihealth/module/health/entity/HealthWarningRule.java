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
 * 经审核的健康预警规则配置实体
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("health_warning_rule")
public class HealthWarningRule {

    /** 规则主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 规则唯一编码 */
    private String ruleCode;

    /** 适用指标类型 */
    private String metricType;

    /** 风险级别：LOW / MEDIUM / HIGH */
    private String riskLevel;

    /** 阈值判定条件 JSON */
    private String conditionExpr;

    /** 预警标题模板 */
    private String titleTemplate;

    /** 经审核的健康提示与就医建议模板 */
    private String adviceTemplate;

    /** 规则版本号 */
    private String version;

    /** 启用状态：ENABLED / DISABLED */
    private String status;

    /** 审核管理员 ID */
    private Long reviewedBy;

    /** 生效时间 */
    private LocalDateTime effectiveAt;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
