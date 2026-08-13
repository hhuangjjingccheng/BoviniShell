package com.jgl.bovinishell.exception;

/**
 * 项目程序错误异常兼容类。
 * 继承 ProgramException，完全保持与现有代码库调用的向下兼容。
 */
public class AppException extends ProgramException {

    public AppException(ErrorCode errorCode) {
        super(errorCode);
    }

    public AppException(ErrorCode errorCode, String customMessage) {
        super(errorCode, customMessage);
    }

    public AppException(ErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }

    public AppException(ErrorCode errorCode, String customMessage, Throwable cause) {
        super(errorCode, customMessage, cause);
    }
}
