package com.aihealth.module.device.vo;

import com.aihealth.module.health.vo.HealthMetricRecordVO;
import com.aihealth.module.health.vo.HealthWarningVO;
import java.util.List;
import lombok.Builder;

/**
 * 同步已连接设备数据后的返回结果视图
 *
 * @param device            同步完成后的最新设备信息视图
 * @param syncedAt          本次同步完成时间
 * @param syncSummary       同步结果中文摘要文案
 * @param syncedMetrics     本次写入健康档案的模拟测量记录列表
 * @param triggeredWarnings 本次同步实时评估触发的健康预警列表
 * @author xiaoqi
 * @date 2026-12-02
 */
@Builder
public record DeviceSyncResultVO(
        UserDeviceVO device,
        String syncedAt,
        String syncSummary,
        List<HealthMetricRecordVO> syncedMetrics,
        List<HealthWarningVO> triggeredWarnings
) {
}
