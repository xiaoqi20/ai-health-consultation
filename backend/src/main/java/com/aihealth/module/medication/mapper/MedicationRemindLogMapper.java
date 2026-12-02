package com.aihealth.module.medication.mapper;

import com.aihealth.module.medication.entity.MedicationRemindLog;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用药提醒触发日志数据访问层
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Mapper
public interface MedicationRemindLogMapper extends BaseMapper<MedicationRemindLog> {
}
