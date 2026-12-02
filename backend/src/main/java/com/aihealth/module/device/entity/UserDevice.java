package com.aihealth.module.device.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户已绑定监测设备实体
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("user_device")
public class UserDevice {

    /** 用户绑定设备主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属患者用户标识 */
    private Long userId;

    /** 关联兼容设备目录标识 */
    private Long catalogId;

    /** 设备序列号或模拟蓝牙识别码 */
    private String deviceSn;

    /** 用户自定义显示名称 */
    private String aliasName;

    /** 当前连接状态编码 */
    private String connectStatus;

    /** 最近一次数据同步成功时间 */
    private LocalDateTime lastSyncAt;

    /** 逻辑删除标记（0 为正常，1 为已移除） */
    @TableLogic
    private Integer deleted;

    /** 首次绑定时间 */
    private LocalDateTime createdAt;

    /** 最近状态或名称更新时间 */
    private LocalDateTime updatedAt;

    /**
     * 构造待落库的用户绑定设备实体
     *
     * @param userId        所属患者用户标识
     * @param catalogId     关联兼容设备目录标识
     * @param deviceSn      设备序列号或模拟蓝牙识别码
     * @param aliasName     用户自定义显示名称
     * @param connectStatus 初始连接状态编码
     * @param now           当前操作时间
     * @return 待插入的用户设备实体
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static UserDevice create(
            Long userId,
            Long catalogId,
            String deviceSn,
            String aliasName,
            String connectStatus,
            LocalDateTime now
    ) {
        return UserDevice.builder()
                .userId(userId)
                .catalogId(catalogId)
                .deviceSn(deviceSn)
                .aliasName(aliasName)
                .connectStatus(connectStatus)
                .deleted(0)
                .createdAt(now)
                .updatedAt(now)
                .build();
    }
}
