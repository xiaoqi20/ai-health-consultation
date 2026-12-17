package com.aihealth.module.consult.vo;

/**
 * 停止生成结果视图
 *
 * @param requestId 本次提问唯一标识
 * @param status    请求终态（PROCESSING / COMPLETED / FAILED / CANCELLED）
 * @author xiaoqi
 * @date 2026-12-16
 */
public record ConsultCancelVO(
        String requestId,
        String status
) {
}
