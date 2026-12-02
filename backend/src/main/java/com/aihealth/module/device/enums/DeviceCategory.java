package com.aihealth.module.device.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import lombok.Getter;

/**
 * 智能监测设备类别枚举
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Getter
public enum DeviceCategory {

    /** 电子血压计 */
    BLOOD_PRESSURE("血压计"),
    /** 血糖仪 */
    GLUCOMETER("血糖仪"),
    /** 指夹式血氧仪 */
    OXIMETER("血氧仪"),
    /** 智能运动手表 */
    SMART_WATCH("手表"),
    /** 智能体脂/体重秤 */
    SCALE("体重秤");

    /** 类别中文显示名称 */
    private final String label;

    /**
     * 构造设备类别枚举项
     *
     * @param label 类别中文显示名称
     * @author xiaoqi
     * @date 2026-12-02
     */
    DeviceCategory(String label) {
        this.label = label;
    }

    /**
     * 根据编码解析设备类别，不合法时抛出参数异常
     *
     * @param code 设备类别编码
     * @return 设备类别枚举
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static DeviceCategory fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "设备类别不能为空");
        }
        for (DeviceCategory item : values()) {
            if (item.name().equalsIgnoreCase(code.trim())) {
                return item;
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的设备类别：" + code);
    }

    /**
     * 根据编码安全转换为中文名称，无法匹配时返回“其他设备”
     *
     * @param code 设备类别编码
     * @return 类别中文名称
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static String resolveLabel(String code) {
        if (code == null || code.isBlank()) {
            return "其他设备";
        }
        for (DeviceCategory item : values()) {
            if (item.name().equalsIgnoreCase(code.trim())) {
                return item.label;
            }
        }
        return "其他设备";
    }
}
