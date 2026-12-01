package com.aihealth.module.profile.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import lombok.Data;

/**
 * 患者更新健康档案基本信息的入参对象（支持只传需要修改的字段）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@Schema(description = "更新健康档案基本信息入参")
public class UpdateBasicInfoDTO {

    @Schema(description = "真实姓名", example = "张小雨")
    @Size(max = 64, message = "姓名长度不能超过 64 个字符")
    private String realName;

    @Schema(description = "性别：UNKNOWN / MALE / FEMALE", example = "MALE")
    @Pattern(regexp = "^(UNKNOWN|MALE|FEMALE)$", message = "性别只能是 UNKNOWN、MALE 或 FEMALE")
    private String gender;

    @Schema(description = "血型：UNKNOWN / A / B / AB / O", example = "A")
    @Pattern(regexp = "^(UNKNOWN|A|B|AB|O)$", message = "血型只能是 UNKNOWN、A、B、AB 或 O")
    private String bloodType;

    @Schema(description = "身高（单位 cm）", example = "175.0")
    @DecimalMin(value = "30.0", message = "身高不能低于 30cm")
    @DecimalMax(value = "250.0", message = "身高不能高于 250cm")
    @Digits(integer = 3, fraction = 1, message = "身高最多保留 1 位小数")
    private BigDecimal heightCm;

    @Schema(description = "体重（单位 kg）", example = "68.5")
    @DecimalMin(value = "1.0", message = "体重不能低于 1kg")
    @DecimalMax(value = "300.0", message = "体重不能高于 300kg")
    @Digits(integer = 3, fraction = 1, message = "体重最多保留 1 位小数")
    private BigDecimal weightKg;

    @Schema(description = "是否授权 AI 问答读取本人档案", example = "true")
    private Boolean aiReadAuthorized;
}
