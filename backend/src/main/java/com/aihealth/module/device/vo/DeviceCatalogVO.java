package com.aihealth.module.device.vo;

import com.aihealth.module.device.entity.DeviceCatalog;
import com.aihealth.module.device.entity.UserDevice;
import com.aihealth.module.device.enums.DeviceCategory;
import java.util.List;
import lombok.Builder;

/**
 * 兼容智能监测设备目录条目视图
 *
 * @param id                 兼容设备目录主键
 * @param category           设备类别编码
 * @param categoryLabel      设备类别中文名称
 * @param brand              设备品牌名称
 * @param modelName          设备型号名称
 * @param iconUrl            设备图标地址
 * @param supportedMetrics   支持采集的健康指标编码列表
 * @param connectGuide       蓝牙配对与连接帮助说明
 * @param recommended        是否纳入推荐列表展示
 * @param boundByCurrentUser 当前登录用户是否已绑定该设备型号
 * @param boundDeviceId      当前用户已绑定时的设备记录主键（未绑定为空）
 * @param boundConnectStatus 当前用户已绑定时的连接状态编码（未绑定为空）
 * @author xiaoqi
 * @date 2026-12-02
 */
@Builder
public record DeviceCatalogVO(
        Long id,
        String category,
        String categoryLabel,
        String brand,
        String modelName,
        String iconUrl,
        List<String> supportedMetrics,
        String connectGuide,
        boolean recommended,
        boolean boundByCurrentUser,
        Long boundDeviceId,
        String boundConnectStatus
) {

    /**
     * 将兼容设备目录实体与当前用户绑定态组装为前端展示视图
     *
     * @param catalog          兼容设备目录实体
     * @param supportedMetrics 解析后的支持指标编码列表
     * @param recommended      是否标记为推荐型号
     * @param boundDevice      当前用户若已绑定该型号对应的设备实体（未绑定传 null）
     * @return 兼容设备目录视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static DeviceCatalogVO from(
            DeviceCatalog catalog,
            List<String> supportedMetrics,
            boolean recommended,
            UserDevice boundDevice
    ) {
        return DeviceCatalogVO.builder()
                .id(catalog.getId())
                .category(catalog.getCategory())
                .categoryLabel(DeviceCategory.resolveLabel(catalog.getCategory()))
                .brand(catalog.getBrand())
                .modelName(catalog.getModelName())
                .iconUrl(catalog.getIconUrl() == null ? "" : catalog.getIconUrl())
                .supportedMetrics(supportedMetrics == null ? List.of() : supportedMetrics)
                .connectGuide(catalog.getConnectGuide() == null ? "" : catalog.getConnectGuide())
                .recommended(recommended)
                .boundByCurrentUser(boundDevice != null)
                .boundDeviceId(boundDevice == null ? null : boundDevice.getId())
                .boundConnectStatus(boundDevice == null ? "" : boundDevice.getConnectStatus())
                .build();
    }
}
