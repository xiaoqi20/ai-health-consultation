package com.aihealth.module.consult.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 切换语音医疗热词启停状态请求参数对象
 *
 * @author xiaoqi
 * @date 2026-12-18
 */
@Data
public class UpdateVoiceHotwordStatusDTO {

    /** 目标启停状态（ENABLED 或 DISABLED） */
    @NotBlank(message = "热词状态不能为空")
    private String status;
}
