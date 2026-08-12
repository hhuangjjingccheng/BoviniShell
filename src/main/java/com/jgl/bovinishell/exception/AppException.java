package com.jgl.bovinishell.exception;

/**
 * 项目程序错误异常兼容类。
 * 继承 ProgramException，完全保持与现有代码库调用的向下兼容。
 */
public class AppException extends ProgramException {

    /**
     * 构造函数，基于错误码。
     *
     * @param errorCode 错误码
     */
    public AppException(ErrorCode errorCode) {
        super(errorCode);
    }

    /**
     * 构造函数，基于错误码和自定义信息。
     *
     * @param errorCode 错误码
     * @param customMessage 自定义错误信息
     */
    public AppException(ErrorCode errorCode, String customMessage) {
        super(errorCode, customMessage);
    }

    /**
     * 构造函数，基于错误码和异常原因。
     *
     * @param errorCode 错误码
     * @param cause 异常原因
     */
    public AppException(ErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }

    /**
     * 构造函数，基于错误码、自定义信息和异常原因。
     *
     * @param errorCode 错误码
     * @param customMessage 自定义错误信息
     * @param cause 异常原因
     */
    public AppException(ErrorCode errorCode, String customMessage, Throwable cause) {
        super(errorCode, customMessage, cause);
    }
}
