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
import com.jgl.bovinishell.ssh.SshService;

/**
 * MCP 工具：在 BoviniShell 主窗口中直接打开远程配置文件的可视化编辑器标签页 (`bovini_open_remote_editor`)。
 */
@Singleton
public class OpenRemoteEditorTool implements McpToolHandler {
    private static final String TOOL_NAME = "bovini_open_remote_editor";

    private final McpSessionBridge sessionBridge;
    private final McpSecurityGateway securityGateway;

    /**
     * 构造打开远程编辑器工具。
     *
     * @param sessionBridge   会话桥接器
     * @param securityGateway 安全审计网关
     */
    @Inject
    public OpenRemoteEditorTool(McpSessionBridge sessionBridge, McpSecurityGateway securityGateway) {
        this.sessionBridge = sessionBridge;
        this.securityGateway = securityGateway;
    }

    @Override
    public McpToolKind getToolKind() {
        return McpToolKind.SESSION_MUTATE;
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "Open a remote text or configuration file in BoviniShell's built-in GUI SftpFileEditorPanel tab for visual inspection and editing.",
                SchemaBuilder.object()
                        .addString("remotePath", "Full remote path of the file to open in GUI editor", true)
                        .addString("tabId", "Optional target terminal tabId, session name, or host IP (defaults to active tab)", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String remotePath = arguments.has("remotePath") && !arguments.get("remotePath").isJsonNull()
                ? arguments.get("remotePath").getAsString().trim()
                : "";
        String tabIdentifier = arguments.has("tabId") && !arguments.get("tabId").isJsonNull()
                ? arguments.get("tabId").getAsString()
                : null;

        if (remotePath.isEmpty()) {
            return McpToolCallResult.error("Parameter 'remotePath' is required.");
        }

        TerminalTab tab = sessionBridge.resolveTab(tabIdentifier);
        if (tab == null) {
            return McpToolCallResult.error("No active terminal session found.");
        }
        SshService sshService = tab.getSshService();
        SessionConfig sessionConfig = tab.getConfig();
        String sessionLabel = sessionConfig != null ? sessionConfig.getDisplayName() : tab.getTitle();

        if (sshService == null || !sshService.isConnected()) {
            return McpToolCallResult.error("Target session [" + sessionLabel + "] is not an active SSH connection.");
        }

        int lastSlash = remotePath.lastIndexOf('/');
        String fileName = (lastSlash >= 0 && lastSlash < remotePath.length() - 1)
                ? remotePath.substring(lastSlash + 1)
                : remotePath;

        sessionBridge.requestOpenRemoteEditor(sshService, sessionConfig, remotePath, fileName, 0L);
        long elapsed = System.currentTimeMillis() - start;
        securityGateway.recordAudit(TOOL_NAME, sessionLabel, "Open GUI editor: " + remotePath, "ALLOWED", elapsed);

        return McpToolCallResult.success("Opened remote file [" + remotePath + "] in BoviniShell GUI editor tab.");
    }
}
