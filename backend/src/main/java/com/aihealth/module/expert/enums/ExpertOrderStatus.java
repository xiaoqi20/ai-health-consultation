package com.aihealth.module.expert.enums;

import lombok.Getter;

/**
 * 专家咨询会话订单状态枚举
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Getter
public enum ExpertOrderStatus {

    /** 进行中，可继续收发文字消息 */
    ACTIVE("进行中"),

    /** 已结束，仅支持查看历史消息记录 */
    COMPLETED("已结束"),

    /** 已取消 */
    CANCELLED("已取消");

    /** 订单状态中文展示标签 */
    private final String label;

    ExpertOrderStatus(String label) {
        this.label = label;
    }

    /**
     * 根据状态编码获取中文标签，未匹配时原样或返回默认标签
     *
     * @param statusCode 订单状态编码
     * @return 中文展示标签
     * @author xiaoqi
     * @date 2026-12-03
     */
    public static String resolveLabel(String statusCode) {
        if (statusCode == null || statusCode.trim().isEmpty()) {
            return "未知状态";
        }
        for (ExpertOrderStatus item : values()) {
            if (item.name().equalsIgnoreCase(statusCode.trim())) {
                return item.label;
            }
        }
        return statusCode;
    }
}
