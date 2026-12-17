package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.mcp.core.McpCancellationToken;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.core.McpToolKind;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpApprovalDecision;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway.GatewayCheckResult;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ssh.SshService.CancellableExecResult;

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
    public McpToolKind getToolKind() {
        return McpToolKind.EXEC;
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

        // 2. 在当前虚拟线程执行可取消 SSH exec 通道：超时或收到取消信号即刻关闭底层 ChannelExec，杜绝远端残留与退出码丢失
        String cmdToRun = check.processedCommand();
        McpCancellationToken cancelToken = context != null ? context.getCancellationToken() : new McpCancellationToken();
        try {
            CancellableExecResult execResult = sshService.executeRemoteCommandCancellable(
                    cmdToRun,
                    timeoutSec,
                    cancelToken::isCancelled,
                    cancelToken::onCancel
            );
            long elapsed = System.currentTimeMillis() - start;
            McpSecurityGateway.TruncatedOutput stdoutRetained =
                    securityGateway.truncateOutputWithRetention(execResult.stdout(), TOOL_NAME, sessionLabel);
            McpSecurityGateway.TruncatedOutput stderrRetained =
                    securityGateway.truncateOutputWithRetention(execResult.stderr(), TOOL_NAME, sessionLabel);
            String safeStdout = stdoutRetained.text();
            String safeStderr = stderrRetained.text();

            JsonObject structured = new JsonObject();
            structured.addProperty("exitCode", execResult.exitCode());
            structured.addProperty("stdout", safeStdout);
            structured.addProperty("stderr", safeStderr);
            structured.addProperty("timedOut", execResult.timedOut());
            structured.addProperty("cancelled", execResult.cancelled());
            structured.addProperty("truncated", execResult.truncated() || stdoutRetained.truncated() || stderrRetained.truncated());
            if (stdoutRetained.outputId() != null) {
                structured.addProperty("outputId", stdoutRetained.outputId());
                structured.addProperty("totalStdoutChars", stdoutRetained.totalChars());
            }
            if (stderrRetained.outputId() != null) {
                structured.addProperty("stderrOutputId", stderrRetained.outputId());
            }
            structured.addProperty("durationMs", elapsed);

            if (execResult.cancelled()) {
                securityGateway.recordAudit(TOOL_NAME, sessionLabel, "[CANCELLED] " + cmdToRun, "CANCELLED", elapsed);
                return McpToolCallResult.error(
                        "Command cancelled (" + cancelToken.getCancelReason() + "): " + cmdToRun, structured);
            }
            if (execResult.timedOut()) {
                securityGateway.recordAudit(TOOL_NAME, sessionLabel, "[TIMEOUT] " + cmdToRun, "ERROR", elapsed);
                StringBuilder timeoutMsg = new StringBuilder();
                timeoutMsg.append("Command timed out after ").append(timeoutSec)
                        .append(" seconds (remote SSH exec channel closed): ").append(cmdToRun);
                if (!safeStdout.isBlank()) {
                    timeoutMsg.append("\n--- partial stdout ---\n").append(safeStdout);
                }
                if (!safeStderr.isBlank()) {
                    timeoutMsg.append("\n--- partial stderr ---\n").append(safeStderr);
                }
                return McpToolCallResult.error(timeoutMsg.toString(), structured);
            }

            String formatted = formatExecText(execResult.exitCode(), safeStdout, safeStderr);
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, cmdToRun, "ALLOWED", elapsed);
            return McpToolCallResult.success(formatted, structured);
        } catch (Exception e) {
            long elapsed = System.currentTimeMillis() - start;
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, cmdToRun, "ERROR", elapsed);
            String msg = e.getCause() != null ? e.getCause().getMessage() : e.getMessage();
            return McpToolCallResult.error("Failed to execute SSH command: " + msg);
        }
    }

    private static String formatExecText(int exitCode, String stdout, String stderr) {
        StringBuilder sb = new StringBuilder();
        if (!stdout.isEmpty()) {
            sb.append(stdout);
        }
        if (!stderr.isEmpty()) {
            if (!sb.isEmpty() && sb.charAt(sb.length() - 1) != '\n') {
                sb.append('\n');
            }
            sb.append("[stderr]\n").append(stderr);
        }
        if (sb.isEmpty()) {
            return exitCode == 0
                    ? "(Command completed with empty output, exitCode=0)"
                    : "(Command completed with empty output, exitCode=" + exitCode + ")";
        }
        if (exitCode != 0) {
            if (sb.charAt(sb.length() - 1) != '\n') {
                sb.append('\n');
            }
            sb.append("[exitCode=").append(exitCode).append(']');
        }
        return sb.toString();
    }
}
