package com.aihealth.module.device.mapper;

import com.aihealth.module.device.entity.UserDevice;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户绑定设备数据访问接口
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Mapper
public interface UserDeviceMapper extends BaseMapper<UserDevice> {
}
