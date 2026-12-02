package com.aihealth.module.device.mapper;

import com.aihealth.module.device.entity.DeviceCatalog;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 兼容设备目录数据访问接口
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Mapper
public interface DeviceCatalogMapper extends BaseMapper<DeviceCatalog> {
}
