package com.aihealth.module.consult.service;

import com.aihealth.common.cache.HotspotRedisClient;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 语音热词云端同步状态存取组件：优先读写 Redis 持久化，Redis 不可用时降级为进程内存保留
 *
 * @author xiaoqi
 * @date 2026-12-18
 */
@Component
@RequiredArgsConstructor
public class VoiceHotwordStateStore {

    /** 云端热词表标识存储键 */
    private static final String VOCABULARY_ID_KEY = "aihealth:voice:hotwords:vocabulary_id";

    /** 最近一次云端同步时间存储键 */
    private static final String LAST_SYNC_AT_KEY = "aihealth:voice:hotwords:last_sync_at";

    private final HotspotRedisClient hotspotRedisClient;

    /** 进程内兜底缓存的云端热词表标识 */
    private final AtomicReference<String> localVocabularyId = new AtomicReference<>("");

    /** 进程内兜底缓存的最近同步时间 */
    private final AtomicReference<String> localLastSyncAt = new AtomicReference<>("");

    /**
     * 读取当前云端热词表标识（Redis 命中时回填本地缓存，未命中时回退本地缓存）
     *
     * @return 云端热词表标识，未同步过时返回空字符串
     * @author xiaoqi
     * @date 2026-12-18
     */
    public String getVocabularyId() {
        String remote = hotspotRedisClient.getString(VOCABULARY_ID_KEY).orElse("").trim();
        if (!remote.isEmpty()) {
            localVocabularyId.set(remote);
            return remote;
        }
        return localVocabularyId.get();
    }

    /**
     * 读取最近一次云端热词表同步成功时间
     *
     * @return 同步时间文本（yyyy-MM-dd HH:mm:ss），未同步过时返回空字符串
     * @author xiaoqi
     * @date 2026-12-18
     */
    public String getLastSyncAt() {
        String remote = hotspotRedisClient.getString(LAST_SYNC_AT_KEY).orElse("").trim();
        if (!remote.isEmpty()) {
            localLastSyncAt.set(remote);
            return remote;
        }
        return localLastSyncAt.get();
    }

    /**
     * 保存云端热词表同步状态（同时更新 Redis 与本地兜底缓存）
     *
     * @param vocabularyId 云端热词表标识
     * @param lastSyncAt   本次同步成功时间（yyyy-MM-dd HH:mm:ss）
     * @author xiaoqi
     * @date 2026-12-18
     */
    public void saveSyncState(String vocabularyId, String lastSyncAt) {
        String safeId = vocabularyId == null ? "" : vocabularyId.trim();
        String safeTime = lastSyncAt == null ? "" : lastSyncAt.trim();
        localVocabularyId.set(safeId);
        localLastSyncAt.set(safeTime);
        if (!safeId.isEmpty()) {
            hotspotRedisClient.setString(VOCABULARY_ID_KEY, safeId);
        }
        if (!safeTime.isEmpty()) {
            hotspotRedisClient.setString(LAST_SYNC_AT_KEY, safeTime);
        }
    }
}
