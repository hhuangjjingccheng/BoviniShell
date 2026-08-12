package com.jgl.bovinishell.exception;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * 统一异常基类。
 * 所有系统抽象出的三类异常（ProgramException, ServerException, OtherException）均继承此类。
 */
public abstract class BaseException extends RuntimeException {
    private final ErrorCode errorCode;
    private final ExceptionCategory category;
    private final LocalDateTime timestamp;
    private final Map<String, Object> contextMap = new HashMap<>();

    /**
     * 构造函数，基于异常类别和错误码。
     *
     * @param category 异常类别
     * @param errorCode 错误码
     */
    public BaseException(ExceptionCategory category, ErrorCode errorCode) {
        super(errorCode != null ? errorCode.getDefaultMessage() : category.getDisplayName());
        this.category = category;
        this.errorCode = errorCode != null ? errorCode : ErrorCode.UNKNOWN_ERROR;
        this.timestamp = LocalDateTime.now();
    }

    /**
     * 构造函数，基于异常类别、错误码和自定义信息。
     *
     * @param category 异常类别
     * @param errorCode 错误码
     * @param customMessage 自定义错误信息
     */
    public BaseException(ExceptionCategory category, ErrorCode errorCode, String customMessage) {
        super(customMessage);
        this.category = category;
        this.errorCode = errorCode != null ? errorCode : ErrorCode.UNKNOWN_ERROR;
        this.timestamp = LocalDateTime.now();
    }

    /**
     * 构造函数，基于异常类别、错误码和异常原因。
     *
     * @param category 异常类别
     * @param errorCode 错误码
     * @param cause 异常原因
     */
    public BaseException(ExceptionCategory category, ErrorCode errorCode, Throwable cause) {
        super(errorCode != null ? errorCode.getDefaultMessage() : category.getDisplayName(), cause);
        this.category = category;
        this.errorCode = errorCode != null ? errorCode : ErrorCode.UNKNOWN_ERROR;
        this.timestamp = LocalDateTime.now();
    }

    /**
     * 构造函数，基于异常类别、错误码、自定义信息和异常原因。
     *
     * @param category 异常类别
     * @param errorCode 错误码
     * @param customMessage 自定义错误信息
     * @param cause 异常原因
     */
    public BaseException(ExceptionCategory category, ErrorCode errorCode, String customMessage, Throwable cause) {
        super(customMessage, cause);
        this.category = category;
        this.errorCode = errorCode != null ? errorCode : ErrorCode.UNKNOWN_ERROR;
        this.timestamp = LocalDateTime.now();
    }

    /**
     * 获取异常类别。
     *
     * @return 异常类别
     */
    public ExceptionCategory getCategory() {
        return category;
    }

    /**
     * 获取错误码。
     *
     * @return 错误码
     */
    public ErrorCode getErrorCode() {
        return errorCode;
    }

    /**
     * 获取异常发生的时间戳。
     *
     * @return 时间戳
     */
    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    /**
     * 添加上下文信息到异常中。
     *
     * @param key 上下文键
     * @param value 上下文值
     * @return 当前异常实例，支持链式调用
     */
    public BaseException addContext(String key, Object value) {
        this.contextMap.put(key, value);
        return this;
    }

    /**
     * 获取不可修改的上下文信息映射。
     *
     * @return 上下文信息映射
     */
    public Map<String, Object> getContextMap() {
        return Collections.unmodifiableMap(contextMap);
    }
}
