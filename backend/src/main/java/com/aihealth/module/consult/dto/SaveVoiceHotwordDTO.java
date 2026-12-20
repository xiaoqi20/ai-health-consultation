package com.aihealth.module.consult.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;

/**
 * 新增或编辑语音医疗热词请求参数对象
 *
 * @author xiaoqi
 * @date 2026-12-18
 */
@Data
public class SaveVoiceHotwordDTO {

    /** 标准医学术语 */
    @NotBlank(message = "标准医学术语不能为空")
    @Size(max = 64, message = "标准医学术语长度不能超过 64 个字符")
    private String term;

    /** 常见误识变体词组列表 */
    @Size(max = 30, message = "单个术语最多维护 30 个误识变体")
    private List<String> aliases;

    /** 医学分类编码（DRUG / SYMPTOM / EXAM / DEPARTMENT） */
    @NotBlank(message = "热词分类不能为空")
    private String category;

    /** 云端热词权重（1~5，缺省为 4） */
    @Min(value = 1, message = "热词权重不能小于 1")
    @Max(value = 5, message = "热词权重不能超过 5")
    private Integer weight;

    /** 启停状态（默认 ENABLED） */
    private String status;
}
