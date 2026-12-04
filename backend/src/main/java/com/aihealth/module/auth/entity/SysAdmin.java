package com.aihealth.module.auth.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 后台管理员数据库实体（对应 sys_admin 表）
 *
 * @author xiaoqi
 * @date 2026-12-04
 */
@Data
@TableName("sys_admin")
public class SysAdmin {

    /** 管理员主键 ID（自增） */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 后台登录账号（唯一） */
    private String username;

    /** BCrypt 加密后的登录密码哈希（绝不明文返回给前端） */
    private String passwordHash;

    /** 管理员真实姓名 */
    private String realName;

    /** 管理员角色编码：SUPER_ADMIN 超级管理员 / CONTENT_ADMIN 内容管理员 */
    private String roleCode;

    /** 账号状态：ACTIVE 正常 / DISABLED 禁用 */
    private String status;

    /** 最近一次登录时间 */
    private LocalDateTime lastLoginAt;

    /** 逻辑删除标记：0 正常 / 1 已删除 */
    @TableLogic
    private Integer deleted;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 最后更新时间 */
    private LocalDateTime updatedAt;
}
