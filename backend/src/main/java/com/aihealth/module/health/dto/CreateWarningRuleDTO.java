package com.aihealth.module.health.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新增健康预警规则请求参数对象
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Data
public class CreateWarningRuleDTO {

    /** 规则唯一编码（仅支持字母、数字与下划线） */
    @NotBlank(message = "规则唯一编码不能为空")
    @Size(max = 64, message = "规则编码长度不能超过 64 个字符")
    @Pattern(regexp = "^[A-Za-z0-9_]+$", message = "规则编码仅支持字母、数字与下划线")
    private String ruleCode;

    /** 适用监测指标类型 */
    @NotBlank(message = "监测指标类型不能为空")
    private String metricType;

    /** 预警风险级别 */
    @NotBlank(message = "风险级别不能为空")
    private String riskLevel;

    /** 结构化阈值触发条件表达式 */
    @NotNull(message = "触发条件表达式不能为空")
    @Valid
    private WarningConditionExprDTO conditionExpr;

    /** 预警标题模板 */
    @NotBlank(message = "预警标题模板不能为空")
    @Size(max = 128, message = "预警标题模板不能超过 128 个字符")
    private String titleTemplate;

    /** 健康提示与就医建议模板 */
    @NotBlank(message = "健康建议模板不能为空")
    @Size(max = 1000, message = "健康建议模板不能超过 1000 个字符")
    private String adviceTemplate;

    /** 规则版本号（默认 v1.0） */
    @Size(max = 32, message = "规则版本号不能超过 32 个字符")
    private String version;

    /** 规则启停状态（默认 ENABLED） */
    private String status;
}
