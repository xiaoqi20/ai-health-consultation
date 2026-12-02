package com.aihealth.module.device.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 兼容智能监测设备目录实体
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("device_catalog")
public class DeviceCatalog {

    /** 兼容设备目录主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 设备类别编码 */
    private String category;

    /** 设备品牌名称 */
    private String brand;

    /** 设备型号名称 */
    private String modelName;

    /** 设备图标地址 */
    private String iconUrl;

    /** 支持采集的健康指标清单序列化文本 */
    private String supportedMetricsJson;

    /** 蓝牙配对与连接帮助说明 */
    private String connectGuide;

    /** 目录启用状态 */
    private String status;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 最近更新时间 */
    private LocalDateTime updatedAt;
}
