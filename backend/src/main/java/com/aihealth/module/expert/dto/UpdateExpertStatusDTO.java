package com.aihealth.module.expert.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 管理端切换在线专家接诊状态请求参数
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Data
public class UpdateExpertStatusDTO {

    /** 目标接诊状态（ONLINE / OFFLINE / DISABLED） */
    @NotBlank(message = "专家接诊状态不能为空")
    private String status;
}
