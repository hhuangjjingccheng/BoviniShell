package com.jgl.bovinishell.exception;

/**
 * 2. 服务器异常（连接服务器和操作服务器等相关的异常）
 * 包含：SSH握手失败、密码/密钥认证失败、SFTP传输中断、网络超时、远程会话通道异常关闭等。
 */
public class ServerException extends BaseException {

    /**
     * 构造服务器异常。
     *
     * @param errorCode 错误码枚举，定义了具体的错误类型
     */
    public ServerException(ErrorCode errorCode) {
        super(ExceptionCategory.SERVER, errorCode);
    }

    /**
     * 构造带有自定义提示信息的服务器异常。
     *
     * @param errorCode 错误码枚举，定义了具体的错误类型
     * @param customMessage 自定义的错误提示信息
     */
    public ServerException(ErrorCode errorCode, String customMessage) {
        super(ExceptionCategory.SERVER, errorCode, customMessage);
    }

    /**
     * 构造带有原始异常原因的服务器异常。
     *
     * @param errorCode 错误码枚举，定义了具体的错误类型
     * @param cause 引发该异常的底层原始异常对象
     */
    public ServerException(ErrorCode errorCode, Throwable cause) {
        super(ExceptionCategory.SERVER, errorCode, cause);
    }

    /**
     * 构造带有自定义提示信息和原始异常原因的服务器异常。
     *
     * @param errorCode 错误码枚举，定义了具体的错误类型
     * @param customMessage 自定义的错误提示信息
     * @param cause 引发该异常的底层原始异常对象
     */
    public ServerException(ErrorCode errorCode, String customMessage, Throwable cause) {
        super(ExceptionCategory.SERVER, errorCode, customMessage, cause);
    }
}
