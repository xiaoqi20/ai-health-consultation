package com.aihealth.module.expert.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import lombok.Data;

/**
 * 管理端新增或编辑在线专家请求参数
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Data
public class SaveExpertDTO {

    /** 专家姓名 */
    @NotBlank(message = "专家姓名不能为空")
    @Size(max = 64, message = "专家姓名最多 64 个字符")
    private String name;

    /** 专家头像地址（可选） */
    @Size(max = 255, message = "头像地址最多 255 个字符")
    private String avatarUrl;

    /** 职称 */
    @NotBlank(message = "专家职称不能为空")
    @Size(max = 64, message = "专家职称最多 64 个字符")
    private String title;

    /** 所属科室 */
    @NotBlank(message = "所属科室不能为空")
    @Size(max = 64, message = "所属科室最多 64 个字符")
    private String department;

    /** 执业医院名称 */
    @NotBlank(message = "执业医院不能为空")
    @Size(max = 128, message = "执业医院名称最多 128 个字符")
    private String hospitalName;

    /** 所在省份 */
    @NotBlank(message = "所在省份不能为空")
    @Size(max = 32, message = "所在省份最多 32 个字符")
    private String province;

    /** 所在城市 */
    @NotBlank(message = "所在城市不能为空")
    @Size(max = 32, message = "所在城市最多 32 个字符")
    private String city;

    /** 综合评分（可选，范围 1.00~5.00） */
    @DecimalMin(value = "1.00", message = "综合评分不能低于 1.00")
    @DecimalMax(value = "5.00", message = "综合评分不能高于 5.00")
    private BigDecimal rating;

    /** 累计问诊量（可选） */
    @Min(value = 0, message = "累计问诊量不能小于 0")
    private Integer consultCount;

    /** 擅长领域标签集合 */
    @NotEmpty(message = "请至少填写 1 个擅长领域标签")
    @Size(max = 10, message = "擅长领域标签最多 10 个")
    private List<String> specialtyTags;

    /** 个人履历简介 */
    @Size(max = 2000, message = "个人简介最多 2000 个字符")
    private String bio;

    /** 文字咨询单次消耗积分 */
    @NotNull(message = "文字咨询积分不能为空")
    @Min(value = 0, message = "文字咨询积分不能小于 0")
    @Max(value = 9999, message = "文字咨询积分不能超过 9999")
    private Integer textConsultPoints;

    /** 是否开放语音咨询 */
    private Boolean voiceEnabled;

    /** 是否开放视频咨询 */
    private Boolean videoEnabled;

    /** 接诊状态（ONLINE / OFFLINE / DISABLED，新增缺省为 ONLINE） */
    private String status;
}
