package com.aihealth.module.medication.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.medication.entity.MedicationPlan;
import com.aihealth.module.medication.enums.MedicationFreqType;
import com.aihealth.module.medication.enums.MedicationFreqUnit;
import com.aihealth.module.medication.enums.MedicationPlanStatus;
import com.aihealth.module.medication.enums.WxSubscribeStatus;
import java.util.List;
import lombok.Builder;

/**
 * 用药计划详情与列表项视图对象
 *
 * @param id                用药计划主键 ID
 * @param drugName          药品名称
 * @param dosage            单次用药剂量（如 1片、5mg）
 * @param startDate         开始服用日期（yyyy-MM-dd）
 * @param endDate           结束服用日期（yyyy-MM-dd，为空表示长期管理）
 * @param freqType          服用频率类型（DAILY / WEEKLY / MONTHLY / CUSTOM）
 * @param freqInterval      周期间隔步长（非自定义类型固定为 1）
 * @param freqUnit          周期单位（DAY / WEEK / MONTH）
 * @param freqLabel         服用频率可读中文描述（如 每天 / 每 2 天）
 * @param remindTimes       每日服药时间点列表（格式 HH:mm，已升序排列）
 * @param remark            服药备注（如 早餐后温水送服）
 * @param remindEnabled     是否开启用药提醒
 * @param wxSubscribeStatus 微信订阅消息授权状态编码
 * @param wxSubscribeLabel  微信订阅消息授权状态中文描述
 * @param status            当前实际生效状态编码（ACTIVE / EXPIRED / STOPPED）
 * @param statusLabel       当前状态中文标签（当前用药 / 已过期 / 已停用）
 * @param dueToday          今天是否轮到服药
 * @param createdAt         创建时间（yyyy-MM-dd HH:mm:ss）
 * @param updatedAt         更新时间（yyyy-MM-dd HH:mm:ss）
 * @author xiaoqi
 * @date 2026-12-02
 */
@Builder
public record MedicationPlanVO(
        Long id,
        String drugName,
        String dosage,
        String startDate,
        String endDate,
        String freqType,
        int freqInterval,
        String freqUnit,
        String freqLabel,
        List<String> remindTimes,
        String remark,
        boolean remindEnabled,
        String wxSubscribeStatus,
        String wxSubscribeLabel,
        String status,
        String statusLabel,
        boolean dueToday,
        String createdAt,
        String updatedAt
) {
    /**
     * 将用药计划实体与派生业务状态转换为前端展示视图
     *
     * @param plan            用药计划实体
     * @param effectiveStatus 结合当前日期计算出的真实生效状态
     * @param remindTimes     解析后的服药时间点列表
     * @param dueToday        今天是否轮到服药
     * @return 用药计划展示视图
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static MedicationPlanVO from(
            MedicationPlan plan,
            MedicationPlanStatus effectiveStatus,
            List<String> remindTimes,
            boolean dueToday
    ) {
        MedicationFreqType fType = MedicationFreqType.fromCode(plan.getFreqType());
        if (fType == null) {
            fType = MedicationFreqType.DAILY;
        }
        MedicationFreqUnit fUnit = MedicationFreqUnit.fromCode(plan.getFreqUnit());
        if (fUnit == null) {
            fUnit = MedicationFreqUnit.DAY;
        }
        int interval = plan.getFreqInterval() == null || plan.getFreqInterval() < 1
                ? 1
                : plan.getFreqInterval();
        WxSubscribeStatus subStatus = WxSubscribeStatus.fromCode(plan.getWxSubscribeStatus());
        if (subStatus == null) {
            subStatus = WxSubscribeStatus.NOT_ASKED;
        }

        String freqText = fType == MedicationFreqType.CUSTOM
                ? "每 " + interval + " " + fUnit.getLabel()
                : fType.getLabel();

        return MedicationPlanVO.builder()
                .id(plan.getId())
                .drugName(plan.getDrugName())
                .dosage(plan.getDosage())
                .startDate(plan.getStartDate().toString())
                .endDate(plan.getEndDate() == null ? null : plan.getEndDate().toString())
                .freqType(fType.name())
                .freqInterval(interval)
                .freqUnit(fUnit.name())
                .freqLabel(freqText)
                .remindTimes(remindTimes)
                .remark(plan.getRemark() == null ? "" : plan.getRemark())
                .remindEnabled(plan.getRemindEnabled() != null && plan.getRemindEnabled() == 1)
                .wxSubscribeStatus(subStatus.name())
                .wxSubscribeLabel(subStatus.getLabel())
                .status(effectiveStatus.name())
                .statusLabel(effectiveStatus.getLabel())
                .dueToday(dueToday)
                .createdAt(DateTimeUtil.formatDateTime(plan.getCreatedAt()))
                .updatedAt(DateTimeUtil.formatDateTime(plan.getUpdatedAt()))
                .build();
    }
}
