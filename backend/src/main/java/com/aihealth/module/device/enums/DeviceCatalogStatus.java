package com.aihealth.module.device.enums;

import lombok.Getter;

/**
 * 兼容设备目录启用状态枚举
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Getter
public enum DeviceCatalogStatus {

    /** 启用中，允许用户在添加设备时搜索与绑定 */
    ENABLED("启用"),
    /** 已停用，不对前端展示 */
    DISABLED("停用");

    /** 状态中文描述 */
    private final String label;

    /**
     * 构造目录状态枚举项
     *
     * @param label 状态中文描述
     * @author xiaoqi
     * @date 2026-12-02
     */
    DeviceCatalogStatus(String label) {
        this.label = label;
    }
}
