package com.aihealth.module.health.entity;

import com.aihealth.module.health.enums.HealthMetricType;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户健康指标测量记录实体
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("health_metric_record")
public class HealthMetricRecord {

    /** 测量记录主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属用户 ID */
    private Long userId;

    /** 来源设备 ID（手动录入时为空） */
    private Long deviceId;

    /** 指标类型编码 */
    private String metricType;

    /** 主测量值（如收缩压/心率/血糖/血氧） */
    private BigDecimal valuePrimary;

    /** 副测量值（如舒张压，单值指标为空） */
    private BigDecimal valueSecondary;

    /** 计量单位 */
    private String unit;

    /** 数据来源类型：DEVICE_SYNC / MANUAL / SIMULATED */
    private String sourceType;

    /** 实际测量时间 */
    private LocalDateTime measuredAt;

    /** 同步入库时间 */
    private LocalDateTime syncedAt;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /**
     * 构造手动或设备同步的健康指标记录实体
     *
     * @param userId     所属用户 ID
     * @param deviceId   来源设备 ID（手动录入传 null）
     * @param metric     指标枚举
     * @param primary    主测量值
     * @param secondary  副测量值
     * @param sourceType 数据来源编码
     * @param measuredAt 实际测量时间
     * @param now        当前入库时间
     * @return 待落库的健康指标记录实体
     */
    public static HealthMetricRecord create(
            Long userId,
            Long deviceId,
            HealthMetricType metric,
            BigDecimal primary,
            BigDecimal secondary,
            String sourceType,
            LocalDateTime measuredAt,
            LocalDateTime now
    ) {
        return HealthMetricRecord.builder()
                .userId(userId)
                .deviceId(deviceId)
                .metricType(metric.name())
                .valuePrimary(primary)
                .valueSecondary(metric.isDualValue() ? secondary : null)
                .unit(metric.getUnit())
                .sourceType(sourceType)
                .measuredAt(measuredAt)
                .syncedAt(now)
                .createdAt(now)
                .build();
    }
}
