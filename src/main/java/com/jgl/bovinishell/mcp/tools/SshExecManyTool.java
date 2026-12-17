package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.mcp.core.McpCancellationToken;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpProgressSink;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.core.McpToolKind;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpApprovalDecision;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway.GatewayCheckResult;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ssh.SshService.CancellableExecResult;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * MCP 工具：多台已连接 SSH 主机受控并发批量执行命令 ({@code bovini_ssh_exec_many})。
 * <p>
 * 强制固定风险下限不低于 {@code MEDIUM}，单次最多并发 {@value #MAX_TARGETS} 台主机，
 * 通过 {@link McpSecurityGateway#evaluateBatchCommand} 实现**一次聚合弹窗审批**（列明全部目标主机与生产标识），
 * 并在虚拟线程池并发执行后聚合返回每台主机的退出码、脱敏输出与耗时。
 */
@Singleton
public class SshExecManyTool implements McpToolHandler {
    public static final String TOOL_NAME = "bovini_ssh_exec_many";
    public static final int MAX_TARGETS = 20;

    private final McpSessionBridge sessionBridge;
    private final McpSecurityGateway securityGateway;

    @Inject
    public SshExecManyTool(McpSessionBridge sessionBridge, McpSecurityGateway securityGateway) {
        this.sessionBridge = sessionBridge;
        this.securityGateway = securityGateway;
    }

    @Override
    public McpToolKind getToolKind() {
        return McpToolKind.EXEC;
    }

    @Override
    public boolean isEnabled() {
        return securityGateway == null || securityGateway.getCurrentMcpConfig().isBatchAndPlaybookToolEnabled();
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "Execute a non-interactive shell command concurrently across multiple active SSH sessions (up to 20 hosts) with a single aggregated security approval and per-host structured exitCode/stdout/stderr results.",
                SchemaBuilder.object()
                        .addString("command", "The shell command to run across all target SSH hosts", true)
                        .addString("targets", "Comma-separated tabIds, session names, or host IPs; pass '*' to target all currently connected SSH tabs", true)
                        .addInteger("timeoutSeconds", "Per-host command execution timeout in seconds (3-300, default: 30)", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String rawCommand = arguments.has("command") && !arguments.get("command").isJsonNull()
                ? arguments.get("command").getAsString().trim()
                : "";
        if (rawCommand.isEmpty()) {
            return McpToolCallResult.error("Parameter 'command' is required.");
        }

        List<TerminalTab> resolvedTabs = resolveTargets(arguments);
        if (resolvedTabs.isEmpty()) {
            return McpToolCallResult.error("No connected SSH terminal sessions matched 'targets'.");
        }
        if (resolvedTabs.size() > MAX_TARGETS) {
            return McpToolCallResult.error("Too many target hosts (" + resolvedTabs.size()
                    + "). Maximum allowed per batch is " + MAX_TARGETS + ".");
        }

        List<SessionConfig> targetConfigs = new ArrayList<>(resolvedTabs.size());
        for (TerminalTab tab : resolvedTabs) {
            targetConfigs.add(tab.getConfig());
        }

        // 1. 聚合单次安全审批与高危黑名单拦截
        GatewayCheckResult check = securityGateway.evaluateBatchCommand(TOOL_NAME, rawCommand, targetConfigs);
        if (check.decision() != McpApprovalDecision.ALLOW) {
            return McpToolCallResult.error(check.rejectReason());
        }

        int timeoutSec = (context != null && context.getMcpConfig() != null)
                ? context.getMcpConfig().getCommandTimeoutSeconds()
                : AppConstants.DEFAULT_MCP_TIMEOUT_SECONDS;
        if (arguments.has("timeoutSeconds") && !arguments.get("timeoutSeconds").isJsonNull()) {
            int custom = arguments.get("timeoutSeconds").getAsInt();
            if (custom > 0) {
                timeoutSec = Math.clamp(custom, 3, 300);
            }
        }

        String cmdToRun = check.processedCommand();
        int finalTimeout = timeoutSec;
        McpCancellationToken cancelToken = context != null ? context.getCancellationToken() : new McpCancellationToken();
        McpProgressSink progressSink = context != null ? context.getProgressSink() : McpProgressSink.NOOP;
        int totalHosts = resolvedTabs.size();
        AtomicInteger completedHosts = new AtomicInteger(0);
        progressSink.report(0, (double) totalHosts, "Dispatching command to " + totalHosts + " SSH host(s)");

        // 2. 在虚拟线程池中受控并发扇出执行
        List<CompletableFuture<JsonObject>> futures = new ArrayList<>(totalHosts);
        for (TerminalTab tab : resolvedTabs) {
            futures.add(CompletableFuture.supplyAsync(() -> {
                JsonObject res = runSingleHost(tab, cmdToRun, finalTimeout, cancelToken);
                int done = completedHosts.incrementAndGet();
                progressSink.report(done, (double) totalHosts,
                        "Completed " + done + "/" + totalHosts + " (" + tab.getTitle() + ")");
                return res;
            }, AppExecutors.virtualExecutor()));
        }

        JsonArray resultsArr = new JsonArray();
        int succeeded = 0;
        int failed = 0;
        for (CompletableFuture<JsonObject> f : futures) {
            JsonObject hostRes = f.join();
            resultsArr.add(hostRes);
            if (hostRes.has("ok") && hostRes.get("ok").getAsBoolean()) {
                succeeded++;
            } else {
                failed++;
            }
        }

        long elapsed = System.currentTimeMillis() - start;
        JsonObject root = new JsonObject();
        root.addProperty("command", cmdToRun);
        root.addProperty("totalHosts", resolvedTabs.size());
        root.addProperty("succeeded", succeeded);
        root.addProperty("failed", failed);
        root.addProperty("durationMs", elapsed);
        root.add("results", resultsArr);

        securityGateway.recordAudit(TOOL_NAME, "Batch(" + resolvedTabs.size() + " hosts)",
                cmdToRun + " [ok=" + succeeded + ", fail=" + failed + "]",
                failed == 0 ? "ALLOWED" : "ERROR", elapsed);
        return McpToolCallResult.success(JsonRpcMessage.gson().toJson(root), root);
    }

    private JsonObject runSingleHost(TerminalTab tab, String command, int timeoutSec, McpCancellationToken cancelToken) {
        long hostStart = System.currentTimeMillis();
        SessionConfig cfg = tab.getConfig();
        String label = cfg != null ? cfg.getDisplayName() : tab.getTitle();
        JsonObject item = new JsonObject();
        item.addProperty("tabId", tab.getId());
        item.addProperty("sessionName", label);
        item.addProperty("host", cfg != null && cfg.getHost() != null ? cfg.getHost() : "local");

        SshService ssh = tab.getSshService();
        if (ssh == null || !ssh.isConnected()) {
            item.addProperty("ok", false);
            item.addProperty("exitCode", -1);
            item.addProperty("error", "SSH session disconnected before execution");
            item.addProperty("durationMs", System.currentTimeMillis() - hostStart);
            return item;
        }
        try {
            CancellableExecResult res = ssh.executeRemoteCommandCancellable(
                    command, timeoutSec, cancelToken::isCancelled, cancelToken::onCancel);
            McpSecurityGateway.TruncatedOutput outRetained =
                    securityGateway.truncateOutputWithRetention(res.stdout(), TOOL_NAME, label);
            McpSecurityGateway.TruncatedOutput errRetained =
                    securityGateway.truncateOutputWithRetention(res.stderr(), TOOL_NAME, label);
            boolean ok = !res.timedOut() && !res.cancelled() && res.exitCode() == 0;
            item.addProperty("ok", ok);
            item.addProperty("exitCode", res.exitCode());
            item.addProperty("timedOut", res.timedOut());
            item.addProperty("cancelled", res.cancelled());
            item.addProperty("stdout", outRetained.text());
            if (!errRetained.text().isEmpty()) {
                item.addProperty("stderr", errRetained.text());
            }
            if (outRetained.outputId() != null) {
                item.addProperty("outputId", outRetained.outputId());
            }
            item.addProperty("durationMs", System.currentTimeMillis() - hostStart);
        } catch (Exception e) {
            item.addProperty("ok", false);
            item.addProperty("exitCode", -1);
            item.addProperty("error", e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            item.addProperty("durationMs", System.currentTimeMillis() - hostStart);
        }
        return item;
    }

    private List<TerminalTab> resolveTargets(JsonObject arguments) {
        Set<TerminalTab> unique = new LinkedHashSet<>();
        if (arguments == null || !arguments.has("targets") || arguments.get("targets").isJsonNull()) {
            return List.of();
        }
        JsonElement raw = arguments.get("targets");
        List<String> keys = new ArrayList<>();
        if (raw.isJsonArray()) {
            for (JsonElement el : raw.getAsJsonArray()) {
                if (el != null && el.isJsonPrimitive()) {
                    String s = el.getAsString().trim();
                    if (!s.isEmpty()) {
                        keys.add(s);
                    }
                }
            }
        } else if (raw.isJsonPrimitive()) {
            String str = raw.getAsString().trim();
            if ("*".equals(str) || "all".equalsIgnoreCase(str)) {
                for (TerminalTab tab : sessionBridge.getAllOpenTerminalTabs()) {
                    if (tab.getSshService() != null && tab.getSshService().isConnected()) {
                        unique.add(tab);
                    }
                }
                return new ArrayList<>(unique);
            }
            for (String part : str.split("[,;\\s]+")) {
                if (!part.isBlank()) {
                    keys.add(part.trim());
                }
            }
        }

        for (String key : keys) {
            TerminalTab tab = sessionBridge.resolveTab(key);
            if (tab != null && tab.getSshService() != null && tab.getSshService().isConnected()) {
                unique.add(tab);
            }
        }
        return new ArrayList<>(unique);
    }
}
