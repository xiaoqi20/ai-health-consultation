package com.aihealth.module.expert.mapper;

import com.aihealth.module.expert.entity.ExpertProfile;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 在线专家资料数据访问接口
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
public interface ExpertProfileMapper extends BaseMapper<ExpertProfile> {

    /**
     * 原子递增指定专家的累计问诊量
     *
     * @param expertId 专家主键 ID
     * @return 受影响行数
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Update("""
            UPDATE expert_profile
            SET consult_count = consult_count + 1
            WHERE id = #{expertId}
              AND deleted = 0
            """)
    int incrementConsultCount(@Param("expertId") Long expertId);
}
