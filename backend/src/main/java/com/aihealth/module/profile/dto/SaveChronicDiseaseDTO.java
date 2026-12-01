package com.aihealth.module.profile.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新增或编辑慢性病史的入参对象
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@Schema(description = "新增或编辑慢性病史入参")
public class SaveChronicDiseaseDTO {

    @Schema(description = "慢性病名称", example = "原发性高血压")
    @NotBlank(message = "慢性病名称不能为空")
    @Size(max = 100, message = "慢性病名称不能超过 100 个字符")
    private String diseaseName;

    @Schema(description = "确诊年份", example = "2022")
    @NotNull(message = "确诊年份不能为空")
    @Min(value = 1900, message = "确诊年份不能早于 1900 年")
    @Max(value = 2100, message = "确诊年份不能晚于 2100 年")
    private Integer diagnosedYear;

    @Schema(description = "补充备注", example = "每日规律服药监测血压")
    @Size(max = 255, message = "补充备注不能超过 255 个字符")
    private String remark;
}
