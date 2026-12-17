package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.core.McpToolKind;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.repository.SessionRepository;

import java.util.List;

/**
 * MCP 工具：根据已保存的会话名称或主机地址在 BoviniShell 主窗口打开新终端标签页 (`bovini_open_session`)。
 */
@Singleton
public class SessionConnectTool implements McpToolHandler {
    private static final String TOOL_NAME = "bovini_open_session";

    private final McpSessionBridge sessionBridge;
    private final SessionRepository sessionRepository;
    private final McpSecurityGateway securityGateway;

    /**
     * 构造打开会话工具。
     *
     * @param sessionBridge     会话桥接器
     * @param sessionRepository 会话配置仓储
     * @param securityGateway   安全审计网关
     */
    @Inject
    public SessionConnectTool(McpSessionBridge sessionBridge,
                              SessionRepository sessionRepository,
                              McpSecurityGateway securityGateway) {
        this.sessionBridge = sessionBridge;
        this.sessionRepository = sessionRepository;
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
                "Open and connect a saved SSH or Local session tab in BoviniShell GUI by session name or host.",
                SchemaBuilder.object()
                        .addString("sessionName", "The saved session name or host IP to open", true)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String target = arguments.has("sessionName") && !arguments.get("sessionName").isJsonNull()
                ? arguments.get("sessionName").getAsString().trim()
                : "";
        if (target.isEmpty()) {
            return McpToolCallResult.error("Parameter 'sessionName' is required.");
        }

        SessionConfig matched = null;
        List<SessionConfig> all = sessionRepository.findAll();
        if (all != null) {
            for (SessionConfig cfg : all) {
                if (cfg.getName() != null && target.equalsIgnoreCase(cfg.getName().trim())) {
                    matched = cfg;
                    break;
                }
                if (cfg.getHost() != null && target.equalsIgnoreCase(cfg.getHost().trim())) {
                    matched = cfg;
                    break;
                }
            }
        }
        if (matched == null) {
            securityGateway.recordAudit(TOOL_NAME, target, "Open session not found: " + target, "ERROR", 0L);
            return McpToolCallResult.error("No saved session found matching: " + target);
        }

        sessionBridge.requestOpenSession(matched);
        long elapsed = System.currentTimeMillis() - start;
        securityGateway.recordAudit(TOOL_NAME, matched.getDisplayName(), "Opened session tab: " + target, "ALLOWED", elapsed);

        JsonObject res = new JsonObject();
        res.addProperty("status", "OPENING");
        res.addProperty("sessionName", matched.getName());
        res.addProperty("host", matched.getHost());
        res.addProperty("folderName", matched.getFolderName());
        return McpToolCallResult.success(JsonRpcMessage.gson().toJson(res));
    }
}
