package com.aihealth.module.auth.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 患者用户数据库实体（对应 sys_user 表）
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Data
@TableName("sys_user")
public class SysUser {

    /** 用户主键 ID（自增） */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 手机号（唯一登录账号，返回前端和记日志时必须打码） */
    private String phone;

    /** 加密后的密码（后续扩展密码登录用） */
    private String passwordHash;

    /** 微信小程序 OpenID（后续扩展微信快捷登录用） */
    private String wxOpenid;

    /** 用户昵称 */
    private String nickname;

    /** 用户头像地址 */
    private String avatarUrl;

    /** 会员状态：FREE 免费用户 / VIP 会员 */
    private String memberStatus;

    /** 当前会员到期时间 */
    private LocalDateTime memberExpireAt;

    /** 当前可用积分余额 */
    private Integer pointsBalance;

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
