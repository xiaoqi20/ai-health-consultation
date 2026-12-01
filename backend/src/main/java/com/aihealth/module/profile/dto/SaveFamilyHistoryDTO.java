package com.aihealth.module.profile.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新增或编辑家族病史的入参对象
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@Schema(description = "新增或编辑家族病史入参")
public class SaveFamilyHistoryDTO {

    @Schema(description = "家庭成员关系：FATHER / MOTHER / SIBLING / GRANDPARENT / OTHER", example = "FATHER")
    @NotBlank(message = "家庭成员关系不能为空")
    @Pattern(
            regexp = "^(FATHER|MOTHER|SIBLING|GRANDPARENT|OTHER)$",
            message = "家庭成员关系只能是 FATHER、MOTHER、SIBLING、GRANDPARENT 或 OTHER"
    )
    private String relation;

    @Schema(description = "家族病史名称", example = "高血压")
    @NotBlank(message = "家族病史名称不能为空")
    @Size(max = 100, message = "家族病史名称不能超过 100 个字符")
    private String diseaseName;

    @Schema(description = "补充说明", example = "约 50 岁时确诊")
    @Size(max = 255, message = "补充说明不能超过 255 个字符")
    private String note;
}
