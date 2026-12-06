package com.aihealth.common.cache;

/**
 * 热点配置本地快照失效处理器接口（供 Redis 广播订阅者回调）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
public interface HotspotCacheEvictHandler {

    /**
     * 获取当前缓存组件对应的业务域名称
     *
     * @return 缓存域唯一标识
     * @author xiaoqi
     * @date 2026-12-06
     */
    String cacheName();

    /**
     * 仅清空本机内存中的 L1 不可变快照（不再次触发 Redis 删除与广播）
     *
     * @author xiaoqi
     * @date 2026-12-06
     */
    void evictLocalOnly();
}
