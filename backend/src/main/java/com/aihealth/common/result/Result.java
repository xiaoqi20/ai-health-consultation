package com.aihealth.common.result;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 接口统一返回结果，所有接口都包成 {code, msg, data} 返回给前端
 *
 * @param <T> 实际业务数据的类型
 * @author xiaoqi
 * @date 2026-11-30
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class Result<T> {

    /** 状态码：0 表示成功，其他数字表示失败 */
    private int code;

    /** 返回给前端的提示信息 */
    private String msg;

    /** 实际返回的数据内容 */
    private T data;

    /**
     * 返回成功结果（不带具体数据）
     *
     * @param <T> 数据类型
     * @return 成功响应
     * @author xiaoqi
     * @date 2026-11-30
     */
    public static <T> Result<T> ok() {
        return new Result<>(ErrorCode.SUCCESS.getCode(), ErrorCode.SUCCESS.getDefaultMsg(), null);
    }

    /**
     * 返回成功结果（带上具体数据）
     *
     * @param data 要返回的数据
     * @param <T>  数据类型
     * @return 成功响应
     * @author xiaoqi
     * @date 2026-11-30
     */
    public static <T> Result<T> ok(T data) {
        return new Result<>(ErrorCode.SUCCESS.getCode(), ErrorCode.SUCCESS.getDefaultMsg(), data);
    }

    /**
     * 按错误码枚举返回失败结果
     *
     * @param errorCode 错误码枚举
     * @param <T>       数据类型
     * @return 失败响应
     * @author xiaoqi
     * @date 2026-11-30
     */
    public static <T> Result<T> fail(ErrorCode errorCode) {
        return new Result<>(errorCode.getCode(), errorCode.getDefaultMsg(), null);
    }

    /**
     * 返回自定义错误码和提示语的失败结果
     *
     * @param code 错误码
     * @param msg  错误提示语
     * @param <T>  数据类型
     * @return 失败响应
     * @author xiaoqi
     * @date 2026-11-30
     */
    public static <T> Result<T> fail(int code, String msg) {
        return new Result<>(code, msg, null);
    }
}
