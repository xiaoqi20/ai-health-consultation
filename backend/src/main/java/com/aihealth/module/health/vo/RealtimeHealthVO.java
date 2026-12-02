package com.aihealth.module.health.vo;

import java.util.List;
import lombok.Builder;

/**
 * 实时健康数据总览视图
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Builder
public record RealtimeHealthVO(
        String lastSyncAt,
        int unreadWarningCount,
        List<RealtimeMetricVO> metrics,
        List<HealthMetricRecordVO> recentRecords
) {
}
