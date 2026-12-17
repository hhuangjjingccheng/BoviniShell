package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.PortForwardRule;
import com.jgl.bovinishell.config.PortForwardRule.ForwardType;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.core.McpSessionBridge.TabResolutionResult;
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
import com.jgl.bovinishell.model.domain.ValidationResult;
import com.jgl.bovinishell.ssh.SshService;
import org.apache.sshd.common.util.net.SshdSocketAddress;

import java.util.List;

/**
 * MCP 工具：受控开启或关闭临时 SSH 端口转发隧道 ({@code bovini_tunnel_manage})。
 * <p>
 * 默认仅绑定本地回环 {@code 127.0.0.1}；凡涉及远程转发 ({@code REMOTE}) 或非回环监听地址（如 {@code 0.0.0.0}）
 * 一律施加固定 {@code HIGH} 风险下限强制人工审批，{@code READ_ONLY} 策略下全面阻断。
 */
@Singleton
public class TunnelManageTool implements McpToolHandler {
    public static final String TOOL_NAME = "bovini_tunnel_manage";

    private final McpSessionBridge sessionBridge;
    private final McpSecurityGateway securityGateway;

    @Inject
    public TunnelManageTool(McpSessionBridge sessionBridge, McpSecurityGateway securityGateway) {
        this.sessionBridge = sessionBridge;
        this.securityGateway = securityGateway;
    }

    @Override
    public McpToolKind getToolKind() {
        return McpToolKind.EXEC;
    }

    @Override
    public boolean isEnabled() {
        return securityGateway == null || securityGateway.getCurrentMcpConfig().isTunnelManageToolEnabled();
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "Start or stop a temporary SSH port-forwarding tunnel on an active SSH session (subject to security gateway approval; REMOTE or non-loopback binds require HIGH-risk manual confirmation).",
                SchemaBuilder.object()
                        .addEnumString("action", "Tunnel action: 'start' or 'stop'", List.of("start", "stop"), true)
                        .addString("tabId", "Optional target terminal tabId, session name, or host IP (defaults to active tab)", false)
                        .addString("ruleId", "Rule ID of an active tunnel to stop (required when action='stop')", false)
                        .addEnumString("type", "Forwarding type when action='start' (default: LOCAL)", List.of("LOCAL", "REMOTE", "DYNAMIC"), false)
                        .addString("bindHost", "Bind host address when action='start' (default: 127.0.0.1)", false)
                        .addInteger("bindPort", "Bind port when action='start' (0 for random free port, 1-65535)", false)
                        .addString("targetHost", "Target host when action='start' for LOCAL/REMOTE (default: 127.0.0.1)", false)
                        .addInteger("targetPort", "Target port when action='start' for LOCAL/REMOTE", false)
                        .addString("name", "Optional friendly tunnel label", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String action = getStringArg(arguments, "action").toLowerCase();
        if (!"start".equals(action) && !"stop".equals(action)) {
            return McpToolCallResult.error("Parameter 'action' must be 'start' or 'stop'.");
        }

        String tabIdentifier = arguments.has("tabId") && !arguments.get("tabId").isJsonNull()
                ? arguments.get("tabId").getAsString()
                : null;
        TabResolutionResult resolved = sessionBridge.resolveTabStrict(tabIdentifier);
        if (!resolved.resolved()) {
            return McpToolCallResult.error(resolved.errorMessage());
        }
        TerminalTab tab = resolved.tab();
        SshService ssh = tab.getSshService();
        SessionConfig sessionConfig = tab.getConfig();
        String sessionLabel = sessionConfig != null ? sessionConfig.getDisplayName() : tab.getTitle();
        if (ssh == null || !ssh.isConnected()) {
            return McpToolCallResult.error("Target session [" + sessionLabel + "] is not an active SSH connection.");
        }

        if ("stop".equals(action)) {
            String ruleId = getStringArg(arguments, "ruleId");
            if (ruleId.isEmpty()) {
                return McpToolCallResult.error("Parameter 'ruleId' is required when action='stop'.");
            }
            GatewayCheckResult check = securityGateway.evaluateMutatingFileAction(
                    TOOL_NAME, "STOP TUNNEL " + ruleId, "/tunnel/" + ruleId, null, sessionConfig);
            if (check.decision() != McpApprovalDecision.ALLOW) {
                return McpToolCallResult.error(check.rejectReason());
            }
            try {
                ssh.stopPortForwarding(ruleId);
                long elapsed = System.currentTimeMillis() - start;
                securityGateway.recordAudit(TOOL_NAME, sessionLabel, "STOP TUNNEL " + ruleId, "ALLOWED", elapsed);
                JsonObject res = new JsonObject();
                res.addProperty("action", "stop");
                res.addProperty("ruleId", ruleId);
                res.addProperty("status", "STOPPED");
                return McpToolCallResult.success(JsonRpcMessage.gson().toJson(res), res);
            } catch (Exception e) {
                long elapsed = System.currentTimeMillis() - start;
                securityGateway.recordAudit(TOOL_NAME, sessionLabel, "STOP TUNNEL FAILED " + ruleId, "ERROR", elapsed);
                return McpToolCallResult.error("Failed to stop tunnel: " + e.getMessage());
            }
        }

        // action == "start"
        ForwardType type = parseForwardType(getStringArg(arguments, "type"));
        String bindHost = getStringArg(arguments, "bindHost");
        if (bindHost.isEmpty()) {
            bindHost = "127.0.0.1";
        }
        int bindPort = arguments.has("bindPort") && !arguments.get("bindPort").isJsonNull()
                ? arguments.get("bindPort").getAsInt()
                : 0;
        String targetHost = getStringArg(arguments, "targetHost");
        if (targetHost.isEmpty()) {
            targetHost = "127.0.0.1";
        }
        int targetPort = arguments.has("targetPort") && !arguments.get("targetPort").isJsonNull()
                ? arguments.get("targetPort").getAsInt()
                : 0;
        String name = getStringArg(arguments, "name");
        if (name.isEmpty()) {
            name = "mcp-tunnel";
        }

        PortForwardRule rule = new PortForwardRule(name, type, bindHost, bindPort, targetHost, targetPort, false);
        ValidationResult validation = rule.validate();
        if (!validation.isValid()) {
            return McpToolCallResult.error("Invalid tunnel parameters: " + validation.getCombinedErrors("; "));
        }

        boolean nonLoopbackBind = !"127.0.0.1".equals(bindHost) && !"localhost".equalsIgnoreCase(bindHost) && !"::1".equals(bindHost);
        boolean highRisk = (type == ForwardType.REMOTE) || nonLoopbackBind;
        String summary = "START TUNNEL " + rule.toSummaryString();
        GatewayCheckResult check = highRisk
                ? securityGateway.evaluateHighRiskFileAction(TOOL_NAME, summary, "/tunnel/" + rule.getId(), null, sessionConfig)
                : securityGateway.evaluateMutatingFileAction(TOOL_NAME, summary, "/tunnel/" + rule.getId(), null, sessionConfig);
        if (check.decision() != McpApprovalDecision.ALLOW) {
            return McpToolCallResult.error(check.rejectReason());
        }

        try {
            SshdSocketAddress bound = ssh.startPortForwarding(rule);
            long elapsed = System.currentTimeMillis() - start;
            JsonObject res = new JsonObject();
            res.addProperty("action", "start");
            res.addProperty("ruleId", rule.getId());
            res.addProperty("type", type.name());
            res.addProperty("bindHost", bound != null ? bound.getHostName() : bindHost);
            res.addProperty("bindPort", bound != null ? bound.getPort() : bindPort);
            res.addProperty("targetHost", targetHost);
            res.addProperty("targetPort", targetPort);
            res.addProperty("summary", rule.toSummaryString());
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, summary, "ALLOWED", elapsed);
            return McpToolCallResult.success(JsonRpcMessage.gson().toJson(res), res);
        } catch (Exception e) {
            long elapsed = System.currentTimeMillis() - start;
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, "START TUNNEL FAILED " + rule.toSummaryString(), "ERROR", elapsed);
            return McpToolCallResult.error("Failed to start SSH tunnel: " + e.getMessage());
        }
    }

    private static ForwardType parseForwardType(String raw) {
        if ("REMOTE".equalsIgnoreCase(raw)) {
            return ForwardType.REMOTE;
        }
        if ("DYNAMIC".equalsIgnoreCase(raw)) {
            return ForwardType.DYNAMIC;
        }
        return ForwardType.LOCAL;
    }

    private static String getStringArg(JsonObject args, String key) {
        if (args == null || !args.has(key) || args.get(key).isJsonNull()) {
            return "";
        }
        return args.get(key).getAsString().trim();
    }
}
