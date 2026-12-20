package com.aihealth.module.consult.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import lombok.Getter;

/**
 * 语音医疗热词分类枚举
 *
 * @author xiaoqi
 * @date 2026-12-18
 */
@Getter
public enum VoiceHotwordCategory {

    /** 药品 */
    DRUG("DRUG", "药品"),
    /** 症状 */
    SYMPTOM("SYMPTOM", "症状"),
    /** 检查 */
    EXAM("EXAM", "检查"),
    /** 科室 */
    DEPARTMENT("DEPARTMENT", "科室");

    /** 分类编码 */
    private final String code;

    /** 分类中文名称 */
    private final String label;

    VoiceHotwordCategory(String code, String label) {
        this.code = code;
        this.label = label;
    }

    /**
     * 按编码严格解析热词分类，非法值抛出参数异常
     *
     * @param code 分类编码
     * @return 热词分类枚举
     * @author xiaoqi
     * @date 2026-12-18
     */
    public static VoiceHotwordCategory fromCodeOrThrow(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "热词分类不能为空");
        }
        for (VoiceHotwordCategory item : values()) {
            if (item.code.equalsIgnoreCase(code.trim())) {
                return item;
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的热词分类：" + code);
    }
}
