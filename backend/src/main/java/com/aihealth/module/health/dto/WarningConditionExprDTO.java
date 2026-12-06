package com.aihealth.module.health.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import lombok.Data;

/**
 * 健康预警规则阈值条件表达式传输对象
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class WarningConditionExprDTO {

    /** 主指标大于等于阈值 */
    private BigDecimal primaryGte;

    /** 主指标大于阈值 */
    private BigDecimal primaryGt;

    /** 主指标小于等于阈值 */
    private BigDecimal primaryLte;

    /** 主指标小于阈值 */
    private BigDecimal primaryLt;

    /** 副指标大于等于阈值 */
    private BigDecimal secondaryGte;

    /** 副指标大于阈值 */
    private BigDecimal secondaryGt;

    /** 副指标小于等于阈值 */
    private BigDecimal secondaryLte;

    /** 副指标小于阈值 */
    private BigDecimal secondaryLt;

    /** 多条件组合逻辑关系：AND 或 OR */
    private String logic;
}
