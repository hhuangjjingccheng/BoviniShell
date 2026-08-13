package com.jgl.bovinishell.exception;

/**
 * 1. 程序异常（程序本身的错误）
 * 包含：本地文件IO错误、配置解析错误、UI渲染错误、非法参数、内部状态异常等。
 */
public class ProgramException extends BaseException {

    public ProgramException(ErrorCode errorCode) {
        super(ExceptionCategory.PROGRAM, errorCode);
    }

    public ProgramException(ErrorCode errorCode, String customMessage) {
        super(ExceptionCategory.PROGRAM, errorCode, customMessage);
    }

    public ProgramException(ErrorCode errorCode, Throwable cause) {
        super(ExceptionCategory.PROGRAM, errorCode, cause);
    }

    public ProgramException(ErrorCode errorCode, String customMessage, Throwable cause) {
        super(ExceptionCategory.PROGRAM, errorCode, customMessage, cause);
    }
}
