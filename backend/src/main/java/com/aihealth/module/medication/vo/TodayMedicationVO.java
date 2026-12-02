package com.aihealth.module.medication.vo;

import java.util.List;
import lombok.Builder;

/**
 * 今日待服药物摘要视图对象
 *
 * @param planId        所属用药计划主键 ID
 * @param drugName      药品名称
 * @param dosage        单次用药剂量
 * @param remindTimes   今日服药时间点列表（格式 HH:mm）
 * @param remindEnabled 是否已开启用药提醒
 * @param remark        服药备注
 * @author xiaoqi
 * @date 2026-12-02
 */
@Builder
public record TodayMedicationVO(
        Long planId,
        String drugName,
        String dosage,
        List<String> remindTimes,
        boolean remindEnabled,
        String remark
) {
    /**
     * 从完整的用药计划视图中提取今日待服摘要信息
     *
     * @param plan 用药计划完整视图对象
     * @return 今日待服药物摘要视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static TodayMedicationVO from(MedicationPlanVO plan) {
        return TodayMedicationVO.builder()
                .planId(plan.id())
                .drugName(plan.drugName())
                .dosage(plan.dosage())
                .remindTimes(plan.remindTimes())
                .remindEnabled(plan.remindEnabled())
                .remark(plan.remark())
                .build();
    }
}
