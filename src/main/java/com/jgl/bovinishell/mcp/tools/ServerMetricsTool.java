package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.monitor.SystemMetrics;
import com.jgl.bovinishell.core.monitor.SystemMonitorTask;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.core.McpToolKind;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ssh.SshService;

/**
 * MCP 工具：实时采集并返回远程 SSH 服务器的 CPU、内存、Swap、磁盘挂载与系统负载指标 (`bovini_get_metrics`)。
 */
@Singleton
public class ServerMetricsTool implements McpToolHandler {
    private static final String TOOL_NAME = "bovini_get_metrics";

    private final McpSessionBridge sessionBridge;
    private final McpSecurityGateway securityGateway;

    /**
     * 构造服务器监控指标采集工具。
     *
     * @param sessionBridge   会话桥接器
     * @param securityGateway 安全审计网关
     */
    @Inject
    public ServerMetricsTool(McpSessionBridge sessionBridge, McpSecurityGateway securityGateway) {
        this.sessionBridge = sessionBridge;
        this.securityGateway = securityGateway;
    }

    @Override
    public McpToolKind getToolKind() {
        return McpToolKind.READ;
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "Collect real-time server performance metrics (OS info, uptime, load average, CPU/Memory/Swap usage, and disk mount points) from an active SSH session.",
                SchemaBuilder.object()
                        .addString("tabId", "Optional target terminal tabId, session name, or host IP (defaults to active tab)", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String tabIdentifier = arguments.has("tabId") && !arguments.get("tabId").isJsonNull()
                ? arguments.get("tabId").getAsString()
                : null;

        TerminalTab tab = sessionBridge.resolveTab(tabIdentifier);
        if (tab == null) {
            return McpToolCallResult.error("No active terminal session found.");
        }
        SshService sshService = tab.getSshService();
        SessionConfig cfg = tab.getConfig();
        String sessionLabel = cfg != null ? cfg.getDisplayName() : tab.getTitle();

        if (sshService == null || !sshService.isConnected()) {
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, "Collect metrics failed: not connected", "ERROR", 0L);
            return McpToolCallResult.error("Target session [" + sessionLabel + "] is not an active SSH connection.");
        }

        try {
            SystemMetrics metrics = SystemMonitorTask.collectSynchronously(sshService);
            long elapsed = System.currentTimeMillis() - start;
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, "Collected CPU/Mem/Disk metrics", "ALLOWED", elapsed);
            return McpToolCallResult.success(JsonRpcMessage.gson().toJson(metrics));
        } catch (Exception e) {
            long elapsed = System.currentTimeMillis() - start;
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, "Metrics error: " + e.getMessage(), "ERROR", elapsed);
            return McpToolCallResult.error("Failed to collect server metrics: " + e.getMessage());
        }
    }
}
