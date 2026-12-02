package com.aihealth.module.medication.vo;

import java.util.List;
import lombok.Builder;

/**
 * 我的用药列表聚合视图对象
 *
 * @param activeCount  当前处于服用期的计划总数
 * @param expiredCount 已过期或已停用的计划总数
 * @param list         按筛选条件返回的用药计划列表
 * @param todayPlans   今天需要服用的药物摘要清单
 * @author xiaoqi
 * @date 2026-12-02
 */
@Builder
public record MedicationListVO(
        long activeCount,
        long expiredCount,
        List<MedicationPlanVO> list,
        List<TodayMedicationVO> todayPlans
) {
}
