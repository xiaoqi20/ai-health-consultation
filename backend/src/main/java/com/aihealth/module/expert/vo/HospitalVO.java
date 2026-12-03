package com.aihealth.module.expert.vo;

import java.math.BigDecimal;

/**
 * 附近医院卡片信息视图
 *
 * @param id               医院主键 ID
 * @param name             医院名称
 * @param levelTag         医院等级标签
 * @param province         所在省份
 * @param city             所在城市
 * @param address          详细地址
 * @param phone            联系电话
 * @param businessHours    门诊与急诊营业时间
 * @param latitude         纬度坐标
 * @param longitude        经度坐标
 * @param distanceKm       基于有效定位计算的公里距离（定位不可用时为空）
 * @param distanceText     距离展示文案（如 1.2KM 或 距离暂不可用）
 * @param bookingAvailable 是否已接入在线预约挂号服务
 * @param bookingUrl       已接入挂号时的跳转链接
 * @param bookingNotice    未接入挂号时的明确替代指引说明
 * @author xiaoqi
 * @date 2026-12-03
 */
public record HospitalVO(
        Long id,
        String name,
        String levelTag,
        String province,
        String city,
        String address,
        String phone,
        String businessHours,
        BigDecimal latitude,
        BigDecimal longitude,
        Double distanceKm,
        String distanceText,
        Boolean bookingAvailable,
        String bookingUrl,
        String bookingNotice
) {
}
