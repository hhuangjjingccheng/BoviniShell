package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.SessionConfig;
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
import com.jgl.bovinishell.playbook.Playbook;
import com.jgl.bovinishell.playbook.PlaybookRepository;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ssh.SshService.CancellableExecResult;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MCP 工具：在目标活跃 SSH 会话上运行已保存的自动化运维剧本 ({@code bovini_playbook_run})。
 * <p>
 * 支持 {@code dryRun=true} 无副作用预览插值后的全部步骤命令；真实执行时每一步均强制经过
 * {@link McpSecurityGateway} 毁灭黑名单与四级策略审批，并支持 {@code ${VAR}} 变量插值、
 * 正则输出断言（{@code expectedRegex}）与 {@code ABORT/CONTINUE} 故障策略。
 */
@Singleton
public class PlaybookRunTool implements McpToolHandler {
    public static final String TOOL_NAME = "bovini_playbook_run";
    private static final Pattern VAR_PATTERN = Pattern.compile("\\$\\{([A-Za-z0-9_.-]+)}");

    private final PlaybookRepository playbookRepository;
    private final McpSessionBridge sessionBridge;
    private final McpSecurityGateway securityGateway;

    @Inject
    public PlaybookRunTool(PlaybookRepository playbookRepository,
                           McpSessionBridge sessionBridge,
                           McpSecurityGateway securityGateway) {
        this.playbookRepository = playbookRepository;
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
        JsonObject varsSchema = new JsonObject();
        varsSchema.addProperty("type", "object");
        varsSchema.addProperty("description", "Optional key-value overrides for ${VAR} placeholders in playbook steps");

        JsonObject inputSchema = SchemaBuilder.object()
                .addString("playbook", "Saved Playbook ID or exact name (discover via bovini_playbook_list)", true)
                .addString("tabId", "Optional target terminal tabId, session name, or host IP (defaults to active tab)", false)
                .addBoolean("dryRun", "If true, only render interpolated commands without executing them (default: false)", false)
                .build();
        inputSchema.getAsJsonObject("properties").add("variables", varsSchema);

        return new McpToolSchema(
                TOOL_NAME,
                "Execute (or dry-run preview) a saved BoviniShell SRE Playbook step-by-step on an active SSH session with full security gateway guardrails and regex assertions.",
                inputSchema
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String playbookKey = arguments.has("playbook") && !arguments.get("playbook").isJsonNull()
                ? arguments.get("playbook").getAsString().trim()
                : "";
        if (playbookKey.isEmpty()) {
            return McpToolCallResult.error("Parameter 'playbook' (ID or name) is required.");
        }

        Playbook playbook = findPlaybook(playbookKey);
        if (playbook == null) {
            return McpToolCallResult.error("Playbook not found: " + playbookKey);
        }

        Map<String, String> mergedVars = new LinkedHashMap<>(playbook.getVariables());
        if (arguments.has("variables") && arguments.get("variables").isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : arguments.getAsJsonObject("variables").entrySet()) {
                if (entry.getValue() != null && entry.getValue().isJsonPrimitive()) {
                    mergedVars.put(entry.getKey(), entry.getValue().getAsString());
                }
            }
        }

        boolean dryRun = arguments.has("dryRun") && !arguments.get("dryRun").isJsonNull()
                && arguments.get("dryRun").getAsBoolean();

        List<String> renderedCommands = new ArrayList<>();
        for (PlaybookStep step : playbook.getSteps()) {
            renderedCommands.add(interpolateVariables(step.getCommand(), mergedVars));
        }

        if (dryRun) {
            JsonObject preview = new JsonObject();
            preview.addProperty("playbookId", playbook.getId());
            preview.addProperty("playbookName", playbook.getName());
            preview.addProperty("dryRun", true);
            preview.addProperty("failurePolicy", playbook.getFailurePolicy());
            JsonArray stepPreview = new JsonArray();
            for (int i = 0; i < playbook.getSteps().size(); i++) {
                PlaybookStep step = playbook.getSteps().get(i);
                JsonObject sObj = new JsonObject();
                sObj.addProperty("index", i + 1);
                sObj.addProperty("name", step.getName());
                sObj.addProperty("renderedCommand", renderedCommands.get(i));
                if (!step.getExpectedRegex().isBlank()) {
                    sObj.addProperty("expectedRegex", step.getExpectedRegex());
                }
                stepPreview.add(sObj);
            }
            preview.add("steps", stepPreview);
            securityGateway.recordAudit(TOOL_NAME, "Playbooks", "DRY_RUN " + playbook.getName(), "ALLOWED",
                    System.currentTimeMillis() - start);
            return McpToolCallResult.success(JsonRpcMessage.gson().toJson(preview), preview);
        }

        String tabIdentifier = arguments.has("tabId") && !arguments.get("tabId").isJsonNull()
                ? arguments.get("tabId").getAsString()
                : null;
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

        McpCancellationToken cancelToken = context != null ? context.getCancellationToken() : new McpCancellationToken();
        McpProgressSink progressSink = context != null ? context.getProgressSink() : McpProgressSink.NOOP;
        boolean abortOnFailure = !Playbook.POLICY_CONTINUE.equalsIgnoreCase(playbook.getFailurePolicy());
        JsonArray stepResults = new JsonArray();
        int passed = 0;
        int failed = 0;
        int totalSteps = playbook.getSteps().size();

        for (int i = 0; i < totalSteps; i++) {
            progressSink.report(i, (double) totalSteps,
                    "Running step " + (i + 1) + "/" + totalSteps + ": " + playbook.getSteps().get(i).getName());
            if (cancelToken.isCancelled()) {
                JsonObject cancelledObj = new JsonObject();
                cancelledObj.addProperty("index", i + 1);
                cancelledObj.addProperty("name", playbook.getSteps().get(i).getName());
                cancelledObj.addProperty("status", "CANCELLED");
                cancelledObj.addProperty("error", cancelToken.getCancelReason());
                stepResults.add(cancelledObj);
                failed++;
                break;
            }
            PlaybookStep step = playbook.getSteps().get(i);
            String cmd = renderedCommands.get(i);
            JsonObject sRes = new JsonObject();
            sRes.addProperty("index", i + 1);
            sRes.addProperty("name", step.getName());
            sRes.addProperty("command", cmd);

            GatewayCheckResult check = securityGateway.evaluateCommand(TOOL_NAME, cmd, sessionConfig);
            if (check.decision() != McpApprovalDecision.ALLOW) {
                sRes.addProperty("status", "BLOCKED");
                sRes.addProperty("error", check.rejectReason());
                stepResults.add(sRes);
                failed++;
                if (abortOnFailure && !step.isIgnoreFailure()) {
                    break;
                }
                continue;
            }

            try {
                CancellableExecResult execRes = sshService.executeRemoteCommandCancellable(
                        check.processedCommand(),
                        step.getTimeoutSeconds(),
                        cancelToken::isCancelled,
                        cancelToken::onCancel
                );
                McpSecurityGateway.TruncatedOutput outRetained =
                        securityGateway.truncateOutputWithRetention(execRes.stdout(), TOOL_NAME, sessionLabel);
                String combinedForAssert = (execRes.stdout() != null ? execRes.stdout() : "")
                        + "\n" + (execRes.stderr() != null ? execRes.stderr() : "");
                boolean regexPassed = step.getExpectedRegex().isBlank()
                        || Pattern.compile(step.getExpectedRegex(), Pattern.MULTILINE).matcher(combinedForAssert).find();
                boolean stepOk = !execRes.timedOut() && !execRes.cancelled() && execRes.exitCode() == 0 && regexPassed;

                sRes.addProperty("status", stepOk ? "PASSED" : "FAILED");
                sRes.addProperty("exitCode", execRes.exitCode());
                sRes.addProperty("stdout", outRetained.text());
                if (outRetained.outputId() != null) {
                    sRes.addProperty("outputId", outRetained.outputId());
                }
                if (!regexPassed) {
                    sRes.addProperty("assertionError", "Output did not match expectedRegex: " + step.getExpectedRegex());
                }
                stepResults.add(sRes);
                if (stepOk) {
                    passed++;
                } else {
                    failed++;
                    if (abortOnFailure && !step.isIgnoreFailure()) {
                        break;
                    }
                }
            } catch (Exception e) {
                sRes.addProperty("status", "ERROR");
                sRes.addProperty("error", e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
                stepResults.add(sRes);
                failed++;
                if (abortOnFailure && !step.isIgnoreFailure()) {
                    break;
                }
            }
        }

        progressSink.report(totalSteps, (double) totalSteps,
                "Finished playbook " + playbook.getName() + " (passed=" + passed + ", failed=" + failed + ")");
        long elapsed = System.currentTimeMillis() - start;
        JsonObject root = new JsonObject();
        root.addProperty("playbookId", playbook.getId());
        root.addProperty("playbookName", playbook.getName());
        root.addProperty("targetSession", sessionLabel);
        root.addProperty("passedSteps", passed);
        root.addProperty("failedSteps", failed);
        root.addProperty("totalSteps", playbook.getSteps().size());
        root.addProperty("durationMs", elapsed);
        root.add("steps", stepResults);

        securityGateway.recordAudit(TOOL_NAME, sessionLabel,
                "PLAYBOOK " + playbook.getName() + " [pass=" + passed + ", fail=" + failed + "]",
                failed == 0 ? "ALLOWED" : "ERROR", elapsed);
        return failed == 0
                ? McpToolCallResult.success(JsonRpcMessage.gson().toJson(root), root)
                : McpToolCallResult.error(JsonRpcMessage.gson().toJson(root), root);
    }

    private Playbook findPlaybook(String key) {
        if (playbookRepository == null) {
            return null;
        }
        return playbookRepository.getById(key).orElseGet(() -> {
            List<Playbook> all = playbookRepository.getAll();
            if (all != null) {
                for (Playbook pb : all) {
                    if (pb != null && key.equalsIgnoreCase(pb.getName().trim())) {
                        return pb;
                    }
                }
            }
            return null;
        });
    }

    /**
     * 执行 {@code ${VAR}} 变量占位符替换（未定义变量保留原文）。
     */
    public static String interpolateVariables(String template, Map<String, String> variables) {
        if (template == null || template.isEmpty() || variables == null || variables.isEmpty()) {
            return template != null ? template : "";
        }
        Matcher matcher = VAR_PATTERN.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String key = matcher.group(1);
            String replacement = variables.get(key);
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement != null ? replacement : matcher.group(0)));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }
}
