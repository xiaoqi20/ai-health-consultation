package com.aihealth.module.profile.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 慢性病史表对应的实体对象（对应数据库 health_chronic_disease 表）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@TableName("health_chronic_disease")
public class HealthChronicDisease {

    /** 主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属患者用户 ID */
    private Long userId;

    /** 慢性病名称 */
    private String diseaseName;

    /** 确诊年份（例如 2022） */
    private Integer diagnosedYear;

    /** 补充备注说明 */
    private String remark;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
