package com.jgl.bovinishell.exception;

/**
 * 全局错误码枚举。
 * 按三大异常分类（PROGRAM 程序异常、SERVER 服务器异常、OTHER 其他异常）进行模块化编号。
 */
public enum ErrorCode {

    // ==========================================
    // 1. 程序异常 (PROGRAM_*) : 1000 - 1999
    // ==========================================
    PROGRAM_FILE_IO_ERROR("1001", ExceptionCategory.PROGRAM, "error.program.io", "Local file input/output operation failed.", "建议：检查文件路径是否正确，以及是否有对应文件的读写权限。"),
    PROGRAM_CONFIG_LOAD_ERROR("1002", ExceptionCategory.PROGRAM, "error.program.config_load", "Failed to load local configuration file.", "建议：配置文件可能损坏或格式错误。可尝试重置配置或检查磁盘状态。"),
    PROGRAM_CONFIG_SAVE_ERROR("1003", ExceptionCategory.PROGRAM, "error.program.config_save", "Failed to save local configuration file.", "建议：检查磁盘空间是否已满，或者配置文件是否被其他程序占用导致无法写入。"),
    PROGRAM_UI_RENDER_ERROR("1004", ExceptionCategory.PROGRAM, "error.program.ui_render", "UI component rendering or FXML loading error.", "建议：此错误通常为软件内部UI渲染异常。如果持续出现，请尝试重启应用或联系开发者。"),
    PROGRAM_INVALID_PARAMETER("1005", ExceptionCategory.PROGRAM, "error.program.invalid_param", "Invalid or missing parameter provided.", "建议：请检查输入的内容格式是否合规（如IP地址格式、端口号数字范围等）。"),
    PROGRAM_STATE_ERROR("1006", ExceptionCategory.PROGRAM, "error.program.state_error", "Illegal application state detected.", "建议：软件可能进入了未预期的状态，请尝试重启软件恢复。"),

    // ==========================================
    // 2. 服务器异常 (SERVER_*) : 2000 - 3999
    // ==========================================
    SERVER_SSH_CONNECT_FAILED("2001", ExceptionCategory.SERVER, "error.server.ssh_connect", "Failed to connect to SSH server.", "建议：此错误为远程服务器交互错误。请检查服务器IP、端口、账号密码/密钥及网络连通性。"),
    SERVER_SSH_AUTH_FAILED("2002", ExceptionCategory.SERVER, "error.server.ssh_auth", "SSH authentication failed. Check credentials.", "建议：服务器拒绝了认证请求，请仔细检查账号、密码或私钥文件是否正确。"),
    SERVER_SSH_DISCONNECTED("2003", ExceptionCategory.SERVER, "error.server.ssh_disconnected", "SSH session lost or disconnected.", "建议：与远程服务器的连接意外断开。可能是由于网络不稳定、服务器强制断开或超时，请重新连接。"),
    SERVER_TIMEOUT("2004", ExceptionCategory.SERVER, "error.server.timeout", "Server connection or command execution timed out.", "建议：远程服务器响应超时。请检查当前网络状态或服务器的负载情况。"),
    SERVER_SFTP_TRANSFER_ERROR("3001", ExceptionCategory.SERVER, "error.server.sftp_transfer", "SFTP file transfer or browsing failed.", "建议：文件传输或目录访问失败，请检查远程文件的读写权限及路径是否存在。"),
    SERVER_COMMAND_EXECUTION_ERROR("3002", ExceptionCategory.SERVER, "error.server.cmd_exec", "Remote command execution failed.", "建议：远程执行命令时遇到异常。可能是命令拼写错误或由于权限不足导致，请检查报错详情。"),

    // ==========================================
    // 3. 其他异常 (OTHER_*) : 9000 - 9999
    // ==========================================
    OTHER_UNCAUGHT_RUNTIME_ERROR("9001", ExceptionCategory.OTHER, "error.other.uncaught", "Uncaught runtime exception occurred.", "建议：应用程序发生未捕获的严重错误。请将日志堆栈发送给开发者以便修复。"),
    OTHER_PLUGIN_RUNTIME_ERROR("9002", ExceptionCategory.OTHER, "error.other.plugin", "Plugin execution or lifecycle error.", "建议：插件运行发生异常。可尝试禁用冲突插件或更新插件到最新版本。"),
    OTHER_RESERVED_EXTENSION_ERROR("9003", ExceptionCategory.OTHER, "error.other.reserved", "Architectural reserved extension point error.", "建议：架构级扩展功能调用失败，请检查功能模块是否完整安装。"),
    UNKNOWN_ERROR("9999", ExceptionCategory.OTHER, "error.unknown", "An unknown error occurred.", "建议：发生未知错误，请重启程序或上报此问题。");

    private final String code;
    private final ExceptionCategory category;
    private final String messageKey;
    private final String defaultMessage;
    private final String suggestion;

    ErrorCode(String code, ExceptionCategory category, String messageKey, String defaultMessage, String suggestion) {
        this.code = code;
        this.category = category;
        this.messageKey = messageKey;
        this.defaultMessage = defaultMessage;
        this.suggestion = suggestion;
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

    public String getDefaultMessage() {
        return defaultMessage;
    }
    
    public String getSuggestion() {
        return suggestion;
    }
}
