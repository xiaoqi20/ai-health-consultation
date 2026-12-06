package com.aihealth.module.consult.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import lombok.Getter;

/**
 * 问一问运营内容类型枚举（每日小常识或推荐提问）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Getter
public enum DailyTipType {

    /** 每日健康小常识 */
    DAILY_TIP("DAILY_TIP", "每日健康小常识"),
    /** 问一问推荐提问 */
    QUICK_PROMPT("QUICK_PROMPT", "问一问推荐提问");

    /** 类型编码 */
    private final String code;

    /** 类型中文名称 */
    private final String label;

    DailyTipType(String code, String label) {
        this.code = code;
        this.label = label;
    }

    /**
     * 按编码严格解析运营内容类型，非法值抛出参数异常
     *
     * @param code 内容类型编码
     * @return 内容类型枚举
     * @author xiaoqi
     * @date 2026-12-06
     */
    public static DailyTipType fromCodeOrThrow(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "内容类型不能为空");
        }
        for (DailyTipType item : values()) {
            if (item.code.equalsIgnoreCase(code.trim())) {
                return item;
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的运营内容类型：" + code);
    }
}
