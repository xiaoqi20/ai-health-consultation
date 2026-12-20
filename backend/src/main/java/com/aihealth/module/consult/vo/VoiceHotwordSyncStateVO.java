package com.aihealth.module.consult.vo;

/**
 * 语音医疗热词云端同步状态视图对象
 *
 * @param vocabularyId 当前生效的云端热词表标识（尚未同步时为 null）
 * @param lastSyncAt   最近一次同步成功时间（yyyy-MM-dd HH:mm:ss，尚未同步时为 null）
 * @param enabledCount 当前已启用的热词条数
 * @author xiaoqi
 * @date 2026-12-18
 */
public record VoiceHotwordSyncStateVO(
        String vocabularyId,
        String lastSyncAt,
        long enabledCount
) {
}
