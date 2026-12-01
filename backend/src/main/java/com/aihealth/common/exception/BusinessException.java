package com.aihealth.common.exception;

import com.aihealth.common.result.ErrorCode;
import lombok.Getter;

/**
 * 自定义业务异常（业务逻辑不满足时直接抛出，由全局异常处理器转成 Result 返回）
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Getter
public class BusinessException extends RuntimeException {

    /** 业务错误码 */
    private final int code;

    /**
     * 使用默认错误码和默认提示创建业务异常
     *
     * @param errorCode 错误码枚举
     * @author xiaoqi
     * @date 2026-11-30
     */
    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getDefaultMsg());
        this.code = errorCode.getCode();
    }

    /**
     * 使用指定错误码枚举和自定义提示创建业务异常
     *
     * @param errorCode 错误码枚举
     * @param message   自定义提示信息
     * @author xiaoqi
     * @date 2026-11-30
     */
    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.code = errorCode.getCode();
    }

    /**
     * 直接传数字错误码和提示创建业务异常
     *
     * @param code    数字错误码
     * @param message 错误提示信息
     * @author xiaoqi
     * @date 2026-11-30
     */
    public BusinessException(int code, String message) {
        super(message);
        this.code = code;
    }
}
