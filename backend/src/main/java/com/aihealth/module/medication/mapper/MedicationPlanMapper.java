package com.aihealth.module.medication.mapper;

import com.aihealth.module.medication.entity.MedicationPlan;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户用药计划数据访问层
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Mapper
public interface MedicationPlanMapper extends BaseMapper<MedicationPlan> {
}
