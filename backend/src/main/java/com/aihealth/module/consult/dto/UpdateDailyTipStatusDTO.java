package com.aihealth.module.consult.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 切换每日小常识或推荐提问启停状态请求参数对象
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Data
public class UpdateDailyTipStatusDTO {

    /** 目标启停状态（ENABLED 或 DISABLED） */
    @NotBlank(message = "内容状态不能为空")
    private String status;
}
