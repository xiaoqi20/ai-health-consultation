package com.aihealth.module.library.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

/**
 * 新建健康资料记录请求入参
 *
 * @param docType   资料类型编码（OUTPATIENT / INPATIENT / EXAM_REPORT / LAB_REPORT / PRESCRIPTION / OTHER）
 * @param visitDate 就诊或检查日期（yyyy-MM-dd）
 * @param title     可选资料标题（留空时由服务端按类型和日期生成）
 * @param remark    可选备注说明
 * @param fileIds   已上传成功的附件 ID 列表（1~9 个）
 * @author xiaoqi
 * @date 2026-12-01
 */
public record CreateHealthDocDTO(
        @NotBlank(message = "请选择资料库类型")
        String docType,

        @NotNull(message = "请选择就诊日期")
        LocalDate visitDate,

        @Size(max = 128, message = "资料标题最多 128 个字符")
        String title,

        @Size(max = 500, message = "备注最多 500 个字符")
        String remark,

        @NotEmpty(message = "请至少上传一个资料附件")
        @Size(max = 9, message = "单次最多关联 9 个资料附件")
        List<@NotNull(message = "附件 ID 不能为空") @Positive(message = "附件 ID 必须为正整数") Long> fileIds
) {
}
