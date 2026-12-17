package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.PortForwardRule;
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
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ssh.SshService.ActivePortForward;
import org.apache.sshd.common.util.net.SshdSocketAddress;

import java.util.List;

/**
 * MCP 只读工具：列举当前已建立的活动 SSH 端口转发隧道 ({@code bovini_tunnel_list})。
 */
@Singleton
public class TunnelListTool implements McpToolHandler {
    public static final String TOOL_NAME = "bovini_tunnel_list";

    private final McpSessionBridge sessionBridge;
    private final McpSecurityGateway securityGateway;

    @Inject
    public TunnelListTool(McpSessionBridge sessionBridge, McpSecurityGateway securityGateway) {
        this.sessionBridge = sessionBridge;
        this.securityGateway = securityGateway;
    }

    @Override
    public McpToolKind getToolKind() {
        return McpToolKind.READ;
    }

    @Override
    public boolean isEnabled() {
        return securityGateway == null || securityGateway.getCurrentMcpConfig().isTunnelManageToolEnabled();
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "List active SSH port-forwarding tunnels (Local -L, Remote -R, Dynamic SOCKS -D) on a target tab or across all connected SSH sessions.",
                SchemaBuilder.object()
                        .addString("tabId", "Optional target terminal tabId, session name, or host IP. Omit to list tunnels across all connected SSH tabs.", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String tabIdentifier = arguments.has("tabId") && !arguments.get("tabId").isJsonNull()
                ? arguments.get("tabId").getAsString().trim()
                : "";

        List<TerminalTab> targetTabs;
        if (!tabIdentifier.isEmpty()) {
            TabResolutionResult resolved = sessionBridge.resolveTabStrict(tabIdentifier);
            if (!resolved.resolved()) {
                return McpToolCallResult.error(resolved.errorMessage());
            }
            targetTabs = List.of(resolved.tab());
        } else {
            targetTabs = sessionBridge.getAllOpenTerminalTabs();
        }

        JsonArray tunnelsArr = new JsonArray();
        for (TerminalTab tab : targetTabs) {
            SshService ssh = tab.getSshService();
            if (ssh == null || !ssh.isConnected()) {
                continue;
            }
            SessionConfig cfg = tab.getConfig();
            String label = cfg != null ? cfg.getDisplayName() : tab.getTitle();
            for (ActivePortForward active : ssh.getActivePortForwards()) {
                PortForwardRule rule = active.getRule();
                SshdSocketAddress bound = active.getBoundAddress();
                JsonObject obj = new JsonObject();
                obj.addProperty("tabId", tab.getId());
                obj.addProperty("sessionName", label);
                obj.addProperty("ruleId", rule.getId());
                obj.addProperty("name", rule.getName());
                obj.addProperty("type", rule.getEffectiveType().name());
                obj.addProperty("bindHost", bound != null ? bound.getHostName() : rule.getEffectiveBindHost());
                obj.addProperty("bindPort", bound != null ? bound.getPort() : rule.getBindPort());
                obj.addProperty("targetHost", rule.getEffectiveTargetHost());
                obj.addProperty("targetPort", rule.getTargetPort());
                obj.addProperty("summary", rule.toSummaryString());
                tunnelsArr.add(obj);
            }
        }

        JsonObject root = new JsonObject();
        root.addProperty("count", tunnelsArr.size());
        root.add("tunnels", tunnelsArr);
        long elapsed = System.currentTimeMillis() - start;
        if (securityGateway != null) {
            securityGateway.recordAudit(TOOL_NAME, tabIdentifier.isEmpty() ? "Workspace" : tabIdentifier,
                    "Listed " + tunnelsArr.size() + " active tunnels", "ALLOWED", elapsed);
        }
        return McpToolCallResult.success(JsonRpcMessage.gson().toJson(root), root);
    }
}
