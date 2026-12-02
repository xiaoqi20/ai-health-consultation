package com.aihealth.module.device.service;

import com.aihealth.module.device.dto.BindDeviceDTO;
import com.aihealth.module.device.dto.RenameDeviceDTO;
import com.aihealth.module.device.dto.SyncDeviceDTO;
import com.aihealth.module.device.dto.UpdateDeviceConnectionDTO;
import com.aihealth.module.device.vo.DeviceCatalogVO;
import com.aihealth.module.device.vo.DeviceSyncResultVO;
import com.aihealth.module.device.vo.UserDeviceVO;
import java.util.List;

/**
 * 智能监测设备管理服务接口（涵盖兼容目录检索、模拟连接及指标同步）
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
public interface DeviceService {

    /**
     * 按设备类别或关键字检索兼容设备目录，并附带当前用户的绑定态
     *
     * @param currentUserId 当前登录用户标识
     * @param category      筛选类别编码（ALL / RECOMMENDED / OTHER 或具体设备类别）
     * @param keyword       搜索关键字（匹配型号、品牌或类别名称）
     * @return 兼容设备目录视图列表
     * @author xiaoqi
     * @date 2026-12-02
     */
    List<DeviceCatalogVO> listCatalog(Long currentUserId, String category, String keyword);

    /**
     * 获取当前登录用户已绑定的监测设备列表
     *
     * @param currentUserId 当前登录用户标识
     * @return 用户已绑定设备列表视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    List<UserDeviceVO> listUserDevices(Long currentUserId);

    /**
     * 查询当前用户名下指定设备的详情
     *
     * @param currentUserId 当前登录用户标识
     * @param deviceId      用户设备主键标识
     * @return 用户设备详情视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    UserDeviceVO getUserDeviceDetail(Long currentUserId, Long deviceId);

    /**
     * 绑定并尝试连接一款兼容智能监测设备
     *
     * @param currentUserId 当前登录用户标识
     * @param dto           绑定与授权参数
     * @return 绑定后的设备最新视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    UserDeviceVO bindDevice(Long currentUserId, BindDeviceDTO dto);

    /**
     * 修改当前用户已绑定设备的自定义显示名称
     *
     * @param currentUserId 当前登录用户标识
     * @param deviceId      用户设备主键标识
     * @param dto           重命名请求参数
     * @return 更新后的设备视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    UserDeviceVO renameDevice(Long currentUserId, Long deviceId, RenameDeviceDTO dto);

    /**
     * 切换当前用户已绑定设备的连接状态（连接或断开）
     *
     * @param currentUserId 当前登录用户标识
     * @param deviceId      用户设备主键标识
     * @param dto           连接操作参数
     * @return 更新后的设备视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    UserDeviceVO updateConnection(Long currentUserId, Long deviceId, UpdateDeviceConnectionDTO dto);

    /**
     * 从已连接的智能监测设备同步一次模拟测量数据并评估健康预警
     *
     * @param currentUserId 当前登录用户标识
     * @param deviceId      用户设备主键标识
     * @param dto           同步可选配置参数
     * @return 同步结果与触发的预警列表视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    DeviceSyncResultVO syncDevice(Long currentUserId, Long deviceId, SyncDeviceDTO dto);

    /**
     * 移除当前用户已绑定的监测设备，并按确认策略决定是否同步清理历史数据
     *
     * @param currentUserId     当前登录用户标识
     * @param deviceId          用户设备主键标识
     * @param deleteHistoryData 是否同时删除该设备产生的历史测量记录
     * @author xiaoqi
     * @date 2026-12-02
     */
    void deleteDevice(Long currentUserId, Long deviceId, boolean deleteHistoryData);
}
