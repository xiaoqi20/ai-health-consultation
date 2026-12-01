package com.aihealth.module.profile.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 健康档案基本信息表对应的实体对象（和数据库 health_profile 表一一对应）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Data
@TableName("health_profile")
public class HealthProfile {

    /** 主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属患者用户 ID（和用户表 1 对 1 唯一绑定） */
    private Long userId;

    /** 真实姓名（用户主动录入） */
    private String realName;

    /** 性别：UNKNOWN 未知 / MALE 男 / FEMALE 女 */
    private String gender;

    /** 血型：UNKNOWN 未知 / A / B / AB / O */
    private String bloodType;

    /** 身高（单位 cm） */
    private BigDecimal heightCm;

    /** 体重（单位 kg） */
    private BigDecimal weightKg;

    /** 是否授权 AI 问答读取本人健康档案（1 允许 / 0 关闭） */
    private Integer aiReadAuthorized;

    /** 记录创建时间 */
    private LocalDateTime createdAt;

    /** 记录最近更新时间 */
    private LocalDateTime updatedAt;
}
