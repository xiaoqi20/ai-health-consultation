package com.aihealth.module.expert.service.impl;

import com.aihealth.module.expert.entity.HospitalInfo;
import com.aihealth.module.expert.mapper.HospitalInfoMapper;
import com.aihealth.module.expert.service.HospitalService;
import com.aihealth.module.expert.vo.HospitalListVO;
import com.aihealth.module.expert.vo.HospitalVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 附近医院查询与 Haversine 球面距离计算服务实现
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
@Service
@RequiredArgsConstructor
public class HospitalServiceImpl implements HospitalService {

    /** 医院启用状态编码 */
    private static final String STATUS_ENABLED = "ENABLED";

    /** 地球平均半径（公里） */
    private static final double EARTH_RADIUS_KM = 6371.0;

    /** 全部城市筛选项文本 */
    private static final String ALL_CITY_OPTION = "全部";

    /** 定位不可用时的距离占位文本 */
    private static final String DISTANCE_UNAVAILABLE_TEXT = "距离暂不可用";

    /** 未接入第三方挂号服务时的明确说明文案 */
    private static final String DEFAULT_BOOKING_NOTICE =
            "第三方在线挂号服务暂未接入，请拨打医院官方电话或通过医院官方渠道预约挂号。";

    private final HospitalInfoMapper hospitalInfoMapper;

    /**
     * 根据可选经纬度、城市及关键词分页查询附近医院；无有效定位时不伪造距离
     *
     * @param latitude  当前定位纬度（可选）
     * @param longitude 当前定位经度（可选）
     * @param city      城市筛选条件（可选）
     * @param keyword   搜索关键词（可选）
     * @param page      当前页码（从 1 开始）
     * @param pageSize  每页条数
     * @return 附近医院分页列表视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    @Override
    public HospitalListVO listNearbyHospitals(
            Double latitude,
            Double longitude,
            String city,
            String keyword,
            Integer page,
            Integer pageSize
    ) {
        // 1、规范化分页与过滤参数
        int safePage = page == null || page < 1 ? 1 : page;
        int safePageSize = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, 50);
        String normalizedCity = normalizeCityFilter(city);
        String normalizedKeyword = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        boolean distanceAvailable = isValidCoordinate(latitude, longitude);

        // 2、查询全部启用中的医院记录并提取城市选项
        List<HospitalInfo> allHospitals = hospitalInfoMapper.selectList(
                new LambdaQueryWrapper<HospitalInfo>()
                        .eq(HospitalInfo::getStatus, STATUS_ENABLED)
                        .orderByAsc(HospitalInfo::getId)
        );
        List<String> availableCities = extractAvailableCities(allHospitals);

        // 3、过滤并计算每家医院的距离及挂号状态
        List<HospitalVO> matched = new ArrayList<>();
        for (HospitalInfo hospital : allHospitals) {
            if (!normalizedCity.isEmpty() && !normalizedCity.equals(safeText(hospital.getCity()))) {
                continue;
            }
            if (!normalizedKeyword.isEmpty() && !matchesKeyword(hospital, normalizedKeyword)) {
                continue;
            }
            matched.add(toHospitalVO(hospital, distanceAvailable, latitude, longitude));
        }

        // 4、定位有效时按距离由近及远排序，定位不可用时按主键顺序排列
        if (distanceAvailable) {
            matched.sort(Comparator
                    .comparing(HospitalVO::distanceKm, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(HospitalVO::id));
        }

        // 5、执行分页切片并组装定位提示信息
        int total = matched.size();
        int fromIndex = Math.min((safePage - 1) * safePageSize, total);
        int toIndex = Math.min(fromIndex + safePageSize, total);
        List<HospitalVO> pageList = matched.subList(fromIndex, toIndex);
        String locationHint = distanceAvailable
                ? "已根据当前位置按距离由近及远排序"
                : "未获取有效定位，当前暂不计算距离；您可授权定位或按城市筛选医院";

        return new HospitalListVO(
                total,
                safePage,
                safePageSize,
                distanceAvailable,
                locationHint,
                availableCities,
                pageList
        );
    }

    /**
     * 提取供前端回退筛选的城市选项列表（首位固定为“全部”）
     *
     * @param hospitals 已启用的医院实体列表
     * @return 去重有序的城市名称列表
     * @author xiaoqi
     * @date 2026-12-03
     */
    private List<String> extractAvailableCities(List<HospitalInfo> hospitals) {
        Set<String> cities = new LinkedHashSet<>();
        cities.add(ALL_CITY_OPTION);
        for (HospitalInfo hospital : hospitals) {
            String city = safeText(hospital.getCity());
            if (!city.isEmpty()) {
                cities.add(city);
            }
        }
        return new ArrayList<>(cities);
    }

    /**
     * 将医院实体转换为前端卡片展示视图
     *
     * @param hospital          医院实体
     * @param distanceAvailable 当前定位是否可用
     * @param userLat           用户当前纬度
     * @param userLng           用户当前经度
     * @return 医院视图对象
     * @author xiaoqi
     * @date 2026-12-03
     */
    private HospitalVO toHospitalVO(
            HospitalInfo hospital,
            boolean distanceAvailable,
            Double userLat,
            Double userLng
    ) {
        Double distanceKm = null;
        String distanceText = DISTANCE_UNAVAILABLE_TEXT;
        if (distanceAvailable && hospital.getLatitude() != null && hospital.getLongitude() != null) {
            double rawKm = calculateHaversineKm(
                    userLat,
                    userLng,
                    hospital.getLatitude().doubleValue(),
                    hospital.getLongitude().doubleValue()
            );
            distanceKm = BigDecimal.valueOf(rawKm).setScale(1, RoundingMode.HALF_UP).doubleValue();
            distanceText = formatDistanceText(rawKm, distanceKm);
        }

        String bookingUrl = safeText(hospital.getBookingUrl());
        boolean bookingAvailable = !bookingUrl.isEmpty();
        String bookingNotice = bookingAvailable ? "" : DEFAULT_BOOKING_NOTICE;

        return new HospitalVO(
                hospital.getId(),
                safeText(hospital.getName()),
                safeText(hospital.getLevelTag()),
                safeText(hospital.getProvince()),
                safeText(hospital.getCity()),
                safeText(hospital.getAddress()),
                safeText(hospital.getPhone()),
                safeText(hospital.getBusinessHours()),
                hospital.getLatitude(),
                hospital.getLongitude(),
                distanceKm,
                distanceText,
                bookingAvailable,
                bookingUrl,
                bookingNotice
        );
    }

    /**
     * 校验证明定位经纬度是否真实有效（排除越界、非数字及全零占位坐标）
     *
     * @param latitude  纬度
     * @param longitude 经度
     * @return 是否为有效定位坐标
     * @author xiaoqi
     * @date 2026-12-03
     */
    private boolean isValidCoordinate(Double latitude, Double longitude) {
        if (latitude == null || longitude == null) {
            return false;
        }
        if (latitude.isNaN() || latitude.isInfinite() || longitude.isNaN() || longitude.isInfinite()) {
            return false;
        }
        if (latitude < -90.0 || latitude > 90.0 || longitude < -180.0 || longitude > 180.0) {
            return false;
        }
        return !(Double.compare(latitude, 0.0) == 0 && Double.compare(longitude, 0.0) == 0);
    }

    /**
     * 使用 Haversine 公式计算两组经纬度之间的球面距离（单位：公里）
     *
     * @param lat1 起点纬度
     * @param lng1 起点经度
     * @param lat2 终点纬度
     * @param lng2 终点经度
     * @return 两点球面距离（公里）
     * @author xiaoqi
     * @date 2026-12-03
     */
    private double calculateHaversineKm(double lat1, double lng1, double lat2, double lng2) {
        double latDistance = Math.toRadians(lat2 - lat1);
        double lngDistance = Math.toRadians(lng2 - lng1);
        double a = Math.sin(latDistance / 2) * Math.sin(latDistance / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(lngDistance / 2) * Math.sin(lngDistance / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_KM * c;
    }

    /**
     * 格式化距离展示文案（小于 1 公里显示为米，大于等于 1 公里显示为 KM）
     *
     * @param rawKm     原始公里距离
     * @param roundedKm 保留一位小数后的公里数
     * @return 友好距离展示文本
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String formatDistanceText(double rawKm, double roundedKm) {
        if (rawKm < 1.0) {
            long meters = Math.max(10L, Math.round(rawKm * 1000.0));
            return meters + "m";
        }
        return roundedKm + "KM";
    }

    /**
     * 规范化城市过滤字段
     *
     * @param city 原始城市输入
     * @return 规范化后的城市名称，不限城市时返回空串
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String normalizeCityFilter(String city) {
        if (city == null) {
            return "";
        }
        String trimmed = city.trim();
        return ALL_CITY_OPTION.equals(trimmed) || "全国".equals(trimmed) ? "" : trimmed;
    }

    /**
     * 判断医院信息是否命中搜索关键词
     *
     * @param hospital          医院实体
     * @param normalizedKeyword 小写化关键词
     * @return 是否命中
     * @author xiaoqi
     * @date 2026-12-03
     */
    private boolean matchesKeyword(HospitalInfo hospital, String normalizedKeyword) {
        String combined = (safeText(hospital.getName()) + " "
                + safeText(hospital.getLevelTag()) + " "
                + safeText(hospital.getCity()) + " "
                + safeText(hospital.getAddress())).toLowerCase(Locale.ROOT);
        return combined.contains(normalizedKeyword);
    }

    /**
     * 将空值转换为安全非空文本
     *
     * @param value 原始文本
     * @return 去除前后空白后的文本
     * @author xiaoqi
     * @date 2026-12-03
     */
    private String safeText(String value) {
        return value == null ? "" : value.trim();
    }
}
