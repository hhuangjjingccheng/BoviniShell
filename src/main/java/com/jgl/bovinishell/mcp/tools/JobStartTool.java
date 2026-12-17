package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.core.McpToolKind;
import com.jgl.bovinishell.mcp.job.McpBackgroundJobManager;
import com.jgl.bovinishell.mcp.job.McpBackgroundJobManager.JobStartResult;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpApprovalDecision;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway.GatewayCheckResult;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ssh.SshService;

/**
 * MCP 工具：在独立 SSH {@code exec} 通道启动异步后台长作业 ({@code bovini_job_start})。
 * <p>
 * 适用于构建编译、压测、{@code tail -f}、{@code docker logs -f} 等超出同步超时上限的长耗时或流式命令，
 * 配合 {@code bovini_job_poll} 与 {@code bovini_job_stop} 实现增量输出读取与受控终止。
 */
@Singleton
public class JobStartTool implements McpToolHandler {
    public static final String TOOL_NAME = "bovini_job_start";

    private final McpSessionBridge sessionBridge;
    private final McpSecurityGateway securityGateway;
    private final McpBackgroundJobManager jobManager;

    @Inject
    public JobStartTool(McpSessionBridge sessionBridge,
                        McpSecurityGateway securityGateway,
                        McpBackgroundJobManager jobManager) {
        this.sessionBridge = sessionBridge;
        this.securityGateway = securityGateway;
        this.jobManager = jobManager;
    }

    @Override
    public McpToolKind getToolKind() {
        return McpToolKind.EXEC;
    }

    @Override
    public boolean isEnabled() {
        return securityGateway == null || securityGateway.getCurrentMcpConfig().isBackgroundJobsToolEnabled();
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "Start a long-running or streaming command (e.g. build, backup, tail -f, docker logs -f) asynchronously in a background SSH exec channel. Returns a jobId for bovini_job_poll / bovini_job_stop.",
                SchemaBuilder.object()
                        .addString("command", "The shell command to run asynchronously on the remote SSH host", true)
                        .addString("tabId", "Optional target terminal tabId, session name, or host IP (defaults to active tab)", false)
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

        // 经过完整安全网关与毁灭黑名单校验（后台作业允许 tail -f 等流式命令）
        GatewayCheckResult check = securityGateway.evaluateCommand(TOOL_NAME, rawCommand, sessionConfig);
        if (check.decision() == McpApprovalDecision.REJECT) {
            return McpToolCallResult.error(check.rejectReason());
        }
        if (check.decision() == McpApprovalDecision.DRAFT_ONLY) {
            boolean drafted = sessionBridge.sendCommandToTab(tab, check.processedCommand(), false);
            long elapsed = System.currentTimeMillis() - start;
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, check.processedCommand(), "DRAFT", elapsed);
            return McpToolCallResult.success(drafted
                    ? "[DRAFT_ONLY] Command inserted into terminal prompt without pressing Enter."
                    : "[DRAFT_ONLY] Command was not started automatically.");
        }

        if (sshService == null || !sshService.isConnected()) {
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, check.processedCommand(), "ERROR", 0L);
            return McpToolCallResult.error("Target session [" + sessionLabel + "] is not an active SSH connection.");
        }

        String cmdToRun = check.processedCommand();
        String ownerSession = context != null ? context.getSessionId() : null;
        JobStartResult started = jobManager.startJob(
                ownerSession,
                sessionLabel,
                cmdToRun,
                (chunkConsumer, cancelToken) -> sshService.executeRemoteCommandStreaming(
                        cmdToRun, chunkConsumer, cancelToken::isCancelled, cancelToken::onCancel)
        );
        long elapsed = System.currentTimeMillis() - start;
        if (!started.started()) {
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, "START FAILED: " + cmdToRun, "ERROR", elapsed);
            return McpToolCallResult.error(started.errorMessage());
        }

        JsonObject structured = new JsonObject();
        structured.addProperty("jobId", started.jobId());
        structured.addProperty("status", started.status().name());
        structured.addProperty("targetSession", sessionLabel);
        structured.addProperty("command", cmdToRun);

        securityGateway.recordAudit(TOOL_NAME, sessionLabel, "STARTED " + started.jobId() + ": " + cmdToRun, "ALLOWED", elapsed);
        return McpToolCallResult.success(JsonRpcMessage.gson().toJson(structured), structured);
    }
}
