package com.aihealth.module.knowledge.enums;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import java.util.Arrays;
import lombok.Getter;

/**
 * 知识库文档向量索引状态枚举
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@Getter
public enum KnowledgeIndexStatus {

    /** 待触发向量化入库 */
    PENDING("PENDING"),

    /** 正在切片并写入向量库 */
    INDEXING("INDEXING"),

    /** 已成功完成向量入库 */
    INDEXED("INDEXED"),

    /** 切片或向量入库失败 */
    FAILED("FAILED");

    /** 状态编码 */
    private final String code;

    KnowledgeIndexStatus(String code) {
        this.code = code;
    }

    /**
     * 校验并解析向量索引状态编码
     *
     * @param raw 外部传入的状态编码
     * @return 对应的向量索引状态枚举
     * @author xiaoqi
     * @date 2026-12-05
     */
    public static KnowledgeIndexStatus fromCodeOrThrow(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "向量索引状态不能为空");
        }
        String normalized = raw.trim().toUpperCase();
        return Arrays.stream(values())
                .filter(item -> item.code.equals(normalized))
                .findFirst()
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        "不支持的向量索引状态，仅支持：PENDING、INDEXING、INDEXED、FAILED"
                ));
    }
}
