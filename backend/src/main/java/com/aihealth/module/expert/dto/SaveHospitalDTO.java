package com.aihealth.module.expert.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import lombok.Data;

/**
 * 管理端新增或编辑附近医院请求参数
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Data
public class SaveHospitalDTO {

    /** 医院名称 */
    @NotBlank(message = "医院名称不能为空")
    @Size(max = 128, message = "医院名称最多 128 个字符")
    private String name;

    /** 医院等级标签 */
    @Size(max = 32, message = "医院等级标签最多 32 个字符")
    private String levelTag;

    /** 所在省份 */
    @NotBlank(message = "所在省份不能为空")
    @Size(max = 32, message = "所在省份最多 32 个字符")
    private String province;

    /** 所在城市 */
    @NotBlank(message = "所在城市不能为空")
    @Size(max = 32, message = "所在城市最多 32 个字符")
    private String city;

    /** 详细地址 */
    @NotBlank(message = "详细地址不能为空")
    @Size(max = 255, message = "详细地址最多 255 个字符")
    private String address;

    /** 联系电话 */
    @Size(max = 32, message = "联系电话最多 32 个字符")
    private String phone;

    /** 门诊与营业时间 */
    @Size(max = 128, message = "营业时间说明最多 128 个字符")
    private String businessHours;

    /** GCJ-02 纬度 */
    @NotNull(message = "纬度坐标不能为空")
    @DecimalMin(value = "-90.0", message = "纬度范围为 -90 到 90")
    @DecimalMax(value = "90.0", message = "纬度范围为 -90 到 90")
    private BigDecimal latitude;

    /** GCJ-02 经度 */
    @NotNull(message = "经度坐标不能为空")
    @DecimalMin(value = "-180.0", message = "经度范围为 -180 到 180")
    @DecimalMax(value = "180.0", message = "经度范围为 -180 到 180")
    private BigDecimal longitude;

    /** 第三方预约挂号链接（可选） */
    @Size(max = 255, message = "挂号链接最多 255 个字符")
    private String bookingUrl;

    /** 启停状态（ENABLED / DISABLED，新增缺省为 ENABLED） */
    private String status;
}
