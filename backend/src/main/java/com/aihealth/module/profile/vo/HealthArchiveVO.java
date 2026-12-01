package com.aihealth.module.profile.vo;

import java.util.List;

/**
 * 患者完整健康档案总览返回对象（聚合基本信息、过敏史、慢性病史与家族病史）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
public record HealthArchiveVO(
        BasicInfoVO basicInfo,
        List<AllergyItemVO> allergies,
        List<ChronicDiseaseVO> chronicDiseases,
        List<FamilyHistoryVO> familyHistories
) {
}
