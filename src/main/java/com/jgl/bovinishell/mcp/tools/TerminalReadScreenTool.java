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
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.model.TerminalTab;

/**
 * MCP 工具：读取指定可视终端标签页的屏幕与历史回显文本缓冲区 (`bovini_terminal_read`)。
 */
@Singleton
public class TerminalReadScreenTool implements McpToolHandler {
    private static final String TOOL_NAME = "bovini_terminal_read";

    private final McpSessionBridge sessionBridge;
    private final McpSecurityGateway securityGateway;

    /**
     * 构造终端屏幕读取工具。
     *
     * @param sessionBridge   会话桥接器
     * @param securityGateway 安全审计网关
     */
    @Inject
    public TerminalReadScreenTool(McpSessionBridge sessionBridge, McpSecurityGateway securityGateway) {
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
                "Read the recent visible screen and scrollback buffer lines from an open terminal tab in BoviniShell.",
                SchemaBuilder.object()
                        .addString("tabId", "Optional target terminal tabId, session name, or host IP (defaults to active tab)", false)
                        .addInteger("lines", "Maximum number of recent lines to read (default: 100, max: 2000)", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String tabIdentifier = arguments.has("tabId") && !arguments.get("tabId").isJsonNull()
                ? arguments.get("tabId").getAsString()
                : null;
        int lines = (arguments.has("lines") && !arguments.get("lines").isJsonNull())
                ? arguments.get("lines").getAsInt()
                : 100;

        TerminalTab tab = sessionBridge.resolveTab(tabIdentifier);
        if (tab == null) {
            return McpToolCallResult.error("No active terminal tab found.");
        }

        SessionConfig cfg = tab.getConfig();
        String sessionLabel = cfg != null ? cfg.getDisplayName() : tab.getTitle();
        String screenText = sessionBridge.readTerminalScreenLines(tab, lines);
        String truncated = securityGateway.truncateOutput(screenText);
        long elapsed = System.currentTimeMillis() - start;
        securityGateway.recordAudit(TOOL_NAME, sessionLabel, "Read last " + lines + " screen lines", "ALLOWED", elapsed);

        return McpToolCallResult.success(truncated.isEmpty() ? "(Terminal buffer is currently empty)" : truncated);
    }
}
