package com.aihealth.module.consult.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import lombok.Data;

/**
 * 新增或编辑每日小常识及推荐提问请求参数对象
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Data
public class SaveDailyTipDTO {

    /** 内容类型（DAILY_TIP 或 QUICK_PROMPT） */
    @NotBlank(message = "内容类型不能为空")
    private String tipType;

    /** 标题或推荐提问文案 */
    @NotBlank(message = "标题或推荐提问文案不能为空")
    @Size(max = 128, message = "标题或推荐提问文案长度不能超过 128 个字符")
    private String title;

    /** 常识正文内容或提问引导说明 */
    @NotBlank(message = "正文或引导说明不能为空")
    @Size(max = 2000, message = "正文或引导说明长度不能超过 2000 个字符")
    private String content;

    /** 内容出处说明 */
    @Size(max = 128, message = "内容出处长度不能超过 128 个字符")
    private String source;

    /** 指定展示日期（推荐提问无需指定时可空） */
    private LocalDate publishDate;

    /** 展示排序权重（越小越靠前） */
    @Min(value = 0, message = "排序权重不能小于 0")
    @Max(value = 9999, message = "排序权重不能超过 9999")
    private Integer sortOrder;

    /** 启停状态（默认 ENABLED） */
    private String status;
}
