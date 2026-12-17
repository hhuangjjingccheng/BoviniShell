package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.mcp.core.McpCancellationToken;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.core.McpSessionBridge.TabResolutionResult;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.core.McpToolKind;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.model.TerminalTab;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * MCP 只读工具：等待可见交互式终端屏幕出现匹配指定正则的输出或提示符 ({@code bovini_terminal_wait})。
 * <p>
 * 解决 AI 调用 {@code bovini_terminal_send} 后只能靠盲猜重复轮询 {@code bovini_terminal_read} 的痛点，
 * 支持协作取消与脱敏输出返回。
 */
@Singleton
public class TerminalWaitTool implements McpToolHandler {
    public static final String TOOL_NAME = "bovini_terminal_wait";
    private static final long POLL_INTERVAL_MS = 150L;

    private final McpSessionBridge sessionBridge;
    private final McpSecurityGateway securityGateway;

    @Inject
    public TerminalWaitTool(McpSessionBridge sessionBridge, McpSecurityGateway securityGateway) {
        this.sessionBridge = sessionBridge;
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
                "Wait until an open terminal tab's recent screen output matches a regex pattern (e.g. shell prompt or completion marker), or until timeout expires.",
                SchemaBuilder.object()
                        .addString("pattern", "Regex pattern to wait for in the terminal screen buffer", true)
                        .addString("tabId", "Optional target terminal tabId, session name, or host IP (defaults to active tab)", false)
                        .addInteger("timeoutSeconds", "Maximum wait time in seconds (1-60, default: 10)", false)
                        .addInteger("lines", "Recent screen lines to scan per poll (10-500, default: 80)", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String rawPattern = arguments.has("pattern") && !arguments.get("pattern").isJsonNull()
                ? arguments.get("pattern").getAsString()
                : "";
        if (rawPattern.isBlank() || rawPattern.length() > 256) {
            return McpToolCallResult.error("Parameter 'pattern' must be a non-empty regex (<= 256 chars).");
        }
        Pattern compiled;
        try {
            compiled = Pattern.compile(rawPattern, Pattern.MULTILINE);
        } catch (PatternSyntaxException e) {
            return McpToolCallResult.error("Invalid 'pattern' regex: " + e.getMessage());
        }

        String tabIdentifier = arguments.has("tabId") && !arguments.get("tabId").isJsonNull()
                ? arguments.get("tabId").getAsString()
                : null;
        TabResolutionResult resolved = sessionBridge.resolveTabStrict(tabIdentifier);
        if (!resolved.resolved()) {
            return McpToolCallResult.error(resolved.errorMessage());
        }
        TerminalTab tab = resolved.tab();
        SessionConfig cfg = tab.getConfig();
        String sessionLabel = cfg != null ? cfg.getDisplayName() : tab.getTitle();

        int timeoutSec = arguments.has("timeoutSeconds") && !arguments.get("timeoutSeconds").isJsonNull()
                ? Math.clamp(arguments.get("timeoutSeconds").getAsInt(), 1, 60)
                : 10;
        int lines = arguments.has("lines") && !arguments.get("lines").isJsonNull()
                ? Math.clamp(arguments.get("lines").getAsInt(), 10, 500)
                : 80;

        McpCancellationToken cancelToken = context != null ? context.getCancellationToken() : new McpCancellationToken();
        long deadline = start + timeoutSec * 1000L;
        String lastScreen = "";
        String matchedText = null;

        while (true) {
            if (cancelToken.isCancelled()) {
                long elapsed = System.currentTimeMillis() - start;
                securityGateway.recordAudit(TOOL_NAME, sessionLabel, "WAIT CANCELLED: " + rawPattern, "CANCELLED", elapsed);
                return McpToolCallResult.error("Wait cancelled: " + cancelToken.getCancelReason());
            }
            lastScreen = sessionBridge.readTerminalScreenLines(tab, lines);
            Matcher m = compiled.matcher(lastScreen);
            if (m.find()) {
                matchedText = m.group();
                break;
            }
            long remaining = deadline - System.currentTimeMillis();
            if (remaining <= 0L) {
                break;
            }
            try {
                Thread.sleep(Math.min(POLL_INTERVAL_MS, remaining));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        long elapsed = System.currentTimeMillis() - start;
        String safeScreen = securityGateway.truncateOutput(lastScreen);
        boolean matched = matchedText != null;

        JsonObject structured = new JsonObject();
        structured.addProperty("tabId", tab.getId());
        structured.addProperty("pattern", rawPattern);
        structured.addProperty("matched", matched);
        if (matched) {
            structured.addProperty("matchedText", securityGateway.truncateOutput(matchedText));
        }
        structured.addProperty("elapsedMs", elapsed);
        structured.addProperty("screen", safeScreen);

        securityGateway.recordAudit(TOOL_NAME, sessionLabel,
                "WAIT /" + rawPattern + "/ -> " + (matched ? "MATCHED" : "TIMEOUT"),
                matched ? "ALLOWED" : "ERROR", elapsed);

        if (!matched) {
            return McpToolCallResult.error(
                    "Timed out after " + timeoutSec + "s waiting for pattern /" + rawPattern + "/.\n--- latest screen ---\n" + safeScreen,
                    structured);
        }
        return McpToolCallResult.success(
                "Matched /" + rawPattern + "/ in " + elapsed + "ms.\n--- latest screen ---\n" + safeScreen,
                structured);
    }
}
