package com.aihealth.module.profile.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 过敏史标签表对应的实体对象（对应数据库 health_allergy 表）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@TableName("health_allergy")
public class HealthAllergy {

    /** 主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属患者用户 ID */
    private Long userId;

    /** 过敏原名称（同一用户下不可重复） */
    private String allergenName;

    /** 创建时间 */
    private LocalDateTime createdAt;
}
