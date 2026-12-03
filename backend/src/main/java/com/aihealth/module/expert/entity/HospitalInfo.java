package com.aihealth.module.expert.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 附近医院基础信息实体
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("hospital_info")
public class HospitalInfo {

    /** 医院主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 医院名称 */
    private String name;

    /** 医院等级标签 */
    private String levelTag;

    /** 所在省份 */
    private String province;

    /** 所在城市 */
    private String city;

    /** 详细地址 */
    private String address;

    /** 联系电话 */
    private String phone;

    /** 门诊及急诊营业时间 */
    private String businessHours;

    /** 纬度坐标 */
    private BigDecimal latitude;

    /** 经度坐标 */
    private BigDecimal longitude;

    /** 预留第三方挂号链接 */
    private String bookingUrl;

    /** 启用状态 */
    private String status;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 最后更新时间 */
    private LocalDateTime updatedAt;
}
