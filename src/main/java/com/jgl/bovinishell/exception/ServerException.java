package com.jgl.bovinishell.exception;

/**
 * 2. 服务器异常（连接服务器和操作服务器等相关的异常）
 * 包含：SSH握手失败、密码/密钥认证失败、SFTP传输中断、网络超时、远程会话通道异常关闭等。
 */
public class ServerException extends BaseException {

    public ServerException(ErrorCode errorCode) {
        super(ExceptionCategory.SERVER, errorCode);
    }

    public ServerException(ErrorCode errorCode, String customMessage) {
        super(ExceptionCategory.SERVER, errorCode, customMessage);
    }

    public ServerException(ErrorCode errorCode, Throwable cause) {
        super(ExceptionCategory.SERVER, errorCode, cause);
    }

    public ServerException(ErrorCode errorCode, String customMessage, Throwable cause) {
        super(ExceptionCategory.SERVER, errorCode, customMessage, cause);
    }
}
