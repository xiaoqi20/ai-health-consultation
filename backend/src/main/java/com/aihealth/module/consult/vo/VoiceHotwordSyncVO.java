package com.aihealth.module.consult.vo;

/**
 * 同步百炼云端热词表结果视图对象
 *
 * @param synced       是否已完成云端热词表同步
 * @param vocabularyId 云端热词表标识（未同步且从未同步过时为 null）
 * @param provider     实际执行同步的服务提供方标识
 * @param message      面向管理端的同步结果说明
 * @param count        本次同步的热词条数
 * @param degraded     是否处于未同步或降级状态
 * @param lastSyncAt   最近一次同步成功时间（yyyy-MM-dd HH:mm:ss，未同步过时为 null）
 * @param enabledCount 当前已启用的热词条数
 * @author xiaoqi
 * @date 2026-12-18
 */
public record VoiceHotwordSyncVO(
        boolean synced,
        String vocabularyId,
        String provider,
        String message,
        int count,
        boolean degraded,
        String lastSyncAt,
        long enabledCount
) {
}
