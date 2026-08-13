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

    public BaseException(ExceptionCategory category, ErrorCode errorCode) {
        super(errorCode != null ? errorCode.getDefaultMessage() : category.getDisplayName());
        this.category = category;
        this.errorCode = errorCode != null ? errorCode : ErrorCode.UNKNOWN_ERROR;
        this.timestamp = LocalDateTime.now();
    }

    public BaseException(ExceptionCategory category, ErrorCode errorCode, String customMessage) {
        super(customMessage);
        this.category = category;
        this.errorCode = errorCode != null ? errorCode : ErrorCode.UNKNOWN_ERROR;
        this.timestamp = LocalDateTime.now();
    }

    public BaseException(ExceptionCategory category, ErrorCode errorCode, Throwable cause) {
        super(errorCode != null ? errorCode.getDefaultMessage() : category.getDisplayName(), cause);
        this.category = category;
        this.errorCode = errorCode != null ? errorCode : ErrorCode.UNKNOWN_ERROR;
        this.timestamp = LocalDateTime.now();
    }

    public BaseException(ExceptionCategory category, ErrorCode errorCode, String customMessage, Throwable cause) {
        super(customMessage, cause);
        this.category = category;
        this.errorCode = errorCode != null ? errorCode : ErrorCode.UNKNOWN_ERROR;
        this.timestamp = LocalDateTime.now();
    }

    public ExceptionCategory getCategory() {
        return category;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public BaseException addContext(String key, Object value) {
        this.contextMap.put(key, value);
        return this;
    }

    public Map<String, Object> getContextMap() {
        return Collections.unmodifiableMap(contextMap);
    }
}
