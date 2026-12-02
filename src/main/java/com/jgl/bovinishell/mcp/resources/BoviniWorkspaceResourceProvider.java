package com.jgl.bovinishell.mcp.resources;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpResourceProvider;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpResourceSchema;
import com.jgl.bovinishell.mcp.protocol.McpResourceSchema.McpResourceContent;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.model.ScriptItem;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.rag.index.HybridRagQueryEngine;
import com.jgl.bovinishell.repository.CommandRepository;
import com.jgl.bovinishell.repository.ScriptRepository;

import java.io.File;
import java.util.List;

/**
 * BoviniShell 工作区内置 MCP 资源提供者。
 * <p>
 * 暴露活动会话列表 (`bovini://sessions/active`)、当前终端屏幕回显 (`bovini://terminal/current/screen`)、
 * 常用脚本库 (`bovini://library/scripts`) 与快捷命令库 (`bovini://library/commands`)。
 */
@Singleton
public class BoviniWorkspaceResourceProvider implements McpResourceProvider {
    /**
     * 活动会话列表资源 URI
     */
    public static final String URI_ACTIVE_SESSIONS = "bovini://sessions/active";
    /**
     * 当前焦点终端屏幕文本资源 URI
     */
    public static final String URI_CURRENT_SCREEN = "bovini://terminal/current/screen";
    /**
     * 用户保存的 Shell 脚本库资源 URI
     */
    public static final String URI_LIBRARY_SCRIPTS = "bovini://library/scripts";
    /**
     * 用户保存的快捷命令库资源 URI
     */
    public static final String URI_LIBRARY_COMMANDS = "bovini://library/commands";
    /**
     * 本地私有运维 Runbook 知识库目录资源 URI
     */
    public static final String URI_KNOWLEDGE_RUNBOOKS = "bovini://knowledge/runbooks";

    private final McpSessionBridge sessionBridge;
    private final ScriptRepository scriptRepository;
    private final CommandRepository commandRepository;
    private final HybridRagQueryEngine ragQueryEngine;

    /**
     * 构造工作区资源提供者。
     */
    @Inject
    public BoviniWorkspaceResourceProvider(
            McpSessionBridge sessionBridge,
            ScriptRepository scriptRepository,
            CommandRepository commandRepository,
            HybridRagQueryEngine ragQueryEngine
    ) {
        this.sessionBridge = sessionBridge;
        this.scriptRepository = scriptRepository;
        this.commandRepository = commandRepository;
        this.ragQueryEngine = ragQueryEngine;
    }

    public BoviniWorkspaceResourceProvider(
            McpSessionBridge sessionBridge,
            ScriptRepository scriptRepository,
            CommandRepository commandRepository
    ) {
        this(sessionBridge, scriptRepository, commandRepository, null);
    }

    @Override
    public List<McpResourceSchema> listResources() {
        return List.of(
                new McpResourceSchema(
                        URI_ACTIVE_SESSIONS,
                        "Active Terminal Sessions",
                        "Real-time list of open terminal tabs and their connection status in BoviniShell",
                        "application/json"
                ),
                new McpResourceSchema(
                        URI_CURRENT_SCREEN,
                        "Current Focused Terminal Screen",
                        "Recent 100 lines of screen output from the currently focused terminal tab",
                        "text/plain"
                ),
                new McpResourceSchema(
                        URI_LIBRARY_SCRIPTS,
                        "Saved Shell Scripts Library",
                        "User-saved operational shell scripts and snippets in BoviniShell",
                        "application/json"
                ),
                new McpResourceSchema(
                        URI_LIBRARY_COMMANDS,
                        "Quick Commands Library",
                        "Categorized quick shell commands saved in BoviniShell",
                        "application/json"
                ),
                new McpResourceSchema(
                        URI_KNOWLEDGE_RUNBOOKS,
                        "Private SRE Runbooks & RAG Knowledge Index",
                        "Catalog of local Markdown troubleshooting runbooks and historical incident files indexed by BoviniShell Local RAG",
                        "application/json"
                )
        );
    }

    @Override
    public boolean supports(String uri) {
        return URI_ACTIVE_SESSIONS.equals(uri)
                || URI_CURRENT_SCREEN.equals(uri)
                || URI_LIBRARY_SCRIPTS.equals(uri)
                || URI_LIBRARY_COMMANDS.equals(uri)
                || URI_KNOWLEDGE_RUNBOOKS.equals(uri);
    }

    @Override
    public McpResourceContent readResource(String uri, McpExecutionContext context) {
        return switch (uri) {
            case URI_ACTIVE_SESSIONS -> readActiveSessions();
            case URI_CURRENT_SCREEN -> readCurrentScreen();
            case URI_LIBRARY_SCRIPTS -> readLibraryScripts();
            case URI_LIBRARY_COMMANDS -> readLibraryCommands();
            case URI_KNOWLEDGE_RUNBOOKS -> readKnowledgeRunbooks();
            default -> new McpResourceContent(uri, "text/plain", "Unsupported resource URI: " + uri);
        };
    }

    private McpResourceContent readActiveSessions() {
        JsonArray arr = new JsonArray();
        TerminalTab focused = sessionBridge.getActiveTerminalTab();
        for (TerminalTab tab : sessionBridge.getAllOpenTerminalTabs()) {
            JsonObject obj = new JsonObject();
            obj.addProperty("tabId", tab.getId());
            obj.addProperty("title", tab.getTitle());
            obj.addProperty("connected", tab.isConnected());
            obj.addProperty("focused", tab == focused);
            SessionConfig cfg = tab.getConfig();
            if (cfg != null) {
                obj.addProperty("name", cfg.getName() != null ? cfg.getName() : "");
                obj.addProperty("host", cfg.getHost() != null ? cfg.getHost() : "local");
                obj.addProperty("port", cfg.getPort());
            }
            arr.add(obj);
        }
        return new McpResourceContent(URI_ACTIVE_SESSIONS, "application/json", JsonRpcMessage.gson().toJson(arr));
    }

    private McpResourceContent readCurrentScreen() {
        TerminalTab active = sessionBridge.getActiveTerminalTab();
        if (active == null) {
            return new McpResourceContent(URI_CURRENT_SCREEN, "text/plain", "(No active terminal tab)");
        }
        String text = sessionBridge.readTerminalScreenLines(active, 100);
        return new McpResourceContent(URI_CURRENT_SCREEN, "text/plain", text);
    }

    private McpResourceContent readLibraryScripts() {
        JsonArray arr = new JsonArray();
        if (scriptRepository != null) {
            List<ScriptItem> scripts = scriptRepository.findAll();
            if (scripts != null) {
                for (ScriptItem item : scripts) {
                    JsonObject obj = new JsonObject();
                    obj.addProperty("name", item.getName() != null ? item.getName() : "");
                    obj.addProperty("category", item.getCategory() != null ? item.getCategory() : "");
                    obj.addProperty("content", item.getContent() != null ? item.getContent() : "");
                    arr.add(obj);
                }
            }
        }
        return new McpResourceContent(URI_LIBRARY_SCRIPTS, "application/json", JsonRpcMessage.gson().toJson(arr));
    }

    private McpResourceContent readLibraryCommands() {
        JsonArray arr = new JsonArray();
        if (commandRepository != null) {
            List<CommandCategory> categories = commandRepository.findAll();
            if (categories != null) {
                for (CommandCategory cat : categories) {
                    JsonObject catObj = new JsonObject();
                    catObj.addProperty("category", cat.getName() != null ? cat.getName() : "");
                    JsonArray cmds = new JsonArray();
                    for (CommandItem item : cat.getCommands()) {
                        JsonObject cObj = new JsonObject();
                        cObj.addProperty("name", item.getName() != null ? item.getName() : "");
                        cObj.addProperty("commandText", item.getCommandText() != null ? item.getCommandText() : "");
                        cmds.add(cObj);
                    }
                    catObj.add("commands", cmds);
                    arr.add(catObj);
                }
            }
        }
        return new McpResourceContent(URI_LIBRARY_COMMANDS, "application/json", JsonRpcMessage.gson().toJson(arr));
    }

    private McpResourceContent readKnowledgeRunbooks() {
        JsonObject root = new JsonObject();
        JsonArray filesArr = new JsonArray();
        if (ragQueryEngine != null) {
            root.addProperty("indexedChunks", ragQueryEngine.getIndexedChunkCount());
            root.addProperty("indexedDocs", ragQueryEngine.getIndexedDocCount());
            for (File f : ragQueryEngine.listRunbookFiles()) {
                JsonObject item = new JsonObject();
                item.addProperty("name", f.getName());
                item.addProperty("path", f.getAbsolutePath());
                item.addProperty("bytes", f.length());
                filesArr.add(item);
            }
        } else {
            root.addProperty("indexedChunks", 0);
            root.addProperty("indexedDocs", 0);
        }
        root.add("runbooks", filesArr);
        return new McpResourceContent(URI_KNOWLEDGE_RUNBOOKS, "application/json", JsonRpcMessage.gson().toJson(root));
    }
}
