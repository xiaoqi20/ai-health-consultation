package com.aihealth.module.auth.mapper;

import com.aihealth.module.auth.entity.SysUser;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 患者用户基础信息数据访问接口
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
public interface SysUserMapper extends BaseMapper<SysUser> {

    /**
     * 原子扣减用户可用积分余额（仅当账号有效且当前余额足够时生效）
     *
     * @param userId 患者用户 ID
     * @param points 本次扣减积分数（正整数）
     * @return 受影响行数，返回 1 表示扣减成功，返回 0 表示余额不足或账号不可用
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Update("""
            UPDATE sys_user
            SET points_balance = points_balance - #{points}
            WHERE id = #{userId}
              AND deleted = 0
              AND status = 'ACTIVE'
              AND points_balance >= #{points}
            """)
    int deductPointsBalance(@Param("userId") Long userId, @Param("points") int points);

    /**
     * 原子增加用户可用积分余额（仅当账号有效且未逻辑删除时生效）
     *
     * @param userId 患者用户 ID
     * @param points 本次增加积分数（正整数）
     * @return 受影响行数，返回 1 表示增加成功，返回 0 表示账号不可用
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Update("""
            UPDATE sys_user
            SET points_balance = points_balance + #{points}
            WHERE id = #{userId}
              AND deleted = 0
              AND status = 'ACTIVE'
            """)
    int addPointsBalance(@Param("userId") Long userId, @Param("points") int points);

    /**
     * 显式清空指定用户的微信绑定标识（写入 NULL 避免空字符串触发唯一索引冲突）
     *
     * @param userId 患者用户 ID
     * @return 受影响行数
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Update("""
            UPDATE sys_user
            SET wx_openid = NULL
            WHERE id = #{userId}
              AND deleted = 0
            """)
    int clearWxOpenidByUserId(@Param("userId") Long userId);
}
