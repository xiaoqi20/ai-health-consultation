package com.aihealth.module.health.mapper;

import com.aihealth.module.health.entity.HealthWarningRecord;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户健康预警记录持久层映射接口
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Mapper
public interface HealthWarningRecordMapper extends BaseMapper<HealthWarningRecord> {
}
