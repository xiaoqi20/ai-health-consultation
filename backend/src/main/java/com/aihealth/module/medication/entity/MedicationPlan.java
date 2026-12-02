package com.aihealth.module.medication.entity;

import com.aihealth.module.medication.enums.MedicationFreqType;
import com.aihealth.module.medication.enums.MedicationFreqUnit;
import com.aihealth.module.medication.enums.MedicationPlanStatus;
import com.aihealth.module.medication.enums.WxSubscribeStatus;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户用药计划实体
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("medication_plan")
public class MedicationPlan {

    /** 用药计划主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属患者用户 ID */
    private Long userId;

    /** 药品名称 */
    private String drugName;

    /** 单次用药剂量 */
    private String dosage;

    /** 开始服用日期 */
    private LocalDate startDate;

    /** 结束服用日期（空表示长期管理） */
    private LocalDate endDate;

    /** 服用频率类型 */
    private String freqType;

    /** 周期间隔步长 */
    private Integer freqInterval;

    /** 周期单位 */
    private String freqUnit;

    /** 每日提醒时间点列表序列化文本 */
    private String remindTimesJson;

    /** 服药备注 */
    private String remark;

    /** 是否开启用药提醒（1 开启 / 0 关闭） */
    private Integer remindEnabled;

    /** 微信订阅消息授权状态 */
    private String wxSubscribeStatus;

    /** 计划当前状态 */
    private String status;

    /** 逻辑删除标记 */
    @TableLogic
    private Integer deleted;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /**
     * 构造新创建的用药计划实体并填充默认初始状态
     *
     * @param userId          所属患者用户 ID
     * @param drugName        药品名称
     * @param dosage          单次用药剂量
     * @param startDate       开始服用日期
     * @param endDate         结束服用日期（可空）
     * @param freqType        服用频率类型
     * @param freqInterval    周期间隔步长
     * @param freqUnit        周期单位
     * @param remindTimesJson 序列化后的提醒时间点文本
     * @param remark          服药备注
     * @param remindEnabled   是否开启提醒
     * @param now             当前操作时间
     * @return 初始化完毕的用药计划实体
     * @author xiaoqi
     * @date 2026-12-02
     */
    public static MedicationPlan create(
            Long userId,
            String drugName,
            String dosage,
            LocalDate startDate,
            LocalDate endDate,
            MedicationFreqType freqType,
            int freqInterval,
            MedicationFreqUnit freqUnit,
            String remindTimesJson,
            String remark,
            boolean remindEnabled,
            LocalDateTime now
    ) {
        return MedicationPlan.builder()
                .userId(userId)
                .drugName(drugName)
                .dosage(dosage)
                .startDate(startDate)
                .endDate(endDate)
                .freqType(freqType.name())
                .freqInterval(freqInterval)
                .freqUnit(freqUnit.name())
                .remindTimesJson(remindTimesJson)
                .remark(remark)
                .remindEnabled(remindEnabled ? 1 : 0)
                .wxSubscribeStatus(WxSubscribeStatus.NOT_ASKED.name())
                .status(MedicationPlanStatus.ACTIVE.name())
                .deleted(0)
                .createdAt(now)
                .updatedAt(now)
                .build();
    }
}
