package com.aihealth.module.consult.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;

/**
 * 批量导入语音医疗热词请求参数对象
 *
 * @author xiaoqi
 * @date 2026-12-18
 */
@Data
public class ImportVoiceHotwordDTO {

    /** 待导入的医疗热词条目列表 */
    @NotEmpty(message = "导入热词列表不能为空")
    @Size(max = 500, message = "单次批量导入不能超过 500 条")
    @Valid
    private List<SaveVoiceHotwordDTO> items;
}
