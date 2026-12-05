package com.aihealth.module.knowledge.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import java.util.Arrays;
import lombok.Getter;

/**
 * 医学知识库分类标签枚举
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@Getter
public enum KnowledgeCategory {

    /** 内科科普与常见病指引 */
    INTERNAL_MEDICINE("内科"),

    /** 慢性病日常监测与生活方式管理 */
    CHRONIC_DISEASE("慢病"),

    /** 用药安全与联用注意事项 */
    MEDICATION_SAFETY("用药安全"),

    /** 急危重症风险识别与就医提示 */
    EMERGENCY_NOTICE("急诊提示");

    /** 分类中文标签 */
    private final String label;

    KnowledgeCategory(String label) {
        this.label = label;
    }

    /**
     * 校验并规范化医学分类标签，不支持的分类直接拒绝
     *
     * @param raw 外部传入的分类文本
     * @return 规范化后的分类枚举值
     * @author xiaoqi
     * @date 2026-12-05
     */
    public static KnowledgeCategory fromLabelOrThrow(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "医学分类不能为空");
        }
        String trimmed = raw.trim();
        return Arrays.stream(values())
                .filter(item -> item.label.equals(trimmed))
                .findFirst()
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        "不支持的医学分类，仅支持：内科、慢病、用药安全、急诊提示"
                ));
    }
}
