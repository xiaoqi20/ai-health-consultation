package com.aihealth.module.expert.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;

/**
 * 在线专家接诊状态枚举
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
public enum ExpertStatus {

    /** 在线接诊 */
    ONLINE,

    /** 离线休息 */
    OFFLINE,

    /** 已停用 */
    DISABLED;

    /**
     * 按编码解析并校验专家状态枚举（不区分大小写）
     *
     * @param code 状态编码文本
     * @return 规范化专家状态枚举
     * @author xiaoqi
     * @date 2026-12-06
     */
    public static ExpertStatus fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "专家接诊状态不能为空");
        }
        String normalized = code.trim().toUpperCase();
        for (ExpertStatus value : values()) {
            if (value.name().equals(normalized)) {
                return value;
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的专家接诊状态：" + code);
    }
}
