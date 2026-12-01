package com.aihealth.module.profile.vo;

/**
 * 慢性病史条目返回对象
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
public record ChronicDiseaseVO(
        Long id,
        String diseaseName,
        Integer diagnosedYear,
        String remark
) {
}
