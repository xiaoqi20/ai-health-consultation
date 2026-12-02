package com.aihealth.module.medication.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;

/**
 * 新增或编辑用药计划请求参数
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Data
public class SaveMedicationPlanDTO {

    /** 药品名称 */
    @NotBlank(message = "请输入药物名称")
    @Size(max = 100, message = "药物名称不能超过 100 个字符")
    private String drugName;

    /** 单次用药剂量 */
    @NotBlank(message = "请输入单次用药剂量")
    @Size(max = 64, message = "用药剂量不能超过 64 个字符")
    private String dosage;

    /** 用药开始日期（yyyy-MM-dd） */
    @NotBlank(message = "请选择开始用药日期")
    private String startDate;

    /** 用药结束日期（yyyy-MM-dd，可选） */
    private String endDate;

    /** 服用频率类型：DAILY / WEEKLY / MONTHLY / CUSTOM */
    @NotBlank(message = "请选择服用频率")
    private String freqType;

    /** 自定义频率步长（仅自定义频率时生效） */
    private Integer freqInterval;

    /** 自定义频率单位：DAY / WEEK / MONTH */
    private String freqUnit;

    /** 每日提醒时间点列表（格式 HH:mm） */
    @NotEmpty(message = "请至少添加一个服用时间点")
    @Size(max = 8, message = "单条计划最多设置 8 个服用时间点")
    private List<String> remindTimes;

    /** 服药备注 */
    @Size(max = 255, message = "服药备注不能超过 255 个字符")
    private String remark;

    /** 是否开启提醒（空时默认开启） */
    private Boolean remindEnabled;

    /** 编辑时允许显式切换停用或恢复状态 */
    private String status;
}
