package com.aihealth.module.medication.vo;

import java.util.List;
import lombok.Builder;

/**
 * 批量更新用药提醒配置响应视图对象
 *
 * @param updatedCount 本次同步更新的当前用药计划条数
 * @param plans        更新后的当前有效用药计划列表
 * @author xiaoqi
 * @date 2026-12-02
 */
@Builder
public record BatchReminderUpdateVO(
        int updatedCount,
        List<MedicationPlanVO> plans
) {
}
