package com.aihealth.module.knowledge.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import java.util.Arrays;
import lombok.Getter;

/**
 * 知识库文档内容审校状态枚举
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@Getter
public enum KnowledgeReviewStatus {

    /** 草稿状态，尚未生效 */
    DRAFT("DRAFT"),

    /** 已审校通过并生效 */
    APPROVED("APPROVED"),

    /** 已归档停用，不参与新召回 */
    ARCHIVED("ARCHIVED");

    /** 审校状态编码 */
    private final String code;

    KnowledgeReviewStatus(String code) {
        this.code = code;
    }

    /**
     * 校验并解析内容审校状态编码
     *
     * @param raw 外部传入的审校状态编码
     * @return 对应的内容审校状态枚举
     * @author xiaoqi
     * @date 2026-12-05
     */
    public static KnowledgeReviewStatus fromCodeOrThrow(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "审校状态不能为空");
        }
        String normalized = raw.trim().toUpperCase();
        return Arrays.stream(values())
                .filter(item -> item.code.equals(normalized))
                .findFirst()
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        "不支持的审校状态，仅支持：DRAFT、APPROVED、ARCHIVED"
                ));
    }
}
