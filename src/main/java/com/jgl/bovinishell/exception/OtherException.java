package com.jgl.bovinishell.exception;

/**
 * 3. 其他异常（架构师思维预留的异常处理）
 * 包含：未捕获的全局运行时异常、JVM系统级错误、扩展插件运行时错误、无法归类的未知异常等，
 * 具有高度可扩展性与向下兼容能力。
 */
public class OtherException extends BaseException {

    /**
     * 构造函数，基于错误码。
     *
     * @param errorCode 错误码
     */
    public OtherException(ErrorCode errorCode) {
        super(ExceptionCategory.OTHER, errorCode);
    }

    /**
     * 构造函数，基于错误码和自定义信息。
     *
     * @param errorCode 错误码
     * @param customMessage 自定义错误信息
     */
    public OtherException(ErrorCode errorCode, String customMessage) {
        super(ExceptionCategory.OTHER, errorCode, customMessage);
    }

    /**
     * 构造函数，基于错误码和异常原因。
     *
     * @param errorCode 错误码
     * @param cause 异常原因
     */
    public OtherException(ErrorCode errorCode, Throwable cause) {
        super(ExceptionCategory.OTHER, errorCode, cause);
    }

    /**
     * 构造函数，基于错误码、自定义信息和异常原因。
     *
     * @param errorCode 错误码
     * @param customMessage 自定义错误信息
     * @param cause 异常原因
     */
    public OtherException(ErrorCode errorCode, String customMessage, Throwable cause) {
        super(ExceptionCategory.OTHER, errorCode, customMessage, cause);
    }
}
