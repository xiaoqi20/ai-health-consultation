package com.aihealth.module.auth.mapper;

import com.aihealth.module.auth.entity.SysAdmin;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 后台管理员账号数据访问接口
 *
 * @author xiaoqi
 * @date 2026-12-04
 */
public interface SysAdminMapper extends BaseMapper<SysAdmin> {

    /**
     * 按登录账号统计管理员数量（含逻辑删除历史记录，用于创建前唯一性校验）
     *
     * @param username 登录账号
     * @return 匹配记录数量
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Select("SELECT COUNT(1) FROM sys_admin WHERE username = #{username}")
    long countAllByUsername(@Param("username") String username);
}
