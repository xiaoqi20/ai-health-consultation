package com.aihealth.module.consult.enums;

/**
 * AI 文本问诊请求生命周期状态
 *
 * @author xiaoqi
 * @date 2026-12-16
 */
public enum ConsultAskStatus {

    /** 已受理，正在生成或排队 */
    PROCESSING,
    /** 已成功保存完整回复 */
    COMPLETED,
    /** 生成失败或处理超时 */
    FAILED,
    /** 用户主动停止或连接中断 */
    CANCELLED;

    /**
     * 判断原始状态字符串是否与当前枚举一致
     *
     * @param raw 原始状态字符串
     * @return true 表示一致
     * @author xiaoqi
     * @date 2026-12-16
     */
    public boolean matches(String raw) {
        return raw != null && name().equalsIgnoreCase(raw.trim());
    }
}
