package com.aihealth.module.profile.vo;

import java.math.BigDecimal;

/**
 * 健康档案基本信息返回对象
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
public record BasicInfoVO(
        String realName,
        String gender,
        String bloodType,
        BigDecimal heightCm,
        BigDecimal weightKg,
        boolean aiReadAuthorized
) {
}
