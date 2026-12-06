package com.aihealth.module.expert.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 管理端切换附近医院启停状态请求参数
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Data
public class UpdateHospitalStatusDTO {

    /** 目标启停状态（ENABLED / DISABLED） */
    @NotBlank(message = "医院启停状态不能为空")
    private String status;
}
