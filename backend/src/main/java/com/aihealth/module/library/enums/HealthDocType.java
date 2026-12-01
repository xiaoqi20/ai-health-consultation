package com.aihealth.module.library.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import java.util.Arrays;
import java.util.List;
import lombok.Getter;

/**
 * 健康资料类型枚举（与数据库 health_doc.doc_type 字段约定保持一致）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Getter
public enum HealthDocType {

    OUTPATIENT("OUTPATIENT", "门诊病历"),
    INPATIENT("INPATIENT", "住院病历"),
    EXAM_REPORT("EXAM_REPORT", "检查报告"),
    LAB_REPORT("LAB_REPORT", "检验报告"),
    PRESCRIPTION("PRESCRIPTION", "处方单"),
    OTHER("OTHER", "其他资料");

    /** 存储在数据库里的编码 */
    private final String code;

    /** 页面展示的中文名称 */
    private final String label;

    HealthDocType(String code, String label) {
        this.code = code;
        this.label = label;
    }

    /**
     * 个人中心默认展示的 4 个高频主分类
     *
     * @return 主分类枚举列表
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static List<HealthDocType> mainProfileCategories() {
        return List.of(OUTPATIENT, INPATIENT, EXAM_REPORT, LAB_REPORT);
    }

    /**
     * 校验并解析前端传入的资料类型编码（非法编码时抛出参数错误）
     *
     * @param code 资料类型编码
     * @return 对应的枚举值
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static HealthDocType requireValid(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择资料库类型");
        }
        String normalized = code.trim();
        return Arrays.stream(values())
                .filter(item -> item.code.equals(normalized))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "不支持的资料库类型: " + normalized));
    }

    /**
     * 根据数据库编码安全转换成中文名称（兜底返回“其他资料”）
     *
     * @param code 资料类型编码
     * @return 中文显示名
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static String labelOf(String code) {
        return Arrays.stream(values())
                .filter(item -> item.code.equals(code))
                .map(HealthDocType::getLabel)
                .findFirst()
                .orElse(OTHER.label);
    }
}
