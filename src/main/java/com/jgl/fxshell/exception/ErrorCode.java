package com.jgl.fxshell.exception;

/**
 * 全局错误码枚举。
 * 包含业务中可能出现的所有明确错误分类。
 */
public enum ErrorCode {
    /** 未知系统错误 */
    UNKNOWN_ERROR("9999", "error.unknown", "An unknown error occurred."),
    
    /** 文件 IO 错误 */
    FILE_IO_ERROR("1001", "error.io", "File input/output error."),
    
    /** SSH 连接失败 */
    SSH_CONNECTION_FAILED("2001", "error.ssh.connect_failed", "Failed to connect to SSH server."),
    
    /** SSH 认证失败 */
    SSH_AUTH_FAILED("2002", "error.ssh.auth_failed", "SSH authentication failed."),
    
    /** SFTP 传输错误 */
    SFTP_TRANSFER_ERROR("3001", "error.sftp.transfer", "SFTP file transfer failed."),
    
    /** 配置加载错误 */
    CONFIG_LOAD_ERROR("4001", "error.config.load", "Failed to load configuration.");

    private final String code;
    private final String messageKey;
    private final String defaultMessage;

    ErrorCode(String code, String messageKey, String defaultMessage) {
        this.code = code;
        this.messageKey = messageKey;
        this.defaultMessage = defaultMessage;
    }

    public String getCode() {
        return code;
    }

    public String getMessageKey() {
        return messageKey;
    }

    public String getDefaultMessage() {
        return defaultMessage;
    }
}
