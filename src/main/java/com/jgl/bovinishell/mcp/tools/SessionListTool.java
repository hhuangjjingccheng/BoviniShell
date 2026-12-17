package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonArray;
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
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.repository.SessionRepository;

import java.util.List;

/**
 * MCP 工具：列出当前已打开的活动终端标签页及已保存的服务器会话配置 (`bovini_list_sessions`)。
 */
@Singleton
public class SessionListTool implements McpToolHandler {
    private static final String TOOL_NAME = "bovini_list_sessions";

    private final McpSessionBridge sessionBridge;
    private final SessionRepository sessionRepository;
    private final McpSecurityGateway securityGateway;

    /**
     * 构造会话列举工具。
     *
     * @param sessionBridge     会话桥接器
     * @param sessionRepository 会话配置仓储
     * @param securityGateway   安全审计网关
     */
    @Inject
    public SessionListTool(McpSessionBridge sessionBridge,
                           SessionRepository sessionRepository,
                           McpSecurityGateway securityGateway) {
        this.sessionBridge = sessionBridge;
        this.sessionRepository = sessionRepository;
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
                "List all currently open terminal tabs and optionally saved SSH/Local session configurations in BoviniShell.",
                SchemaBuilder.object()
                        .addBoolean("includeSaved", "Whether to include saved session profiles from repository (default: true)", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        boolean includeSaved = !arguments.has("includeSaved") || arguments.get("includeSaved").getAsBoolean();

        JsonObject response = new JsonObject();
        TerminalTab activeTab = sessionBridge.getActiveTerminalTab();
        List<TerminalTab> openTabs = sessionBridge.getAllOpenTerminalTabs();

        JsonArray activeArray = new JsonArray();
        for (TerminalTab tab : openTabs) {
            JsonObject tabJson = new JsonObject();
            tabJson.addProperty("tabId", tab.getId());
            tabJson.addProperty("title", tab.getTitle());
            tabJson.addProperty("sessionIndex", tab.getSessionIndex());
            tabJson.addProperty("folderName", sessionBridge.getFolderNameForTab(tab));
            tabJson.addProperty("connected", tab.isConnected());
            tabJson.addProperty("focused", tab == activeTab);
            SessionConfig cfg = tab.getConfig();
            if (cfg != null) {
                tabJson.addProperty("sessionName", cfg.getName() != null ? cfg.getName() : "");
                tabJson.addProperty("host", cfg.getHost() != null ? cfg.getHost() : "local");
                tabJson.addProperty("port", cfg.getPort());
                tabJson.addProperty("username", cfg.getUsername() != null ? cfg.getUsername() : "");
                tabJson.addProperty("local", cfg.isLocal());
            }
            activeArray.add(tabJson);
        }
        response.add("openTerminalTabs", activeArray);

        if (includeSaved && sessionRepository != null) {
            JsonArray savedArray = new JsonArray();
            List<SessionConfig> savedList = sessionRepository.findAll();
            if (savedList != null) {
                for (SessionConfig cfg : savedList) {
                    JsonObject sJson = new JsonObject();
                    sJson.addProperty("id", cfg.getId() != null ? cfg.getId() : "");
                    sJson.addProperty("name", cfg.getName() != null ? cfg.getName() : "");
                    sJson.addProperty("host", cfg.getHost() != null ? cfg.getHost() : "");
                    sJson.addProperty("port", cfg.getPort());
                    sJson.addProperty("username", cfg.getUsername() != null ? cfg.getUsername() : "");
                    sJson.addProperty("folderName", cfg.getFolderName() != null ? cfg.getFolderName() : "default");
                    sJson.addProperty("local", cfg.isLocal());
                    savedArray.add(sJson);
                }
            }
            response.add("savedSessions", savedArray);
        }

        long elapsed = System.currentTimeMillis() - start;
        securityGateway.recordAudit(TOOL_NAME, "Workspace", "List open tabs & saved sessions", "ALLOWED", elapsed);
        return McpToolCallResult.success(JsonRpcMessage.gson().toJson(response));
    }
}
