package com.aihealth.module.expert.service;

import com.aihealth.module.expert.vo.HospitalListVO;

/**
 * 附近医院查询与距离计算业务服务接口
 *
 * @author xiaoqi
 * @date 2026-12-03
 */
public interface HospitalService {

    /**
     * 根据可选经纬度、城市与关键词分页查询附近医院列表；无有效定位时返回距离暂不可用提示
     *
     * @param latitude  当前纬度（可选，有效范围 -90 ~ 90）
     * @param longitude 当前经度（可选，有效范围 -180 ~ 180）
     * @param city      城市筛选（为空或“全部”表示不限）
     * @param keyword   医院名称、地址或等级关键字
     * @param page      当前页码（从 1 开始）
     * @param pageSize  每页条数
     * @return 附近医院分页列表视图
     * @author xiaoqi
     * @date 2026-12-03
     */
    HospitalListVO listNearbyHospitals(
            Double latitude,
            Double longitude,
            String city,
            String keyword,
            Integer page,
            Integer pageSize
    );
}
