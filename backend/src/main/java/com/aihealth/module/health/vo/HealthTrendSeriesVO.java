package com.aihealth.module.health.vo;

import java.math.BigDecimal;
import java.util.List;
import lombok.Builder;

/**
 * 趋势图单条数据序列（未测量日期元素为 null，前端不连线）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Builder
public record HealthTrendSeriesVO(
        String name,
        String color,
        List<BigDecimal> values
) {
}
