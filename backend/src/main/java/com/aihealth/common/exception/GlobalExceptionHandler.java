package com.aihealth.common.exception;

import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/**
 * 全局异常拦截器，把代码里抛出的各种异常统一包成 Result 格式返回给前端
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 处理自己抛出的业务异常
     *
     * @param ex 业务异常对象
     * @return 统一错误响应
     * @author xiaoqi
     * @date 2026-11-30
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Result<Void>> handleBusinessException(BusinessException ex) {
        // 1、如果是未登录错误就返回 HTTP 401，方便前端拦截跳回登录页；其他业务提示返回 HTTP 200
        HttpStatus status = ex.getCode() == ErrorCode.UNAUTHORIZED.getCode()
                ? HttpStatus.UNAUTHORIZED
                : HttpStatus.OK;
        // 2、把具体的业务错误码和提示文本返回给前端
        return ResponseEntity.status(status).body(Result.fail(ex.getCode(), ex.getMessage()));
    }

    /**
     * 处理 JSON 请求体里 @Valid 参数校验不通过的错误
     *
     * @param ex 参数校验异常
     * @return 参数错误提示响应
     * @author xiaoqi
     * @date 2026-11-30
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        // 1、取出第一个校验失败字段上的提示语
        FieldError fieldError = ex.getBindingResult().getFieldError();
        // 2、有自定义提示就用自定义的，没有就用默认提示
        String msg = fieldError != null && fieldError.getDefaultMessage() != null
                ? fieldError.getDefaultMessage()
                : ErrorCode.BAD_REQUEST.getDefaultMsg();
        return ResponseEntity.ok(Result.fail(ErrorCode.BAD_REQUEST.getCode(), msg));
    }

    /**
     * 处理 URL 路径或查询参数校验不通过的错误
     *
     * @param ex 方法参数校验异常
     * @return 参数错误提示响应
     * @author xiaoqi
     * @date 2026-11-30
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<Result<Void>> handleHandlerMethodValidation(HandlerMethodValidationException ex) {
        String msg = ex.getParameterValidationResults().stream()
                .flatMap(r -> r.getResolvableErrors().stream())
                .map(err -> err.getDefaultMessage())
                .filter(m -> m != null && !m.isBlank())
                .findFirst()
                .orElse(ErrorCode.BAD_REQUEST.getDefaultMsg());
        return ResponseEntity.ok(Result.fail(ErrorCode.BAD_REQUEST.getCode(), msg));
    }

    /**
     * 处理前端传来的 JSON 格式不对或者缺少请求体的情况
     *
     * @param ex 请求体解析异常
     * @return 格式错误提示响应
     * @author xiaoqi
     * @date 2026-11-30
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<Void>> handleHttpMessageNotReadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.ok(Result.fail(ErrorCode.BAD_REQUEST.getCode(), "请求参数格式不正确"));
    }

    /**
     * 处理上传文件超过系统允许大小的错误
     *
     * @param ex 文件大小超限异常
     * @return 参数错误提示响应
     * @author xiaoqi
     * @date 2026-12-01
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Result<Void>> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException ex) {
        return ResponseEntity.ok(Result.fail(ErrorCode.BAD_REQUEST.getCode(), "上传文件过大，单文件不能超过允许的大小限制"));
    }

    /**
     * 处理上传表单里缺少文件字段的错误
     *
     * @param ex 缺少文件参数异常
     * @return 参数错误提示响应
     * @author xiaoqi
     * @date 2026-12-01
     */
    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<Result<Void>> handleMissingServletRequestPart(MissingServletRequestPartException ex) {
        return ResponseEntity.ok(Result.fail(ErrorCode.BAD_REQUEST.getCode(), "请选择需要上传的文件"));
    }

    /**
     * 处理权限不足的访问
     *
     * @param ex 拒绝访问异常
     * @return HTTP 403 错误响应
     * @author xiaoqi
     * @date 2026-11-30
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Result<Void>> handleAccessDenied(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Result.fail(ErrorCode.FORBIDDEN));
    }

    /**
     * 处理数据库唯一索引冲突，转为标准业务参数错误提示前端
     *
     * @param ex 唯一键重复异常
     * @return 40000 业务提示响应
     * @author xiaoqi
     * @date 2026-12-06
     */
    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<Result<Void>> handleDuplicateKey(DuplicateKeyException ex) {
        log.warn("数据唯一约束冲突: {}", ex.getMessage());
        return ResponseEntity.ok(Result.fail(ErrorCode.BAD_REQUEST.getCode(), "数据已存在，请勿重复提交"));
    }

    /**
     * 兜底拦截未知系统异常，只记后端日志，不把具体代码报错暴露给前端
     *
     * @param ex 未预期的异常
     * @return 统一服务繁忙提示
     * @author xiaoqi
     * @date 2026-11-30
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleUnexpectedException(Exception ex) {
        log.error("未预期服务端异常: {}", ex.getMessage(), ex);
        return ResponseEntity.ok(Result.fail(ErrorCode.INTERNAL_ERROR));
    }
}
