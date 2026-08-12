package com.jgl.bovinishell.exception;

/**
 * 全局错误码枚举。
 * 按三大异常分类（PROGRAM 程序异常、SERVER 服务器异常、OTHER 其他异常）进行模块化编号。
 */
public enum ErrorCode {

    // ==========================================
    // 1. 程序异常 (PROGRAM_*) : 1000 - 1999
    // ==========================================
    PROGRAM_FILE_IO_ERROR("1001", ExceptionCategory.PROGRAM, "error.program.io", "Local file input/output operation failed."),
    PROGRAM_CONFIG_LOAD_ERROR("1002", ExceptionCategory.PROGRAM, "error.program.config_load", "Failed to load local configuration file."),
    PROGRAM_CONFIG_SAVE_ERROR("1003", ExceptionCategory.PROGRAM, "error.program.config_save", "Failed to save local configuration file."),
    PROGRAM_UI_RENDER_ERROR("1004", ExceptionCategory.PROGRAM, "error.program.ui_render", "UI component rendering or FXML loading error."),
    PROGRAM_INVALID_PARAMETER("1005", ExceptionCategory.PROGRAM, "error.program.invalid_param", "Invalid or missing parameter provided."),
    PROGRAM_STATE_ERROR("1006", ExceptionCategory.PROGRAM, "error.program.state_error", "Illegal application state detected."),

    // ==========================================
    // 2. 服务器异常 (SERVER_*) : 2000 - 3999
    // ==========================================
    SERVER_SSH_CONNECT_FAILED("2001", ExceptionCategory.SERVER, "error.server.ssh_connect", "Failed to connect to SSH server."),
    SERVER_SSH_AUTH_FAILED("2002", ExceptionCategory.SERVER, "error.server.ssh_auth", "SSH authentication failed. Check credentials."),
    SERVER_SSH_DISCONNECTED("2003", ExceptionCategory.SERVER, "error.server.ssh_disconnected", "SSH session lost or disconnected."),
    SERVER_TIMEOUT("2004", ExceptionCategory.SERVER, "error.server.timeout", "Server connection or command execution timed out."),
    SERVER_SFTP_TRANSFER_ERROR("3001", ExceptionCategory.SERVER, "error.server.sftp_transfer", "SFTP file transfer or browsing failed."),
    SERVER_COMMAND_EXECUTION_ERROR("3002", ExceptionCategory.SERVER, "error.server.cmd_exec", "Remote command execution failed."),

    // ==========================================
    // 3. 其他异常 (OTHER_*) : 9000 - 9999
    // ==========================================
    OTHER_UNCAUGHT_RUNTIME_ERROR("9001", ExceptionCategory.OTHER, "error.other.uncaught", "Uncaught runtime exception occurred."),
    OTHER_PLUGIN_RUNTIME_ERROR("9002", ExceptionCategory.OTHER, "error.other.plugin", "Plugin execution or lifecycle error."),
    OTHER_RESERVED_EXTENSION_ERROR("9003", ExceptionCategory.OTHER, "error.other.reserved", "Architectural reserved extension point error."),
    UNKNOWN_ERROR("9999", ExceptionCategory.OTHER, "error.unknown", "An unknown error occurred.");

    /**
     * 错误代码。
     */
    private final String code;

    /**
     * 异常分类。
     */
    private final ExceptionCategory category;

    /**
     * 国际化消息键名。
     */
    private final String messageKey;

    /**
     * 默认错误提示信息。
     */
    private final String defaultMessage;

    /**
     * 构造一个新的 ErrorCode 枚举。
     *
     * @param code           错误代码
     * @param category       异常分类
     * @param messageKey     国际化消息键名
     * @param defaultMessage 默认错误提示信息
     */
    ErrorCode(String code, ExceptionCategory category, String messageKey, String defaultMessage) {
        this.code = code;
        this.category = category;
        this.messageKey = messageKey;
        this.defaultMessage = defaultMessage;
    }

    /**
     * 获取错误代码。
     *
     * @return 错误代码字符串
     */
    public String getCode() {
        return code;
    }

    /**
     * 获取异常分类。
     *
     * @return 异常分类枚举对象
     */
    public ExceptionCategory getCategory() {
        return category;
    }

    /**
     * 获取国际化消息键名。
     *
     * @return 消息键名字符串
     */
    public String getMessageKey() {
        return messageKey;
    }

    /**
     * 获取默认错误提示信息。
     *
     * @return 默认错误提示信息字符串
     */
    public String getDefaultMessage() {
        return defaultMessage;
    }
}
