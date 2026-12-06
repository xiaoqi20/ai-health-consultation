package com.aihealth.module.health.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 切换健康预警规则启停状态请求参数对象
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Data
public class UpdateWarningRuleStatusDTO {

    /** 目标启停状态（ENABLED 或 DISABLED） */
    @NotBlank(message = "规则状态不能为空")
    private String status;
}
