package com.aihealth.module.profile.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新增过敏史标签的入参对象
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@Schema(description = "新增过敏史标签入参")
public class CreateAllergyDTO {

    @Schema(description = "过敏原名称", example = "青霉素")
    @NotBlank(message = "过敏原名称不能为空")
    @Size(max = 64, message = "过敏原名称不能超过 64 个字符")
    private String allergenName;
}
