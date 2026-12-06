package com.aihealth.module.auth.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.auth.entity.SysAdmin;

/**
 * 后台管理员账号管理列表视图对象（脱敏不含密码哈希）
 *
 * @param id          管理员主键 ID
 * @param username    登录账号
 * @param realName    管理员姓名
 * @param roleCode    角色编码（SUPER_ADMIN / CONTENT_ADMIN）
 * @param status      账号状态（ACTIVE / DISABLED）
 * @param lastLoginAt 最近登录时间（yyyy-MM-dd HH:mm:ss，未登录时为 null）
 * @param createdAt   创建时间（yyyy-MM-dd HH:mm:ss）
 * @author xiaoqi
 * @date 2026-12-06
 */
public record AdminAccountVO(
        Long id,
        String username,
        String realName,
        String roleCode,
        String status,
        String lastLoginAt,
        String createdAt
) {

    /**
     * 从管理员实体转换为管理端列表视图对象
     *
     * @param entity 管理员持久化实体
     * @return 管理员账号视图对象
     * @author xiaoqi
     * @date 2026-12-06
     */
    public static AdminAccountVO from(SysAdmin entity) {
        return new AdminAccountVO(
                entity.getId(),
                entity.getUsername(),
                entity.getRealName(),
                entity.getRoleCode(),
                entity.getStatus(),
                entity.getLastLoginAt() == null ? null : DateTimeUtil.formatDateTime(entity.getLastLoginAt()),
                DateTimeUtil.formatDateTime(entity.getCreatedAt())
        );
    }
}
