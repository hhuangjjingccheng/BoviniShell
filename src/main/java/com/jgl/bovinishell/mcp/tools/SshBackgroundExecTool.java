package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpApprovalDecision;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway.GatewayCheckResult;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ssh.SshService;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * MCP 工具：通过独立 SSH `exec` 后台通道静默执行命令并返回输出 (`bovini_ssh_exec`)。
 * <p>
 * 强制经过 {@link McpSecurityGateway} 责任链与三级安全策略审批，并具备超时强杀与输出截断能力。
 */
@Singleton
public class SshBackgroundExecTool implements McpToolHandler {
    private static final String TOOL_NAME = "bovini_ssh_exec";

    private final McpSessionBridge sessionBridge;
    private final McpSecurityGateway securityGateway;

    /**
     * 构造 SSH 后台命令执行工具。
     *
     * @param sessionBridge   会话桥接器
     * @param securityGateway 安全审计网关
     */
    @Inject
    public SshBackgroundExecTool(McpSessionBridge sessionBridge, McpSecurityGateway securityGateway) {
        this.sessionBridge = sessionBridge;
        this.securityGateway = securityGateway;
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "Execute a non-interactive shell command on an active SSH session via a background exec channel and return stdout/stderr.",
                SchemaBuilder.object()
                        .addString("command", "The shell command to execute on the remote server", true)
                        .addString("tabId", "Optional target terminal tabId, session name, or host IP (defaults to active tab)", false)
                        .addInteger("timeoutSeconds", "Optional command execution timeout in seconds", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String rawCommand = arguments.has("command") && !arguments.get("command").isJsonNull()
                ? arguments.get("command").getAsString()
                : "";
        String tabIdentifier = arguments.has("tabId") && !arguments.get("tabId").isJsonNull()
                ? arguments.get("tabId").getAsString()
                : null;

        TerminalTab tab = sessionBridge.resolveTab(tabIdentifier);
        if (tab == null) {
            return McpToolCallResult.error("No active terminal session found. Please open a session first.");
        }
        SshService sshService = tab.getSshService();
        SessionConfig sessionConfig = tab.getConfig();
        String sessionLabel = sessionConfig != null ? sessionConfig.getDisplayName() : tab.getTitle();

        // 1. 安全网关与责任链校验
        GatewayCheckResult check = securityGateway.evaluateCommand(TOOL_NAME, rawCommand, sessionConfig);
        if (check.decision() == McpApprovalDecision.REJECT) {
            return McpToolCallResult.error(check.rejectReason());
        }
        if (check.decision() == McpApprovalDecision.DRAFT_ONLY) {
            boolean drafted = sessionBridge.sendCommandToTab(tab, check.processedCommand(), false);
            long elapsed = System.currentTimeMillis() - start;
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, check.processedCommand(), "DRAFT", elapsed);
            return McpToolCallResult.success(drafted
                    ? "[User selected DRAFT_ONLY] Command has been inserted into the active terminal prompt without pressing Enter for manual review."
                    : "[User selected DRAFT_ONLY] Command was not executed automatically.");
        }

        if (sshService == null || !sshService.isConnected()) {
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, check.processedCommand(), "ERROR", 0L);
            return McpToolCallResult.error("Target session [" + sessionLabel + "] is not an active SSH connection. Use bovini_terminal_send for local shells.");
        }

        int timeoutSec = (context != null && context.getMcpConfig() != null)
                ? context.getMcpConfig().getCommandTimeoutSeconds()
                : AppConstants.DEFAULT_MCP_TIMEOUT_SECONDS;
        if (arguments.has("timeoutSeconds") && !arguments.get("timeoutSeconds").isJsonNull()) {
            int customTimeout = arguments.get("timeoutSeconds").getAsInt();
            if (customTimeout > 0) {
                timeoutSec = Math.min(300, customTimeout);
            }
        }

        // 2. 在虚拟线程中执行远程命令并施加超时控制
        String cmdToRun = check.processedCommand();
        try {
            CompletableFuture<String> execFuture = CompletableFuture.supplyAsync(() -> {
                try {
                    return sshService.executeRemoteCommand(cmdToRun);
                } catch (Exception e) {
                    throw new ServerException(ErrorCode.SERVER_COMMAND_EXECUTION_ERROR, e.getMessage(), e);
                }
            }, AppExecutors.virtualExecutor());

            String output = execFuture.get(timeoutSec, TimeUnit.SECONDS);
            String truncated = securityGateway.truncateOutput(output);
            long elapsed = System.currentTimeMillis() - start;
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, cmdToRun, "ALLOWED", elapsed);
            return McpToolCallResult.success(truncated.isEmpty() ? "(Command completed with empty output)" : truncated);
        } catch (TimeoutException te) {
            long elapsed = System.currentTimeMillis() - start;
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, cmdToRun, "ERROR", elapsed);
            return McpToolCallResult.error("Command timed out after " + timeoutSec + " seconds: " + cmdToRun);
        } catch (Exception e) {
            long elapsed = System.currentTimeMillis() - start;
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, cmdToRun, "ERROR", elapsed);
            String msg = e.getCause() != null ? e.getCause().getMessage() : e.getMessage();
            return McpToolCallResult.error("Failed to execute SSH command: " + msg);
        }
    }
}
