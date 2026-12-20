package com.aihealth.module.consult.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import lombok.Getter;

/**
 * 语音医疗热词启停状态枚举
 *
 * @author xiaoqi
 * @date 2026-12-18
 */
@Getter
public enum VoiceHotwordStatus {

    /** 已启用 */
    ENABLED("ENABLED", "已启用"),
    /** 已停用 */
    DISABLED("DISABLED", "已停用");

    /** 状态编码 */
    private final String code;

    /** 状态中文名称 */
    private final String label;

    VoiceHotwordStatus(String code, String label) {
        this.code = code;
        this.label = label;
    }

    /**
     * 按编码严格解析热词启停状态，非法值抛出参数异常
     *
     * @param code 状态编码
     * @return 热词启停状态枚举
     * @author xiaoqi
     * @date 2026-12-18
     */
    public static VoiceHotwordStatus fromCodeOrThrow(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "热词状态不能为空");
        }
        for (VoiceHotwordStatus item : values()) {
            if (item.code.equalsIgnoreCase(code.trim())) {
                return item;
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的热词状态：" + code);
    }

    /**
     * 解析热词启停状态，空白时回退指定默认状态
     *
     * @param code          状态编码
     * @param defaultStatus 缺省状态
     * @return 热词启停状态枚举
     * @author xiaoqi
     * @date 2026-12-18
     */
    public static VoiceHotwordStatus fromCodeOrDefault(String code, VoiceHotwordStatus defaultStatus) {
        if (code == null || code.isBlank()) {
            return defaultStatus;
        }
        return fromCodeOrThrow(code);
    }
}
