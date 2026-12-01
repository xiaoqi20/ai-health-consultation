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
