package com.aihealth.module.expert.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 创建专家咨询会话订单请求参数
 *
 * @param consultType     咨询形式（当前默认仅支持文字咨询 TEXT）
 * @param clientRequestId 客户端生成的本次确认提交唯一幂等标识
 * @param confirmConsume  是否已明确确认本次预计积分消费与服务规则
 * @author xiaoqi
 * @date 2026-12-03
 */
public record CreateExpertOrderDTO(
        @Size(max = 16, message = "咨询形式编码长度不能超过 16 个字符")
        String consultType,
        @NotBlank(message = "缺少防重复提交请求标识")
        @Size(max = 48, message = "请求标识长度不能超过 48 个字符")
        String clientRequestId,
        @NotNull(message = "请先确认本次咨询消耗积分与服务规则")
        Boolean confirmConsume
) {
}
