package com.jgl.bovinishell.exception;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;

/**
 * 全局错误码枚举。
 * <p>
 * 按三大异常分类（PROGRAM 程序异常、SERVER 服务器异常、OTHER 其他异常）进行模块化编号。
 */
public enum ErrorCode {
    // ==========================================
    // 1. 程序异常 (PROGRAM_*) : 1000 - 1999
    // ==========================================
    PROGRAM_FILE_IO_ERROR("1001", ExceptionCategory.PROGRAM, I18nKeys.ERROR_PROGRAM_IO),
    PROGRAM_CONFIG_LOAD_ERROR("1002", ExceptionCategory.PROGRAM, I18nKeys.ERROR_PROGRAM_CONFIG_LOAD),
    PROGRAM_CONFIG_SAVE_ERROR("1003", ExceptionCategory.PROGRAM, I18nKeys.ERROR_PROGRAM_CONFIG_SAVE),
    PROGRAM_UI_RENDER_ERROR("1004", ExceptionCategory.PROGRAM, I18nKeys.ERROR_PROGRAM_UI_RENDER),
    PROGRAM_INVALID_PARAMETER("1005", ExceptionCategory.PROGRAM, I18nKeys.ERROR_PROGRAM_INVALID_PARAM),
    PROGRAM_STATE_ERROR("1006", ExceptionCategory.PROGRAM, I18nKeys.ERROR_PROGRAM_STATE_ERROR),

    // ==========================================
    // 2. 服务器异常 (SERVER_*) : 2000 - 3999
    // ==========================================
    SERVER_SSH_CONNECT_FAILED("2001", ExceptionCategory.SERVER, I18nKeys.ERROR_SERVER_SSH_CONNECT),
    SERVER_SSH_AUTH_FAILED("2002", ExceptionCategory.SERVER, I18nKeys.ERROR_SERVER_SSH_AUTH),
    SERVER_SSH_DISCONNECTED("2003", ExceptionCategory.SERVER, I18nKeys.ERROR_SERVER_SSH_DISCONNECTED),
    SERVER_TIMEOUT("2004", ExceptionCategory.SERVER, I18nKeys.ERROR_SERVER_TIMEOUT),
    SERVER_SSH_HOST_KEY_MISMATCH("2005", ExceptionCategory.SERVER, I18nKeys.ERROR_SERVER_SSH_HOST_KEY_MISMATCH),
    SERVER_SERIAL_CONNECT_FAILED("2006", ExceptionCategory.SERVER, I18nKeys.ERROR_SERVER_SERIAL_CONNECT),
    SERVER_SERIAL_PERMISSION_DENIED("2007", ExceptionCategory.SERVER, I18nKeys.ERROR_SERVER_SERIAL_PERMISSION),
    SERVER_REMOTE_DESKTOP_ERROR("2008", ExceptionCategory.SERVER, I18nKeys.ERROR_SERVER_REMOTE_DESKTOP),
    SERVER_SFTP_TRANSFER_ERROR("3001", ExceptionCategory.SERVER, I18nKeys.ERROR_SERVER_SFTP_TRANSFER),
    SERVER_COMMAND_EXECUTION_ERROR("3002", ExceptionCategory.SERVER, I18nKeys.ERROR_SERVER_CMD_EXEC),
    SERVER_MCP_SERVICE_ERROR("3003", ExceptionCategory.SERVER, I18nKeys.ERROR_SERVER_MCP_SERVICE),
    SERVER_CLOUD_SYNC_ERROR("3004", ExceptionCategory.SERVER, I18nKeys.ERROR_SERVER_CLOUD_SYNC),

    // ==========================================
    // 3. 其他异常 (OTHER_*) : 9000 - 9999
    // ==========================================
    OTHER_UNCAUGHT_RUNTIME_ERROR("9001", ExceptionCategory.OTHER, I18nKeys.ERROR_OTHER_UNCAUGHT),
    OTHER_PLUGIN_RUNTIME_ERROR("9002", ExceptionCategory.OTHER, I18nKeys.ERROR_OTHER_PLUGIN),
    OTHER_RESERVED_EXTENSION_ERROR("9003", ExceptionCategory.OTHER, I18nKeys.ERROR_OTHER_RESERVED),
    UNKNOWN_ERROR("9999", ExceptionCategory.OTHER, I18nKeys.ERROR_UNKNOWN);

    private final String code;
    private final ExceptionCategory category;
    private final String messageKey;

    ErrorCode(String code, ExceptionCategory category, String messageKey) {
        this.code = code;
        this.category = category;
        this.messageKey = messageKey;
    }

    public String getCode() {
        return code;
    }

    public ExceptionCategory getCategory() {
        return category;
    }

    public String getMessageKey() {
        return messageKey;
    }

    public String getMessage() {
        return I18nUtils.getString(messageKey);
    }
}
