package com.aihealth.module.subscription.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 患者端创建会员订阅订单请求参数
 *
 * @param planCode        所选订阅方案编码
 * @param payChannel      所选支付方式编码（MOCK_WECHAT / MOCK_ALIPAY / MOCK_BANK / MOCK_PAY）
 * @param agreedTerms     是否已阅读并同意会员服务协议与自动续费协议
 * @param clientRequestId 前端防重复提交唯一请求标识
 * @author xiaoqi
 * @date 2026-12-03
 */
public record CreateSubscriptionOrderDTO(
        @NotBlank(message = "请选择订阅方案")
        String planCode,

        @NotBlank(message = "请选择支付方式")
        String payChannel,

        @NotNull(message = "请先阅读并同意会员服务与自动续费协议")
        Boolean agreedTerms,

        @NotBlank(message = "缺少防重提交请求标识")
        @Size(max = 36, message = "请求标识长度不能超过 36 位")
        String clientRequestId
) {
}
