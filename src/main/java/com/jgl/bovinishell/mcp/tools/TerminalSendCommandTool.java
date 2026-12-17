package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.SessionConfig;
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

/**
 * MCP 工具：向用户可见的交互式 PTY 终端发送命令或填入草稿 (`bovini_terminal_send`)。
 * <p>
 * 对标 `Tabby-MCP` 的人机同屏协同模式，支持同时操作远程 SSH 终端与本地 PTY 终端。
 */
@Singleton
public class TerminalSendCommandTool implements McpToolHandler {
    private static final String TOOL_NAME = "bovini_terminal_send";

    private final McpSessionBridge sessionBridge;
    private final McpSecurityGateway securityGateway;

    /**
     * 构造交互式终端命令发送工具。
     *
     * @param sessionBridge   会话桥接器
     * @param securityGateway 安全审计网关
     */
    @Inject
    public TerminalSendCommandTool(McpSessionBridge sessionBridge, McpSecurityGateway securityGateway) {
        this.sessionBridge = sessionBridge;
        this.securityGateway = securityGateway;
    }

    @Override
    public McpToolKind getToolKind() {
        return McpToolKind.PTY_INPUT;
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "Send a command directly to a visible interactive PTY terminal tab in BoviniShell (supports both SSH and Local shell). Set pressEnter=false to insert as draft without executing.",
                SchemaBuilder.object()
                        .addString("command", "The command text to send to the terminal", true)
                        .addString("tabId", "Optional target terminal tabId, session name, or host IP (defaults to active tab)", false)
                        .addBoolean("pressEnter", "Whether to append a newline to execute immediately (default: true)", false)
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
        boolean pressEnter = !arguments.has("pressEnter") || arguments.get("pressEnter").getAsBoolean();

        TerminalTab tab = sessionBridge.resolveTab(tabIdentifier);
        if (tab == null) {
            return McpToolCallResult.error("No active terminal tab found.");
        }
        SessionConfig sessionConfig = tab.getConfig();
        String sessionLabel = sessionConfig != null ? sessionConfig.getDisplayName() : tab.getTitle();

        // 经过安全网关与高危过滤器校验
        GatewayCheckResult check = securityGateway.evaluateCommand(TOOL_NAME, rawCommand, sessionConfig);
        if (check.decision() == McpApprovalDecision.REJECT) {
            return McpToolCallResult.error(check.rejectReason());
        }
        boolean finalPressEnter = pressEnter && (check.decision() == McpApprovalDecision.ALLOW);

        boolean ok = sessionBridge.sendCommandToTab(tab, check.processedCommand(), finalPressEnter);
        long elapsed = System.currentTimeMillis() - start;
        if (!ok) {
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, check.processedCommand(), "ERROR", elapsed);
            return McpToolCallResult.error("Failed to write command to terminal tab [" + tab.getTitle() + "].");
        }

        String status = finalPressEnter ? "ALLOWED" : "DRAFT";
        securityGateway.recordAudit(TOOL_NAME, sessionLabel, check.processedCommand(), status, elapsed);
        return McpToolCallResult.success(finalPressEnter
                ? "Command sent and executed in terminal tab [" + tab.getTitle() + "]. Use bovini_terminal_read to inspect terminal screen output."
                : "Command inserted as draft into terminal tab [" + tab.getTitle() + "] without pressing Enter.");
    }
}
