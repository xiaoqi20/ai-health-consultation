package com.aihealth.module.device.dto;

/**
 * 同步已连接设备最新测量数据的可选请求参数
 *
 * @param simulateAbnormal 是否模拟生成偏高/偏低异常值以验证健康预警链路（默认否）
 * @author xiaoqi
 * @date 2026-12-02
 */
public record SyncDeviceDTO(
        Boolean simulateAbnormal
) {
}
