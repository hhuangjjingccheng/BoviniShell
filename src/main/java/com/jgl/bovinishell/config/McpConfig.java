package com.jgl.bovinishell.config;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * MCP (Model Context Protocol) 服务的持久化配置实体类。
 * <p>
 * 负责管理本地嵌入式 MCP Server 的开关状态、监听端口、Bearer 鉴权令牌、
 * 三级安全护栏策略以及命令超时与输出截断阈值。
 */
public class McpConfig {
    private boolean enabled = true;
    private int port = AppConstants.DEFAULT_MCP_PORT;
    private String authToken = generateRandomToken();
    private String securityPolicy = AppConstants.DEFAULT_MCP_SECURITY_POLICY;
    private int commandTimeoutSeconds = AppConstants.DEFAULT_MCP_TIMEOUT_SECONDS;
    private int maxOutputChars = AppConstants.DEFAULT_MCP_MAX_OUTPUT_CHARS;
    private String aiEndpoint = "https://api.openai.com/v1/chat/completions";
    private String aiApiKey = "";
    private String aiModel = "gpt-4o-mini";

    // 高级运维安全围栏开关与限流参数（向后兼容旧 config.json）
    private boolean secretRedactionEnabled = true;
    private boolean autoBackupBeforeWrite = true;
    private boolean sensitiveReadProtection = true;
    private boolean lanScanToolEnabled = true;
    private boolean backgroundJobsToolEnabled = true;
    private boolean batchAndPlaybookToolEnabled = true;
    private boolean tunnelManageToolEnabled = true;
    private int approvalTimeoutSeconds = 60;
    private int approvalLeaseMinutes = 15;
    private int maxMutationsPerMinute = 15;
    private int consecutiveBlockCircuitLimit = 3;
    private String customProdPatterns = "";

    /**
     * 构造默认 MCP 配置实例。
     */
    public McpConfig() {
    }

    /**
     * 生成 256-bit（32 字节）高强度 URL 安全随机鉴权令牌。
     *
     * @return 随机令牌字符串（带 {@code bs_mcp_} 前缀）
     */
    public static String generateRandomToken() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return "bs_mcp_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * 判断是否启用本地嵌入式 MCP 服务。
     *
     * @return 若启用返回 true，否则返回 false
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 设置是否启用本地嵌入式 MCP 服务。
     *
     * @param enabled 启用状态
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * 获取本地监听端口（范围 1024 ~ 65535）。
     *
     * @return 监听端口号
     */
    public int getPort() {
        if (port < 1024 || port > 65535) {
            return AppConstants.DEFAULT_MCP_PORT;
        }
        return port;
    }

    /**
     * 设置本地监听端口。
     *
     * @param port 监听端口号
     */
    public void setPort(int port) {
        if (port >= 1024 && port <= 65535) {
            this.port = port;
        } else {
            this.port = AppConstants.DEFAULT_MCP_PORT;
        }
    }

    public static final String PLACEHOLDER_AUTH_TOKEN = "bs_mcp_default_token_auto_replaced";

    /**
     * 获取客户端连接所需的 Bearer 鉴权令牌。
     *
     * @return 鉴权令牌字符串（若为空或为内置默认占位符则自动生成随机安全令牌）
     */
    public String getAuthToken() {
        if (authToken == null || authToken.isBlank() || PLACEHOLDER_AUTH_TOKEN.equals(authToken.trim())) {
            authToken = generateRandomToken();
        }
        return authToken.trim();
    }

    /**
     * 获取原始未自动生成的令牌字段值（仅供配置迁移检测使用）。
     */
    public String getRawAuthToken() {
        return authToken;
    }

    /**
     * 设置客户端连接所需的 Bearer 鉴权令牌。
     *
     * @param authToken 鉴权令牌字符串
     */
    public void setAuthToken(String authToken) {
        this.authToken = (authToken != null && !authToken.isBlank() && !PLACEHOLDER_AUTH_TOKEN.equals(authToken.trim()))
                ? authToken.trim()
                : generateRandomToken();
    }

    /**
     * 获取当前安全护栏策略（READ_ONLY / GUARDED / AUTO_APPROVE）。
     *
     * @return 安全策略标识字符串
     */
    public String getSecurityPolicy() {
        if (securityPolicy == null || securityPolicy.isBlank()) {
            return AppConstants.DEFAULT_MCP_SECURITY_POLICY;
        }
        return securityPolicy.trim().toUpperCase();
    }

    /**
     * 设置安全护栏策略。
     *
     * @param securityPolicy 安全策略标识字符串
     */
    public void setSecurityPolicy(String securityPolicy) {
        this.securityPolicy = (securityPolicy != null && !securityPolicy.isBlank())
                ? securityPolicy.trim().toUpperCase()
                : AppConstants.DEFAULT_MCP_SECURITY_POLICY;
    }

    /**
     * 获取单条命令最大超时时间（秒）。
     *
     * @return 超时秒数
     */
    public int getCommandTimeoutSeconds() {
        if (commandTimeoutSeconds <= 0) {
            return AppConstants.DEFAULT_MCP_TIMEOUT_SECONDS;
        }
        return Math.clamp(commandTimeoutSeconds, 3, 300);
    }

    /**
     * 设置单条命令最大超时时间（秒）。
     *
     * @param commandTimeoutSeconds 超时秒数
     */
    public void setCommandTimeoutSeconds(int commandTimeoutSeconds) {
        this.commandTimeoutSeconds = commandTimeoutSeconds > 0
                ? Math.clamp(commandTimeoutSeconds, 3, 300)
                : AppConstants.DEFAULT_MCP_TIMEOUT_SECONDS;
    }

    /**
     * 获取命令或终端输出的最大截断字符数。
     *
     * @return 最大字符数
     */
    public int getMaxOutputChars() {
        if (maxOutputChars <= 0) {
            return AppConstants.DEFAULT_MCP_MAX_OUTPUT_CHARS;
        }
        return Math.clamp(maxOutputChars, 1024, 131072);
    }

    /**
     * 设置命令或终端输出的最大截断字符数。
     *
     * @param maxOutputChars 最大字符数
     */
    public void setMaxOutputChars(int maxOutputChars) {
        this.maxOutputChars = maxOutputChars > 0
                ? Math.clamp(maxOutputChars, 1024, 131072)
                : AppConstants.DEFAULT_MCP_MAX_OUTPUT_CHARS;
    }

    /**
     * 获取 AI 诊断模型 REST API 端点 URL。
     *
     * @return 端点 URL
     */
    public String getAiEndpoint() {
        return (aiEndpoint != null && !aiEndpoint.isBlank()) ? aiEndpoint.trim() : "https://api.openai.com/v1/chat/completions";
    }

    /**
     * 设置 AI 诊断模型 REST API 端点 URL。
     *
     * @param aiEndpoint 端点 URL
     */
    public void setAiEndpoint(String aiEndpoint) {
        this.aiEndpoint = (aiEndpoint != null && !aiEndpoint.isBlank()) ? aiEndpoint.trim() : "https://api.openai.com/v1/chat/completions";
    }

    /**
     * 获取 AI 诊断模型 API 密钥。
     *
     * @return API 密钥（可能为空）
     */
    public String getAiApiKey() {
        return aiApiKey != null ? aiApiKey.trim() : "";
    }

    /**
     * 设置 AI 诊断模型 API 密钥。
     *
     * @param aiApiKey API 密钥
     */
    public void setAiApiKey(String aiApiKey) {
        this.aiApiKey = aiApiKey != null ? aiApiKey.trim() : "";
    }

    /**
     * 获取 AI 诊断模型名称标识。
     *
     * @return 模型标识（如 gpt-4o-mini、deepseek-chat 等）
     */
    public String getAiModel() {
        return (aiModel != null && !aiModel.isBlank()) ? aiModel.trim() : "gpt-4o-mini";
    }

    /**
     * 设置 AI 诊断模型名称标识。
     *
     * @param aiModel 模型标识
     */
    public void setAiModel(String aiModel) {
        this.aiModel = (aiModel != null && !aiModel.isBlank()) ? aiModel.trim() : "gpt-4o-mini";
    }

    /**
     * 是否在 MCP 返回输出中自动脱敏私钥、AK、Bearer Token 与明文密码（默认开启）。
     */
    public boolean isSecretRedactionEnabled() {
        return secretRedactionEnabled;
    }

    public void setSecretRedactionEnabled(boolean secretRedactionEnabled) {
        this.secretRedactionEnabled = secretRedactionEnabled;
    }

    /**
     * 是否在通过 SFTP 覆写已有远端文件前自动保留时间戳备份（{@code .bovini.bak.<ts>}，默认开启）。
     */
    public boolean isAutoBackupBeforeWrite() {
        return autoBackupBeforeWrite;
    }

    public void setAutoBackupBeforeWrite(boolean autoBackupBeforeWrite) {
        this.autoBackupBeforeWrite = autoBackupBeforeWrite;
    }

    /**
     * 是否开启高敏凭据文件读取防护（防止只读模式静默外发私钥、/etc/shadow、.env 等，默认开启）。
     */
    public boolean isSensitiveReadProtection() {
        return sensitiveReadProtection;
    }

    public void setSensitiveReadProtection(boolean sensitiveReadProtection) {
        this.sensitiveReadProtection = sensitiveReadProtection;
    }

    /**
     * 是否允许外部 MCP 客户端发现并调用 QuickPing 局域网快速 Ping 扫描工具（默认开启）。
     */
    public boolean isLanScanToolEnabled() {
        return lanScanToolEnabled;
    }

    public void setLanScanToolEnabled(boolean lanScanToolEnabled) {
        this.lanScanToolEnabled = lanScanToolEnabled;
    }

    /**
     * 是否允许外部 MCP 客户端发现并调用异步后台长作业工具（{@code bovini_job_start/poll/stop}，默认开启）。
     */
    public boolean isBackgroundJobsToolEnabled() {
        return backgroundJobsToolEnabled;
    }

    public void setBackgroundJobsToolEnabled(boolean backgroundJobsToolEnabled) {
        this.backgroundJobsToolEnabled = backgroundJobsToolEnabled;
    }

    /**
     * 是否允许外部 MCP 客户端发现并调用多机批量执行与自动化剧本工具（{@code bovini_ssh_exec_many}、{@code bovini_playbook_list/run}，默认开启）。
     */
    public boolean isBatchAndPlaybookToolEnabled() {
        return batchAndPlaybookToolEnabled;
    }

    public void setBatchAndPlaybookToolEnabled(boolean batchAndPlaybookToolEnabled) {
        this.batchAndPlaybookToolEnabled = batchAndPlaybookToolEnabled;
    }

    /**
     * 是否允许外部 MCP 客户端发现并调用 SSH 临时端口转发隧道工具（{@code bovini_tunnel_list/manage}，默认开启）。
     */
    public boolean isTunnelManageToolEnabled() {
        return tunnelManageToolEnabled;
    }

    public void setTunnelManageToolEnabled(boolean tunnelManageToolEnabled) {
        this.tunnelManageToolEnabled = tunnelManageToolEnabled;
    }

    /**
     * 审批弹窗无人操作自动拒绝超时（秒，默认 60s，范围 10~300）。
     */
    public int getApprovalTimeoutSeconds() {
        if (approvalTimeoutSeconds <= 0) {
            return 60;
        }
        return Math.clamp(approvalTimeoutSeconds, 10, 300);
    }

    public void setApprovalTimeoutSeconds(int approvalTimeoutSeconds) {
        this.approvalTimeoutSeconds = approvalTimeoutSeconds > 0
                ? Math.clamp(approvalTimeoutSeconds, 10, 300)
                : 60;
    }

    /**
     * 临时会话同类授权租约有效期（分钟，默认 15 分钟，范围 1~60）。
     */
    public int getApprovalLeaseMinutes() {
        if (approvalLeaseMinutes <= 0) {
            return 15;
        }
        return Math.clamp(approvalLeaseMinutes, 1, 60);
    }

    public void setApprovalLeaseMinutes(int approvalLeaseMinutes) {
        this.approvalLeaseMinutes = approvalLeaseMinutes > 0
                ? Math.clamp(approvalLeaseMinutes, 1, 60)
                : 15;
    }

    /**
     * 单会话每分钟最大状态变更操作次数（默认 15，设为 0 表示不限制）。
     */
    public int getMaxMutationsPerMinute() {
        if (maxMutationsPerMinute < 0) {
            return 15;
        }
        return Math.min(maxMutationsPerMinute, 300);
    }

    public void setMaxMutationsPerMinute(int maxMutationsPerMinute) {
        this.maxMutationsPerMinute = Math.clamp(maxMutationsPerMinute, 0, 300);
    }

    /**
     * 单会话连续拦截次数触发熔断阈值（默认 3，设为 0 表示不熔断）。
     */
    public int getConsecutiveBlockCircuitLimit() {
        if (consecutiveBlockCircuitLimit < 0) {
            return 3;
        }
        return Math.min(consecutiveBlockCircuitLimit, 20);
    }

    public void setConsecutiveBlockCircuitLimit(int consecutiveBlockCircuitLimit) {
        this.consecutiveBlockCircuitLimit = Math.clamp(consecutiveBlockCircuitLimit, 0, 20);
    }

    /**
     * 自定义生产环境识别关键字或主机 IP 前缀（逗号分隔，例如 {@code 10.100.,pay-,core-}）。
     */
    public String getCustomProdPatterns() {
        return customProdPatterns != null ? customProdPatterns.trim() : "";
    }

    public void setCustomProdPatterns(String customProdPatterns) {
        this.customProdPatterns = customProdPatterns != null ? customProdPatterns.trim() : "";
    }
}
