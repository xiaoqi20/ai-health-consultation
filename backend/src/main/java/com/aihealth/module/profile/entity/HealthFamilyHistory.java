package com.aihealth.module.profile.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 家族病史表对应的实体对象（对应数据库 health_family_history 表）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@TableName("health_family_history")
public class HealthFamilyHistory {

    /** 主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属患者用户 ID */
    private Long userId;

    /** 家庭成员关系：FATHER / MOTHER / SIBLING / GRANDPARENT / OTHER */
    private String relation;

    /** 家族病史名称 */
    private String diseaseName;

    /** 补充备注说明 */
    private String note;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
