package com.aihealth.module.expert.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.expert.entity.HospitalInfo;
import java.math.BigDecimal;

/**
 * 管理端附近医院视图对象
 *
 * @param id            医院主键 ID
 * @param name          医院名称
 * @param levelTag      医院等级标签
 * @param province      所在省份
 * @param city          所在城市
 * @param address       详细地址
 * @param phone         联系电话
 * @param businessHours 门诊及营业时间
 * @param latitude      GCJ-02 纬度
 * @param longitude     GCJ-02 经度
 * @param bookingUrl    第三方预约挂号链接
 * @param status        启停状态（ENABLED / DISABLED）
 * @param createdAt     创建时间（yyyy-MM-dd HH:mm:ss）
 * @param updatedAt     最近更新时间（yyyy-MM-dd HH:mm:ss）
 * @author xiaoqi
 * @date 2026-12-06
 */
public record AdminHospitalVO(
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
        String bookingUrl,
        String status,
        String createdAt,
        String updatedAt
) {

    /**
     * 从附近医院实体转换为管理端视图对象
     *
     * @param entity 附近医院实体
     * @return 管理端附近医院视图对象
     * @author xiaoqi
     * @date 2026-12-06
     */
    public static AdminHospitalVO from(HospitalInfo entity) {
        return new AdminHospitalVO(
                entity.getId(),
                entity.getName(),
                entity.getLevelTag() == null ? "" : entity.getLevelTag(),
                entity.getProvince(),
                entity.getCity(),
                entity.getAddress(),
                entity.getPhone() == null ? "" : entity.getPhone(),
                entity.getBusinessHours() == null ? "" : entity.getBusinessHours(),
                entity.getLatitude(),
                entity.getLongitude(),
                entity.getBookingUrl() == null ? "" : entity.getBookingUrl(),
                entity.getStatus(),
                DateTimeUtil.formatDateTime(entity.getCreatedAt()),
                DateTimeUtil.formatDateTime(entity.getUpdatedAt())
        );
    }
}
