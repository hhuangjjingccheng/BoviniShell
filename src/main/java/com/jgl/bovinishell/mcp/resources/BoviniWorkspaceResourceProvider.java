package com.jgl.bovinishell.mcp.resources;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.monitor.SystemMetrics;
import com.jgl.bovinishell.core.monitor.SystemMonitorTask;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpResourceProvider;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpResourceSchema;
import com.jgl.bovinishell.mcp.protocol.McpResourceSchema.McpResourceContent;
import com.jgl.bovinishell.mcp.protocol.McpResourceSchema.McpResourceTemplateSchema;
import com.jgl.bovinishell.mcp.security.McpAuditRecord;
import com.jgl.bovinishell.mcp.security.McpSecretRedactor;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.model.ScriptItem;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.rag.index.HybridRagQueryEngine;
import com.jgl.bovinishell.repository.CommandRepository;
import com.jgl.bovinishell.repository.ScriptRepository;
import com.jgl.bovinishell.ssh.SshService;

import java.io.File;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
    /**
     * 近期脱敏 MCP 审计摘要资源 URI
     */
    public static final String URI_AUDIT_RECENT = "bovini://audit/recent";
    /**
     * 参数化资源模板：指定会话终端屏幕快照
     */
    public static final String TEMPLATE_SESSION_SCREEN = "bovini://sessions/{tabId}/screen";
    /**
     * 参数化资源模板：指定会话实时性能指标
     */
    public static final String TEMPLATE_SESSION_METRICS = "bovini://sessions/{tabId}/metrics";
    /**
     * 参数化资源模板：指定本地运维 Runbook 正文
     */
    public static final String TEMPLATE_RUNBOOK_CONTENT = "bovini://runbooks/{name}";
    /**
     * 参数化资源模板：近期脱敏 MCP 审计摘要
     */
    public static final String TEMPLATE_AUDIT_RECENT = "bovini://audit/recent?limit={limit}";

    private final McpSessionBridge sessionBridge;
    private final ScriptRepository scriptRepository;
    private final CommandRepository commandRepository;
    private final HybridRagQueryEngine ragQueryEngine;
    private final McpSecurityGateway securityGateway;

    /**
     * 构造工作区资源提供者。
     */
    @Inject
    public BoviniWorkspaceResourceProvider(
            McpSessionBridge sessionBridge,
            ScriptRepository scriptRepository,
            CommandRepository commandRepository,
            HybridRagQueryEngine ragQueryEngine,
            McpSecurityGateway securityGateway
    ) {
        this.sessionBridge = sessionBridge;
        this.scriptRepository = scriptRepository;
        this.commandRepository = commandRepository;
        this.ragQueryEngine = ragQueryEngine;
        this.securityGateway = securityGateway;
    }

    public BoviniWorkspaceResourceProvider(
            McpSessionBridge sessionBridge,
            ScriptRepository scriptRepository,
            CommandRepository commandRepository,
            HybridRagQueryEngine ragQueryEngine
    ) {
        this(sessionBridge, scriptRepository, commandRepository, ragQueryEngine, null);
    }

    public BoviniWorkspaceResourceProvider(
            McpSessionBridge sessionBridge,
            ScriptRepository scriptRepository,
            CommandRepository commandRepository
    ) {
        this(sessionBridge, scriptRepository, commandRepository, null, null);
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
    public List<McpResourceTemplateSchema> listResourceTemplates() {
        return List.of(
                new McpResourceTemplateSchema(
                        TEMPLATE_SESSION_SCREEN,
                        "Session Terminal Screen Snapshot",
                        "Read redacted recent terminal screen output of a specific open tab by tabId, session name, or host IP",
                        "text/plain"
                ),
                new McpResourceTemplateSchema(
                        TEMPLATE_SESSION_METRICS,
                        "Session Real-Time Server Metrics",
                        "Collect live OS/CPU/Memory/Disk metrics for a specific connected SSH tab",
                        "application/json"
                ),
                new McpResourceTemplateSchema(
                        TEMPLATE_RUNBOOK_CONTENT,
                        "Private SRE Runbook Document",
                        "Read the full Markdown body of a named local Runbook stored in BoviniShell's runbooks directory",
                        "text/markdown"
                ),
                new McpResourceTemplateSchema(
                        TEMPLATE_AUDIT_RECENT,
                        "Recent Sanitized MCP Audit Turns",
                        "Inspect recent MCP tool call turns (1-50) for self-reflection and troubleshooting context",
                        "application/json"
                )
        );
    }

    @Override
    public boolean supports(String uri) {
        if (uri == null || uri.isBlank()) {
            return false;
        }
        return URI_ACTIVE_SESSIONS.equals(uri)
                || URI_CURRENT_SCREEN.equals(uri)
                || URI_LIBRARY_SCRIPTS.equals(uri)
                || URI_LIBRARY_COMMANDS.equals(uri)
                || URI_KNOWLEDGE_RUNBOOKS.equals(uri)
                || URI_AUDIT_RECENT.equals(uri)
                || uri.startsWith(URI_AUDIT_RECENT + "?")
                || isSessionScreenUri(uri)
                || isSessionMetricsUri(uri)
                || uri.startsWith("bovini://runbooks/");
    }

    @Override
    public McpResourceContent readResource(String uri, McpExecutionContext context) {
        if (URI_ACTIVE_SESSIONS.equals(uri)) {
            return readActiveSessions();
        }
        if (URI_CURRENT_SCREEN.equals(uri)) {
            return readCurrentScreen();
        }
        if (URI_LIBRARY_SCRIPTS.equals(uri)) {
            return readLibraryScripts();
        }
        if (URI_LIBRARY_COMMANDS.equals(uri)) {
            return readLibraryCommands();
        }
        if (URI_KNOWLEDGE_RUNBOOKS.equals(uri)) {
            return readKnowledgeRunbooks();
        }
        if (URI_AUDIT_RECENT.equals(uri) || uri.startsWith(URI_AUDIT_RECENT + "?")) {
            return readAuditRecent(uri);
        }
        if (isSessionScreenUri(uri)) {
            return readSessionScreenByTemplate(uri);
        }
        if (isSessionMetricsUri(uri)) {
            return readSessionMetricsByTemplate(uri);
        }
        if (uri.startsWith("bovini://runbooks/")) {
            return readRunbookByName(uri);
        }
        return new McpResourceContent(uri, "text/plain", "Unsupported resource URI: " + uri);
    }

    private static boolean isSessionScreenUri(String uri) {
        return uri.startsWith("bovini://sessions/") && (uri.endsWith("/screen") || uri.contains("/screen?"));
    }

    private static boolean isSessionMetricsUri(String uri) {
        return uri.startsWith("bovini://sessions/") && uri.endsWith("/metrics");
    }

    private McpResourceContent readSessionScreenByTemplate(String uri) {
        String prefix = "bovini://sessions/";
        int screenIdx = uri.indexOf("/screen", prefix.length());
        if (screenIdx <= prefix.length()) {
            return new McpResourceContent(uri, "text/plain", "Invalid session screen URI: " + uri);
        }
        String tabKey = urlDecode(uri.substring(prefix.length(), screenIdx));
        int lines = 100;
        int qIdx = uri.indexOf('?', screenIdx);
        if (qIdx >= 0) {
            String rawLines = extractQueryValue(uri.substring(qIdx + 1), "lines");
            if (rawLines != null) {
                try {
                    lines = Math.clamp(Integer.parseInt(rawLines), 1, 2000);
                } catch (NumberFormatException ignored) {
                    lines = 100;
                }
            }
        }
        TerminalTab tab = sessionBridge.resolveTab(tabKey);
        if (tab == null) {
            return new McpResourceContent(uri, "text/plain", "(No active terminal tab matching: " + tabKey + ")");
        }
        String text = McpSecretRedactor.redact(sessionBridge.readTerminalScreenLines(tab, lines));
        return new McpResourceContent(uri, "text/plain", text);
    }

    private McpResourceContent readSessionMetricsByTemplate(String uri) {
        String prefix = "bovini://sessions/";
        int suffixIdx = uri.lastIndexOf("/metrics");
        String tabKey = urlDecode(uri.substring(prefix.length(), suffixIdx));
        TerminalTab tab = sessionBridge.resolveTab(tabKey);
        if (tab == null || tab.getSshService() == null || !tab.getSshService().isConnected()) {
            JsonObject err = new JsonObject();
            err.addProperty("error", "No connected SSH terminal session matching: " + tabKey);
            return new McpResourceContent(uri, "application/json", JsonRpcMessage.gson().toJson(err));
        }
        try {
            SshService ssh = tab.getSshService();
            SystemMetrics metrics = SystemMonitorTask.collectSynchronously(ssh);
            return new McpResourceContent(uri, "application/json", JsonRpcMessage.gson().toJson(metrics));
        } catch (Exception e) {
            JsonObject err = new JsonObject();
            err.addProperty("error", "Failed to collect metrics: " + e.getMessage());
            return new McpResourceContent(uri, "application/json", JsonRpcMessage.gson().toJson(err));
        }
    }

    private McpResourceContent readRunbookByName(String uri) {
        String rawName = urlDecode(uri.substring("bovini://runbooks/".length())).trim();
        if (rawName.isEmpty() || rawName.contains("/") || rawName.contains("\\") || rawName.contains("..")) {
            return new McpResourceContent(uri, "text/plain", "Invalid runbook name (path traversal forbidden): " + rawName);
        }
        if (ragQueryEngine == null) {
            return new McpResourceContent(uri, "text/plain", "Local RAG engine is not available.");
        }
        Path runbooksDir = ragQueryEngine.getRunbooksDir().toAbsolutePath().normalize();
        String expectedName = rawName.endsWith(".md") ? rawName : rawName + ".md";
        Path matched = null;
        for (File f : ragQueryEngine.listRunbookFiles()) {
            if (f != null && (f.getName().equalsIgnoreCase(expectedName) || f.getName().equalsIgnoreCase(rawName))) {
                Path candidate = f.toPath().toAbsolutePath().normalize();
                if (candidate.startsWith(runbooksDir) && Files.isRegularFile(candidate)) {
                    matched = candidate;
                    break;
                }
            }
        }
        if (matched == null) {
            return new McpResourceContent(uri, "text/plain", "Runbook not found: " + rawName);
        }
        try {
            String body = Files.readString(matched, StandardCharsets.UTF_8);
            return new McpResourceContent(uri, "text/markdown", McpSecretRedactor.redact(body));
        } catch (Exception e) {
            return new McpResourceContent(uri, "text/plain", "Failed to read runbook: " + e.getMessage());
        }
    }

    private McpResourceContent readAuditRecent(String uri) {
        int limit = 20;
        int qIdx = uri.indexOf('?');
        if (qIdx >= 0) {
            String rawLimit = extractQueryValue(uri.substring(qIdx + 1), "limit");
            if (rawLimit != null) {
                try {
                    limit = Math.clamp(Integer.parseInt(rawLimit), 1, 50);
                } catch (NumberFormatException ignored) {
                    limit = 20;
                }
            }
        }
        JsonArray arr = new JsonArray();
        if (securityGateway != null) {
            List<McpAuditRecord> history = securityGateway.getAuditHistory();
            int count = Math.min(limit, history.size());
            for (int i = 0; i < count; i++) {
                McpAuditRecord rec = history.get(i);
                JsonObject obj = new JsonObject();
                obj.addProperty("timestamp", rec.timestamp());
                obj.addProperty("toolName", rec.toolName());
                obj.addProperty("sessionTarget", rec.sessionTarget());
                obj.addProperty("status", rec.status());
                obj.addProperty("durationMs", rec.durationMs());
                obj.addProperty("stepCount", rec.stepCount());
                obj.addProperty("summary", McpSecretRedactor.redact(rec.summary()));
                arr.add(obj);
            }
        }
        return new McpResourceContent(uri, "application/json", JsonRpcMessage.gson().toJson(arr));
    }

    private static String urlDecode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return value;
        }
    }

    private static String extractQueryValue(String query, String key) {
        if (query == null || query.isBlank()) {
            return null;
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && key.equals(pair.substring(0, eq))) {
                return pair.substring(eq + 1);
            }
        }
        return null;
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
        String text = McpSecretRedactor.redact(sessionBridge.readTerminalScreenLines(active, 100));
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
                    obj.addProperty("content", item.getContent() != null ? McpSecretRedactor.redact(item.getContent()) : "");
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
                        cObj.addProperty("commandText", item.getCommandText() != null ? McpSecretRedactor.redact(item.getCommandText()) : "");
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
