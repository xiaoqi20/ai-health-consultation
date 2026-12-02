package com.aihealth.module.device.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.device.entity.DeviceCatalog;
import com.aihealth.module.device.entity.UserDevice;
import com.aihealth.module.device.enums.DeviceCategory;
import com.aihealth.module.device.enums.DeviceConnectStatus;
import java.util.List;
import lombok.Builder;

/**
 * 用户已绑定监测设备列表与详情视图
 *
 * @param id                 用户设备主键
 * @param catalogId          关联兼容设备目录主键
 * @param category           设备类别编码
 * @param categoryLabel      设备类别中文名称
 * @param brand              设备品牌名称
 * @param modelName          设备型号名称
 * @param iconUrl            设备图标地址
 * @param deviceSn           设备序列号或模拟蓝牙识别码
 * @param aliasName          用户自定义设备名称
 * @param connectStatus      当前连接状态编码
 * @param connectStatusLabel 当前连接状态中文描述
 * @param supportedMetrics   支持采集的健康指标编码列表
 * @param connectGuide       蓝牙配对与连接帮助说明
 * @param lastSyncAt         最近一次同步成功时间（未同步过为空字符串）
 * @param createdAt          首次绑定时间
 * @param updatedAt          最近状态更新时间
 * @author xiaoqi
 * @date 2026-12-02
 */
@Builder
public record UserDeviceVO(
        Long id,
        Long catalogId,
        String category,
        String categoryLabel,
        String brand,
        String modelName,
        String iconUrl,
        String deviceSn,
        String aliasName,
        String connectStatus,
        String connectStatusLabel,
        List<String> supportedMetrics,
        String connectGuide,
        String lastSyncAt,
        String createdAt,
        String updatedAt
) {

    /**
     * 将用户绑定设备实体与对应目录信息组装为前端展示视图
     *
     * @param device           用户设备实体
     * @param catalog          关联设备目录实体（为空时提供安全默认文本）
     * @param supportedMetrics 解析后的支持指标编码列表
     * @return 用户设备展示视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static UserDeviceVO from(
            UserDevice device,
            DeviceCatalog catalog,
            List<String> supportedMetrics
    ) {
        String categoryCode = catalog == null ? "" : catalog.getCategory();
        return UserDeviceVO.builder()
                .id(device.getId())
                .catalogId(device.getCatalogId())
                .category(categoryCode)
                .categoryLabel(DeviceCategory.resolveLabel(categoryCode))
                .brand(catalog == null ? "" : catalog.getBrand())
                .modelName(catalog == null ? device.getAliasName() : catalog.getModelName())
                .iconUrl(catalog == null || catalog.getIconUrl() == null ? "" : catalog.getIconUrl())
                .deviceSn(device.getDeviceSn())
                .aliasName(device.getAliasName())
                .connectStatus(device.getConnectStatus())
                .connectStatusLabel(DeviceConnectStatus.resolveLabel(device.getConnectStatus()))
                .supportedMetrics(supportedMetrics == null ? List.of() : supportedMetrics)
                .connectGuide(catalog == null || catalog.getConnectGuide() == null ? "" : catalog.getConnectGuide())
                .lastSyncAt(DateTimeUtil.formatDateTime(device.getLastSyncAt()))
                .createdAt(DateTimeUtil.formatDateTime(device.getCreatedAt()))
                .updatedAt(DateTimeUtil.formatDateTime(device.getUpdatedAt()))
                .build();
    }
}
