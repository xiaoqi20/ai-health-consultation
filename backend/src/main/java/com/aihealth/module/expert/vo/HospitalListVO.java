package com.aihealth.module.expert.vo;

import java.util.List;

/**
 * 附近医院分页列表视图
 *
 * @param total             符合条件的医院总数
 * @param pageNum           当前页码（从 1 开始）
 * @param pageSize          每页条数
 * @param distanceAvailable 当前距离字段是否基于有效经纬度计算得出
 * @param locationHint      定位状态与距离说明提示文案
 * @param availableCities   可供筛选的城市选项列表
 * @param list              当前页医院列表
 * @author xiaoqi
 * @date 2026-12-03
 */
public record HospitalListVO(
        long total,
        long pageNum,
        long pageSize,
        Boolean distanceAvailable,
        String locationHint,
        List<String> availableCities,
        List<HospitalVO> list
) {
}
