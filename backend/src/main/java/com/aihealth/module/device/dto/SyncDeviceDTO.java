package com.aihealth.module.device.dto;

import jakarta.validation.Valid;
import java.util.List;

/**
 * 同步已连接设备最新测量数据的请求参数（兼容模拟同步与真实蓝牙实测上报）
 *
 * @param simulateAbnormal 是否模拟生成偏高/偏低异常值以验证健康预警链路（仅未传实测明细时生效）
 * @param metrics          真实设备采集到的健康指标明细列表（传空时沿用模拟同步）
 * @param sourceType       数据来源编码（传入实测明细时默认归类为设备同步）
 * @author xiaoqi
 * @date 2026-12-02
 */
public record SyncDeviceDTO(
        Boolean simulateAbnormal,

        @Valid
        List<SyncMetricItemDTO> metrics,

        String sourceType
) {

    /**
     * 兼容历史模拟同步的单参构造方法
     *
     * @param simulateAbnormal 是否模拟生成异常值
     * @author xiaoqi
     * @date 2026-12-02
     */
    public SyncDeviceDTO(Boolean simulateAbnormal) {
        this(simulateAbnormal, null, null);
    }
}
