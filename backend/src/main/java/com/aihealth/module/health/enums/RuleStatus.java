package com.aihealth.module.health.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import lombok.Getter;

/**
 * 健康预警规则启停状态枚举
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Getter
public enum RuleStatus {

    /** 已启用 */
    ENABLED("ENABLED", "已启用"),
    /** 已停用 */
    DISABLED("DISABLED", "已停用");

    /** 状态编码 */
    private final String code;

    /** 状态中文名称 */
    private final String label;

    RuleStatus(String code, String label) {
        this.code = code;
        this.label = label;
    }

    /**
     * 严格按编码解析规则状态，不合法时抛出参数异常
     *
     * @param code 规则状态编码
     * @return 规则状态枚举
     * @author xiaoqi
     * @date 2026-12-06
     */
    public static RuleStatus fromCodeOrThrow(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "规则状态不能为空");
        }
        for (RuleStatus item : values()) {
            if (item.code.equalsIgnoreCase(code.trim())) {
                return item;
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的规则状态：" + code);
    }

    /**
     * 解析规则状态，空值时返回指定默认状态
     *
     * @param code          规则状态编码
     * @param defaultStatus 缺省状态
     * @return 规则状态枚举
     * @author xiaoqi
     * @date 2026-12-06
     */
    public static RuleStatus fromCodeOrDefault(String code, RuleStatus defaultStatus) {
        if (code == null || code.isBlank()) {
            return defaultStatus;
        }
        return fromCodeOrThrow(code);
    }
}
