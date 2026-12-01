package com.aihealth.module.library.vo;

import java.util.List;

/**
 * 健康资料列表项视图
 *
 * @param id           资料主键 ID
 * @param title        资料标题
 * @param docType      资料类型编码
 * @param docTypeLabel 资料类型中文名称
 * @param visitDate    就诊或检查日期（yyyy-MM-dd）
 * @param remark       备注说明
 * @param ocrStatus    文档文本提取状态（NONE / PENDING / SUCCESS / FAILED）
 * @param createdAt    创建时间（yyyy-MM-dd HH:mm:ss）
 * @param files        关联附件列表
 * @author xiaoqi
 * @date 2026-12-01
 */
public record HealthDocVO(
        Long id,
        String title,
        String docType,
        String docTypeLabel,
        String visitDate,
        String remark,
        String ocrStatus,
        String createdAt,
        List<HealthFileVO> files
) {
}
