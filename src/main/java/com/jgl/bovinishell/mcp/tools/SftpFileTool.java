package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpApprovalDecision;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway.GatewayCheckResult;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ssh.SftpFileItem;
import com.jgl.bovinishell.ssh.SftpService;
import com.jgl.bovinishell.ssh.SftpServiceImpl;
import com.jgl.bovinishell.ssh.SshService;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * MCP 工具：基于 SFTP 通道执行远程目录列举、文本文件读取、文本文件写入与新建目录 (`bovini_sftp_operation`)。
 */
@Singleton
public class SftpFileTool implements McpToolHandler {
    private static final String TOOL_NAME = "bovini_sftp_operation";

    private final McpSessionBridge sessionBridge;
    private final McpSecurityGateway securityGateway;

    /**
     * 构造 SFTP 文件管理工具。
     *
     * @param sessionBridge   会话桥接器
     * @param securityGateway 安全审计网关
     */
    @Inject
    public SftpFileTool(McpSessionBridge sessionBridge, McpSecurityGateway securityGateway) {
        this.sessionBridge = sessionBridge;
        this.securityGateway = securityGateway;
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "Perform SFTP operations on an active SSH session: list directory ('list'), read text file ('read'), write text file ('write'), or create directory ('mkdir').",
                SchemaBuilder.object()
                        .addEnumString("action", "SFTP action to perform", List.of("list", "read", "write", "mkdir"), true)
                        .addString("remotePath", "Remote directory or file path (e.g., /etc/nginx/nginx.conf)", true)
                        .addString("content", "Text content to write when action='write'", false)
                        .addString("tabId", "Optional target terminal tabId, session name, or host IP (defaults to active tab)", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String action = arguments.has("action") && !arguments.get("action").isJsonNull()
                ? arguments.get("action").getAsString().trim().toLowerCase()
                : "";
        String remotePath = arguments.has("remotePath") && !arguments.get("remotePath").isJsonNull()
                ? arguments.get("remotePath").getAsString().trim()
                : "";
        String tabIdentifier = arguments.has("tabId") && !arguments.get("tabId").isJsonNull()
                ? arguments.get("tabId").getAsString()
                : null;

        if (action.isEmpty() || remotePath.isEmpty()) {
            return McpToolCallResult.error("Parameters 'action' and 'remotePath' are required.");
        }

        TerminalTab tab = sessionBridge.resolveTab(tabIdentifier);
        if (tab == null) {
            return McpToolCallResult.error("No active terminal session found.");
        }
        SshService sshService = tab.getSshService();
        SessionConfig sessionConfig = tab.getConfig();
        String sessionLabel = sessionConfig != null ? sessionConfig.getDisplayName() : tab.getTitle();

        // 对 write / mkdir 修改类操作必须先经过安全网关审批（确保无连接时也能直接拦截策略违规）
        if ("write".equals(action) || "mkdir".equals(action)) {
            String summary = action.toUpperCase() + " " + remotePath;
            GatewayCheckResult check = securityGateway.evaluateMutatingFileAction(TOOL_NAME, summary, sessionConfig);
            if (check.decision() != McpApprovalDecision.ALLOW) {
                return McpToolCallResult.error(check.rejectReason());
            }
        }

        if (sshService == null || !sshService.isConnected()) {
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, action + " " + remotePath, "ERROR", 0L);
            return McpToolCallResult.error("Target session [" + sessionLabel + "] is not an active SSH connection.");
        }

        int timeoutSec = (context != null && context.getMcpConfig() != null)
                ? context.getMcpConfig().getCommandTimeoutSeconds()
                : AppConstants.DEFAULT_MCP_TIMEOUT_SECONDS;

        SftpService sftp = new SftpServiceImpl(sshService);
        try {
            return switch (action) {
                case "list" -> {
                    List<SftpFileItem> items = sftp.listDir(remotePath).get(timeoutSec, TimeUnit.SECONDS);
                    JsonArray arr = new JsonArray();
                    if (items != null) {
                        for (SftpFileItem item : items) {
                            if (".".equals(item.getFilename()) || "..".equals(item.getFilename())) {
                                continue;
                            }
                            JsonObject obj = new JsonObject();
                            obj.addProperty("name", item.getFilename());
                            obj.addProperty("directory", item.isDirectory());
                            obj.addProperty("size", item.getSize());
                            obj.addProperty("owner", item.getOwner() != null ? item.getOwner() : "");
                            obj.addProperty("permissions", Integer.toOctalString(item.getPermissions() & 0777));
                            arr.add(obj);
                        }
                    }
                    long elapsed = System.currentTimeMillis() - start;
                    securityGateway.recordAudit(TOOL_NAME, sessionLabel, "LIST " + remotePath, "ALLOWED", elapsed);
                    yield McpToolCallResult.success(JsonRpcMessage.gson().toJson(arr));
                }
                case "read" -> {
                    String content = sftp.readTextFile(remotePath).get(timeoutSec, TimeUnit.SECONDS);
                    String truncated = securityGateway.truncateOutput(content);
                    long elapsed = System.currentTimeMillis() - start;
                    securityGateway.recordAudit(TOOL_NAME, sessionLabel, "READ " + remotePath, "ALLOWED", elapsed);
                    yield McpToolCallResult.success(truncated);
                }
                case "write" -> {
                    String content = arguments.has("content") && !arguments.get("content").isJsonNull()
                            ? arguments.get("content").getAsString()
                            : "";
                    sftp.writeTextFile(remotePath, content).get(timeoutSec, TimeUnit.SECONDS);
                    long elapsed = System.currentTimeMillis() - start;
                    securityGateway.recordAudit(TOOL_NAME, sessionLabel, "WRITE " + remotePath, "ALLOWED", elapsed);
                    yield McpToolCallResult.success("Successfully wrote " + content.length() + " chars to " + remotePath);
                }
                case "mkdir" -> {
                    sftp.mkdir(remotePath).get(timeoutSec, TimeUnit.SECONDS);
                    long elapsed = System.currentTimeMillis() - start;
                    securityGateway.recordAudit(TOOL_NAME, sessionLabel, "MKDIR " + remotePath, "ALLOWED", elapsed);
                    yield McpToolCallResult.success("Successfully created remote directory: " + remotePath);
                }
                default -> McpToolCallResult.error("Unsupported SFTP action: " + action);
            };
        } catch (Exception e) {
            long elapsed = System.currentTimeMillis() - start;
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, action.toUpperCase() + " " + remotePath, "ERROR", elapsed);
            String msg = e.getCause() != null ? e.getCause().getMessage() : e.getMessage();
            return McpToolCallResult.error("SFTP operation failed: " + msg);
        }
    }
}
