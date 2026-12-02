package com.aihealth.module.medication.dto;

import lombok.Data;

/**
 * 更新用药提醒开关及微信订阅授权状态请求参数
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Data
public class UpdateMedicationReminderDTO {

    /** 是否开启用药提醒 */
    private Boolean remindEnabled;

    /** 微信订阅授权状态 */
    private String wxSubscribeStatus;
}
