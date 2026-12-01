package com.aihealth.module.library.mapper;

import com.aihealth.module.library.entity.HealthDoc;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 健康资料库记录表 Mapper
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Mapper
public interface HealthDocMapper extends BaseMapper<HealthDoc> {
}
