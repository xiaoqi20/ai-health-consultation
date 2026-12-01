package com.aihealth.module.profile.vo;

/**
 * 家族病史条目返回对象
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
public record FamilyHistoryVO(
        Long id,
        String relation,
        String diseaseName,
        String note
) {
}
