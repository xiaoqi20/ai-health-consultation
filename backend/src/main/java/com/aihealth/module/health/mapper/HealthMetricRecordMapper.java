package com.aihealth.module.health.mapper;

import com.aihealth.module.health.entity.HealthMetricRecord;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 健康指标测量记录持久层映射接口
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Mapper
public interface HealthMetricRecordMapper extends BaseMapper<HealthMetricRecord> {
}
