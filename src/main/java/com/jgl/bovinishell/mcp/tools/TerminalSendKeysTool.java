package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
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

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * MCP 工具：向可见交互式 PTY 终端发送结构化控制按键序列 ({@code bovini_terminal_send_keys})。
 * <p>
 * 支持 {@code CTRL_C}、{@code CTRL_D}、{@code CTRL_Z}、{@code CTRL_L}、{@code ENTER}、{@code TAB}、{@code ESC}、
 * 方向键（{@code UP/DOWN/LEFT/RIGHT}）、{@code BACKSPACE} 与 {@code SPACE}，
 * 受单门禁 {@link McpToolKind#PTY_INPUT} 保护（{@code READ_ONLY} 直接拦截，{@code GUARDED} 触发审批）。
 */
@Singleton
public class TerminalSendKeysTool implements McpToolHandler {
    public static final String TOOL_NAME = "bovini_terminal_send_keys";

    private static final Map<String, byte[]> KEY_SEQUENCES = Map.ofEntries(
            Map.entry("CTRL_C", new byte[]{0x03}),
            Map.entry("CTRL_D", new byte[]{0x04}),
            Map.entry("CTRL_Z", new byte[]{0x1A}),
            Map.entry("CTRL_L", new byte[]{0x0C}),
            Map.entry("ENTER", new byte[]{'\r'}),
            Map.entry("TAB", new byte[]{'\t'}),
            Map.entry("ESC", new byte[]{0x1B}),
            Map.entry("BACKSPACE", new byte[]{0x7F}),
            Map.entry("SPACE", new byte[]{' '}),
            Map.entry("UP", "\u001B[A".getBytes(StandardCharsets.US_ASCII)),
            Map.entry("DOWN", "\u001B[B".getBytes(StandardCharsets.US_ASCII)),
            Map.entry("RIGHT", "\u001B[C".getBytes(StandardCharsets.US_ASCII)),
            Map.entry("LEFT", "\u001B[D".getBytes(StandardCharsets.US_ASCII))
    );

    private final McpSessionBridge sessionBridge;
    private final McpSecurityGateway securityGateway;

    @Inject
    public TerminalSendKeysTool(McpSessionBridge sessionBridge, McpSecurityGateway securityGateway) {
        this.sessionBridge = sessionBridge;
        this.securityGateway = securityGateway;
    }

    @Override
    public McpToolKind getToolKind() {
        return McpToolKind.PTY_INPUT;
    }

    @Override
    public McpToolSchema getSchema() {
        JsonObject keysProp = new JsonObject();
        keysProp.addProperty("type", "array");
        JsonObject items = new JsonObject();
        items.addProperty("type", "string");
        keysProp.add("items", items);
        keysProp.addProperty("description",
                "Ordered list of key tokens (CTRL_C, CTRL_D, CTRL_Z, CTRL_L, ENTER, TAB, ESC, BACKSPACE, SPACE, UP, DOWN, LEFT, RIGHT)");

        JsonObject schema = SchemaBuilder.object()
                .addString("tabId", "Optional target terminal tabId, session name, or host IP (defaults to active tab)", false)
                .build();
        schema.getAsJsonObject("properties").add("keys", keysProp);
        JsonArray req = new JsonArray();
        req.add("keys");
        schema.add("required", req);

        return new McpToolSchema(
                TOOL_NAME,
                "Send structured terminal control keys (e.g. CTRL_C, CTRL_D, TAB, ESC, ENTER, arrow keys) to an open interactive PTY tab.",
                schema
        );
    }

    /**
     * 将按键名列表解码为原始 ANSI/控制字节序列（若含未知按键名返回 null）。
     */
    public static byte[] encodeKeys(List<String> keys) {
        if (keys == null || keys.isEmpty() || keys.size() > 32) {
            return null;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (String rawKey : keys) {
            if (rawKey == null || rawKey.isBlank()) {
                return null;
            }
            byte[] seq = KEY_SEQUENCES.get(rawKey.trim().toUpperCase(Locale.ROOT));
            if (seq == null) {
                return null;
            }
            out.writeBytes(seq);
        }
        return out.toByteArray();
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        List<String> keys = extractKeys(arguments);
        byte[] encoded = encodeKeys(keys);
        if (encoded == null) {
            return McpToolCallResult.error("Parameter 'keys' must contain 1..32 supported key names: "
                    + String.join(", ", KEY_SEQUENCES.keySet().stream().sorted().toList()));
        }

        String tabIdentifier = arguments.has("tabId") && !arguments.get("tabId").isJsonNull()
                ? arguments.get("tabId").getAsString()
                : null;
        TabResolutionResult resolved = sessionBridge.resolveTabStrict(tabIdentifier);
        if (!resolved.resolved()) {
            return McpToolCallResult.error(resolved.errorMessage());
        }
        TerminalTab tab = resolved.tab();
        SessionConfig sessionConfig = tab.getConfig();
        String sessionLabel = sessionConfig != null ? sessionConfig.getDisplayName() : tab.getTitle();

        String summary = "SEND_KEYS [" + String.join("+", keys) + "]";
        GatewayCheckResult check = securityGateway.evaluateMutatingFileAction(
                TOOL_NAME, summary, "/pty/" + tab.getId(), null, sessionConfig);
        if (check.decision() != McpApprovalDecision.ALLOW) {
            return McpToolCallResult.error(check.rejectReason());
        }

        boolean ok = sessionBridge.sendRawBytesToTab(tab, encoded);
        long elapsed = System.currentTimeMillis() - start;
        if (!ok) {
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, summary, "ERROR", elapsed);
            return McpToolCallResult.error("Failed to send keys to terminal tab [" + tab.getTitle() + "].");
        }

        securityGateway.recordAudit(TOOL_NAME, sessionLabel, summary, "ALLOWED", elapsed);
        JsonObject structured = new JsonObject();
        structured.addProperty("tabId", tab.getId());
        structured.addProperty("bytesSent", encoded.length);
        structured.addProperty("keys", String.join("+", keys));
        return McpToolCallResult.success(JsonRpcMessage.gson().toJson(structured), structured);
    }

    private static List<String> extractKeys(JsonObject arguments) {
        List<String> result = new ArrayList<>();
        if (arguments == null || !arguments.has("keys") || arguments.get("keys").isJsonNull()) {
            return result;
        }
        JsonElement el = arguments.get("keys");
        if (el.isJsonArray()) {
            for (JsonElement item : el.getAsJsonArray()) {
                if (item != null && item.isJsonPrimitive()) {
                    result.add(item.getAsString().trim());
                }
            }
        } else if (el.isJsonPrimitive()) {
            for (String token : el.getAsString().split("[,;\\s+]+")) {
                if (!token.isBlank()) {
                    result.add(token.trim());
                }
            }
        }
        return result;
    }
}
