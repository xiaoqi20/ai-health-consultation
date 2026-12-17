package com.aihealth.common.result;

import lombok.Getter;

/**
 * 统一错误码定义（和前端约定一致，方便前端根据 code 做对应提示）
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Getter
public enum ErrorCode {

    SUCCESS(0, "ok"),
    BAD_REQUEST(40000, "参数校验失败"),
    UNAUTHORIZED(40100, "未登录或登录状态已失效"),
    FORBIDDEN(40300, "无权访问该资源"),
    CONFLICT(40900, "同一请求标识的提问内容或附件不一致"),
    REQUEST_PROCESSING(40901, "该请求正在处理中，请稍后确认结果"),
    REQUEST_CANCELLED(40902, "该请求已取消，如需重新生成请显式重试"),
    REQUEST_FAILED(40903, "该请求生成失败，如需重新生成请显式重试"),
    INTERNAL_ERROR(50000, "服务繁忙，请稍后重试");

    /** 业务状态码 */
    private final int code;

    /** 默认提示文字 */
    private final String defaultMsg;

    ErrorCode(int code, String defaultMsg) {
        this.code = code;
        this.defaultMsg = defaultMsg;
    }
}
