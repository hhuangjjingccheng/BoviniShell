package com.jgl.bovinishell.exception;

/**
 * 1. 程序异常（程序本身的错误）
 * 包含：本地文件IO错误、配置解析错误、UI渲染错误、非法参数、内部状态异常等。
 */
public class ProgramException extends BaseException {

    /**
     * 构造函数，基于错误码。
     *
     * @param errorCode 错误码
     */
    public ProgramException(ErrorCode errorCode) {
        super(ExceptionCategory.PROGRAM, errorCode);
    }

    /**
     * 构造函数，基于错误码和自定义信息。
     *
     * @param errorCode 错误码
     * @param customMessage 自定义错误信息
     */
    public ProgramException(ErrorCode errorCode, String customMessage) {
        super(ExceptionCategory.PROGRAM, errorCode, customMessage);
    }

    /**
     * 构造函数，基于错误码和异常原因。
     *
     * @param errorCode 错误码
     * @param cause 异常原因
     */
    public ProgramException(ErrorCode errorCode, Throwable cause) {
        super(ExceptionCategory.PROGRAM, errorCode, cause);
    }

    /**
     * 构造函数，基于错误码、自定义信息和异常原因。
     *
     * @param errorCode 错误码
     * @param customMessage 自定义错误信息
     * @param cause 异常原因
     */
    public ProgramException(ErrorCode errorCode, String customMessage, Throwable cause) {
        super(ExceptionCategory.PROGRAM, errorCode, customMessage, cause);
    }
}
