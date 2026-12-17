package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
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
import com.jgl.bovinishell.mcp.security.McpSensitivePathGuard;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ssh.SftpFileItem;
import com.jgl.bovinishell.ssh.SftpService;
import com.jgl.bovinishell.ssh.SftpServiceImpl;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.dialog.McpApprovalDialog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * MCP 工具：基于 SFTP 通道执行远程文件全生命周期操作 ({@code bovini_sftp_operation})。
 * <p>
 * 支持 {@code list}、{@code stat}、{@code read}（脱敏 + OutputStore 分页留存）、{@code write}（Diff + 自动备份）、
 * {@code patch}（精准局部替换 + 精简 Diff + 自动备份）、{@code mkdir}、{@code rename} 与 {@code delete}（固定 HIGH 风险下限 + 核心目录硬阻断）。
 */
@Singleton
public class SftpFileTool implements McpToolHandler {
    private static final Logger log = LoggerFactory.getLogger(SftpFileTool.class);
    public static final String TOOL_NAME = "bovini_sftp_operation";

    private static final Set<String> PROTECTED_DELETE_ROOTS = Set.of(
            "/", "/bin", "/boot", "/dev", "/etc", "/home", "/lib", "/lib64",
            "/opt", "/proc", "/root", "/run", "/sbin", "/srv", "/sys", "/usr", "/var"
    );

    private final McpSessionBridge sessionBridge;
    private final McpSecurityGateway securityGateway;

    @Inject
    public SftpFileTool(McpSessionBridge sessionBridge, McpSecurityGateway securityGateway) {
        this.sessionBridge = sessionBridge;
        this.securityGateway = securityGateway;
    }

    @Override
    public McpToolKind getToolKind() {
        return McpToolKind.FILE_OPERATION;
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "Perform SFTP operations on an active SSH session: 'list' directory, 'stat' metadata, 'read' text file, "
                        + "'write' full text file, 'patch' exact substring replacement (preferred for config edits), "
                        + "'mkdir' directory, 'rename' path, or 'delete' file/directory (HIGH risk).",
                SchemaBuilder.object()
                        .addEnumString("action", "SFTP action to perform",
                                List.of("list", "stat", "read", "write", "patch", "mkdir", "rename", "delete"), true)
                        .addString("remotePath", "Remote directory or file path (e.g., /etc/nginx/nginx.conf)", true)
                        .addString("content", "Full text content to write when action='write'", false)
                        .addString("oldText", "Exact existing text snippet to replace when action='patch'", false)
                        .addString("newText", "Replacement text snippet when action='patch'", false)
                        .addBoolean("replaceAll", "When action='patch', replace all occurrences instead of requiring a unique match (default: false)", false)
                        .addString("targetPath", "Destination remote path when action='rename'", false)
                        .addString("tabId", "Optional target terminal tabId, session name, or host IP (defaults to active tab)", false)
                        .build()
        );
    }

    /**
     * 工厂方法（子类测试可覆写以注入模拟 SFTP 实现）。
     */
    protected SftpService createSftpService(SshService sshService) {
        return new SftpServiceImpl(sshService);
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        String action = getStringArg(arguments, "action").toLowerCase();
        String remotePath = getStringArg(arguments, "remotePath");
        String tabIdentifier = arguments.has("tabId") && !arguments.get("tabId").isJsonNull()
                ? arguments.get("tabId").getAsString()
                : null;

        if (action.isEmpty() || remotePath.isEmpty()) {
            return McpToolCallResult.error("Parameters 'action' and 'remotePath' are required.");
        }

        TerminalTab tab = sessionBridge.resolveTab(tabIdentifier);
        if (tab == null) {
            return McpToolCallResult.error("No active terminal session found.");
        }
        SshService sshService = tab.getSshService();
        SessionConfig sessionConfig = tab.getConfig();
        String sessionLabel = sessionConfig != null ? sessionConfig.getDisplayName() : tab.getTitle();

        int timeoutSec = (context != null && context.getMcpConfig() != null)
                ? context.getMcpConfig().getCommandTimeoutSeconds()
                : AppConstants.DEFAULT_MCP_TIMEOUT_SECONDS;
        boolean autoBackup = context == null || context.getMcpConfig() == null
                || context.getMcpConfig().isAutoBackupBeforeWrite();

        // 1. 敏感凭据文件读取防护
        if ("read".equals(action) || "patch".equals(action)) {
            GatewayCheckResult readCheck = securityGateway.evaluateFileReadAction(TOOL_NAME, remotePath, sessionConfig);
            if (readCheck.decision() != McpApprovalDecision.ALLOW) {
                return McpToolCallResult.error(readCheck.rejectReason());
            }
        }

        // 2. delete 动作核心系统目录硬阻断（任何策略均不可绕过）
        if ("delete".equals(action)) {
            String normalized = McpSensitivePathGuard.normalizePath(remotePath);
            if (PROTECTED_DELETE_ROOTS.contains(normalized)) {
                String reason = "Blocked destructive SFTP delete on protected system directory: " + normalized;
                securityGateway.recordAudit(TOOL_NAME, sessionLabel, "[DANGER] DELETE " + normalized, "BLOCKED", 0L);
                return McpToolCallResult.error(reason);
            }
        }

        // 3. rename 参数前置校验
        String targetPath = getStringArg(arguments, "targetPath");
        if ("rename".equals(action) && targetPath.isEmpty()) {
            return McpToolCallResult.error("Parameter 'targetPath' is required when action='rename'.");
        }

        // 4. patch 参数前置校验与原文件预读 + 唯一匹配检查
        String existingContentForBackup = null;
        String patchedContent = null;
        int patchOccurrences = 0;
        if ("patch".equals(action)) {
            String oldText = arguments.has("oldText") && !arguments.get("oldText").isJsonNull()
                    ? arguments.get("oldText").getAsString()
                    : "";
            String newText = arguments.has("newText") && !arguments.get("newText").isJsonNull()
                    ? arguments.get("newText").getAsString()
                    : "";
            boolean replaceAll = arguments.has("replaceAll") && !arguments.get("replaceAll").isJsonNull()
                    && arguments.get("replaceAll").getAsBoolean();
            if (oldText.isEmpty()) {
                return McpToolCallResult.error("Parameter 'oldText' must be non-empty when action='patch'.");
            }
            if (sshService == null || !sshService.isConnected()) {
                securityGateway.recordAudit(TOOL_NAME, sessionLabel, "PATCH " + remotePath, "ERROR", 0L);
                return McpToolCallResult.error("Target session [" + sessionLabel + "] is not an active SSH connection.");
            }
            try {
                SftpService previewSftp = createSftpService(sshService);
                existingContentForBackup = previewSftp.readTextFile(remotePath)
                        .get(Math.min(timeoutSec, 15), TimeUnit.SECONDS);
            } catch (Exception e) {
                String msg = e.getCause() != null ? e.getCause().getMessage() : e.getMessage();
                return McpToolCallResult.error("Failed to read target file before patch: " + msg);
            }
            if (existingContentForBackup == null) {
                return McpToolCallResult.error("Target file content is empty or unreadable: " + remotePath);
            }
            patchOccurrences = countOccurrences(existingContentForBackup, oldText);
            if (patchOccurrences == 0) {
                return McpToolCallResult.error("Patch failed: 'oldText' not found in " + remotePath);
            }
            if (!replaceAll && patchOccurrences > 1) {
                return McpToolCallResult.error("Patch ambiguous: 'oldText' matched " + patchOccurrences
                        + " times in " + remotePath + ". Provide more surrounding context or set replaceAll=true.");
            }
            patchedContent = replaceAll
                    ? existingContentForBackup.replace(oldText, newText)
                    : replaceFirstLiteral(existingContentForBackup, oldText, newText);
            patchOccurrences = replaceAll ? patchOccurrences : 1;

            String diffPreview = McpApprovalDialog.buildUnifiedDiff(existingContentForBackup, patchedContent, 80);
            GatewayCheckResult check = securityGateway.evaluateMutatingFileAction(
                    TOOL_NAME, "PATCH " + remotePath + " (" + patchOccurrences + " replacement)",
                    remotePath, diffPreview, sessionConfig);
            if (check.decision() != McpApprovalDecision.ALLOW) {
                return McpToolCallResult.error(check.rejectReason());
            }
        } else if ("write".equals(action) || "mkdir".equals(action) || "rename".equals(action)) {
            String summary = "rename".equals(action)
                    ? "RENAME " + remotePath + " -> " + targetPath
                    : action.toUpperCase() + " " + remotePath;
            String diffPreview = null;
            if ("write".equals(action)) {
                String newContent = arguments.has("content") && !arguments.get("content").isJsonNull()
                        ? arguments.get("content").getAsString()
                        : "";
                if (sshService != null && sshService.isConnected()) {
                    try {
                        SftpService previewSftp = createSftpService(sshService);
                        existingContentForBackup = previewSftp.readTextFile(remotePath)
                                .get(Math.min(timeoutSec, 10), TimeUnit.SECONDS);
                    } catch (Exception e) {
                        log.debug("写前预读远端文件 [{}] 忽略（可能为新文件）: {}", remotePath, e.getMessage());
                    }
                }
                diffPreview = McpApprovalDialog.buildUnifiedDiff(existingContentForBackup, newContent, 80);
            }
            String checkPath = "rename".equals(action)
                    && McpSensitivePathGuard.matchSensitiveWritePath(targetPath) != null
                    ? targetPath
                    : remotePath;
            GatewayCheckResult check = securityGateway.evaluateMutatingFileAction(
                    TOOL_NAME, summary, checkPath, diffPreview, sessionConfig);
            if (check.decision() != McpApprovalDecision.ALLOW) {
                return McpToolCallResult.error(check.rejectReason());
            }
        } else if ("delete".equals(action)) {
            GatewayCheckResult check = securityGateway.evaluateHighRiskFileAction(
                    TOOL_NAME, "DELETE " + remotePath, remotePath, null, sessionConfig);
            if (check.decision() != McpApprovalDecision.ALLOW) {
                return McpToolCallResult.error(check.rejectReason());
            }
        }

        if (sshService == null || !sshService.isConnected()) {
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, action + " " + remotePath, "ERROR", 0L);
            return McpToolCallResult.error("Target session [" + sessionLabel + "] is not an active SSH connection.");
        }

        SftpService sftp = createSftpService(sshService);
        try {
            return switch (action) {
                case "list" -> handleList(sftp, remotePath, timeoutSec, sessionLabel, start);
                case "stat" -> handleStat(sftp, remotePath, timeoutSec, sessionLabel, start);
                case "read" -> handleRead(sftp, remotePath, timeoutSec, sessionLabel, start);
                case "write" -> handleWrite(sftp, remotePath,
                        arguments.has("content") && !arguments.get("content").isJsonNull()
                                ? arguments.get("content").getAsString() : "",
                        existingContentForBackup, autoBackup, timeoutSec, sessionLabel, start);
                case "patch" -> handlePatch(sftp, remotePath, patchedContent, existingContentForBackup,
                        patchOccurrences, autoBackup, timeoutSec, sessionLabel, start);
                case "mkdir" -> {
                    sftp.mkdir(remotePath).get(timeoutSec, TimeUnit.SECONDS);
                    long elapsed = System.currentTimeMillis() - start;
                    securityGateway.recordAudit(TOOL_NAME, sessionLabel, "MKDIR " + remotePath, "ALLOWED", elapsed);
                    yield McpToolCallResult.success("Successfully created remote directory: " + remotePath);
                }
                case "rename" -> {
                    sftp.rename(remotePath, targetPath).get(timeoutSec, TimeUnit.SECONDS);
                    long elapsed = System.currentTimeMillis() - start;
                    securityGateway.recordAudit(TOOL_NAME, sessionLabel, "RENAME " + remotePath + " -> " + targetPath, "ALLOWED", elapsed);
                    JsonObject structured = new JsonObject();
                    structured.addProperty("oldPath", remotePath);
                    structured.addProperty("newPath", targetPath);
                    yield McpToolCallResult.success("Successfully renamed " + remotePath + " to " + targetPath, structured);
                }
                case "delete" -> {
                    sftp.delete(remotePath).get(timeoutSec, TimeUnit.SECONDS);
                    long elapsed = System.currentTimeMillis() - start;
                    securityGateway.recordAudit(TOOL_NAME, sessionLabel, "DELETE " + remotePath, "ALLOWED", elapsed);
                    yield McpToolCallResult.success("Successfully deleted remote path: " + remotePath);
                }
                default -> McpToolCallResult.error("Unsupported SFTP action: " + action);
            };
        } catch (Exception e) {
            long elapsed = System.currentTimeMillis() - start;
            securityGateway.recordAudit(TOOL_NAME, sessionLabel, action.toUpperCase() + " " + remotePath, "ERROR", elapsed);
            String msg = e.getCause() != null ? e.getCause().getMessage() : e.getMessage();
            return McpToolCallResult.error("SFTP operation failed: " + msg);
        }
    }

    private McpToolCallResult handleList(SftpService sftp, String remotePath, int timeoutSec, String sessionLabel, long start)
            throws Exception {
        List<SftpFileItem> items = sftp.listDir(remotePath).get(timeoutSec, TimeUnit.SECONDS);
        JsonArray arr = new JsonArray();
        if (items != null) {
            for (SftpFileItem item : items) {
                if (".".equals(item.getFilename()) || "..".equals(item.getFilename())) {
                    continue;
                }
                JsonObject obj = new JsonObject();
                obj.addProperty("name", item.getFilename());
                obj.addProperty("directory", item.isDirectory());
                obj.addProperty("size", item.getSize());
                obj.addProperty("owner", item.getOwner() != null ? item.getOwner() : "");
                obj.addProperty("permissions", Integer.toOctalString(item.getPermissions() & 0777));
                arr.add(obj);
            }
        }
        long elapsed = System.currentTimeMillis() - start;
        securityGateway.recordAudit(TOOL_NAME, sessionLabel, "LIST " + remotePath, "ALLOWED", elapsed);
        return McpToolCallResult.success(JsonRpcMessage.gson().toJson(arr));
    }

    private McpToolCallResult handleStat(SftpService sftp, String remotePath, int timeoutSec, String sessionLabel, long start)
            throws Exception {
        String normalized = McpSensitivePathGuard.normalizePath(remotePath);
        int lastSlash = normalized.lastIndexOf('/');
        String parentDir = lastSlash > 0 ? normalized.substring(0, lastSlash) : "/";
        String targetName = lastSlash >= 0 && lastSlash < normalized.length() - 1
                ? normalized.substring(lastSlash + 1)
                : "";

        JsonObject stat = new JsonObject();
        stat.addProperty("remotePath", normalized);
        if ("/".equals(normalized) || targetName.isEmpty()) {
            stat.addProperty("exists", true);
            stat.addProperty("directory", true);
            stat.addProperty("size", 0L);
        } else {
            List<SftpFileItem> siblings = sftp.listDir(parentDir).get(timeoutSec, TimeUnit.SECONDS);
            SftpFileItem matched = null;
            if (siblings != null) {
                for (SftpFileItem item : siblings) {
                    if (targetName.equals(item.getFilename())) {
                        matched = item;
                        break;
                    }
                }
            }
            if (matched == null) {
                stat.addProperty("exists", false);
            } else {
                stat.addProperty("exists", true);
                stat.addProperty("name", matched.getFilename());
                stat.addProperty("directory", matched.isDirectory());
                stat.addProperty("size", matched.getSize());
                stat.addProperty("owner", matched.getOwner() != null ? matched.getOwner() : "");
                stat.addProperty("permissions", Integer.toOctalString(matched.getPermissions() & 0777));
            }
        }
        long elapsed = System.currentTimeMillis() - start;
        securityGateway.recordAudit(TOOL_NAME, sessionLabel, "STAT " + normalized, "ALLOWED", elapsed);
        return McpToolCallResult.success(JsonRpcMessage.gson().toJson(stat), stat);
    }

    private McpToolCallResult handleRead(SftpService sftp, String remotePath, int timeoutSec, String sessionLabel, long start)
            throws Exception {
        String content = sftp.readTextFile(remotePath).get(timeoutSec, TimeUnit.SECONDS);
        McpSecurityGateway.TruncatedOutput retained =
                securityGateway.truncateOutputWithRetention(content, TOOL_NAME, sessionLabel);
        long elapsed = System.currentTimeMillis() - start;
        securityGateway.recordAudit(TOOL_NAME, sessionLabel, "READ " + remotePath, "ALLOWED", elapsed);
        if (retained.outputId() != null) {
            JsonObject structured = new JsonObject();
            structured.addProperty("remotePath", remotePath);
            structured.addProperty("truncated", true);
            structured.addProperty("outputId", retained.outputId());
            structured.addProperty("totalChars", retained.totalChars());
            structured.addProperty("content", retained.text());
            return McpToolCallResult.success(retained.text(), structured);
        }
        return McpToolCallResult.success(retained.text());
    }

    private McpToolCallResult handleWrite(SftpService sftp, String remotePath, String content,
                                          String existingContentForBackup, boolean autoBackup,
                                          int timeoutSec, String sessionLabel, long start) throws Exception {
        String backupPath = performAutoBackup(sftp, remotePath, existingContentForBackup, autoBackup, timeoutSec);
        sftp.writeTextFile(remotePath, content).get(timeoutSec, TimeUnit.SECONDS);
        long elapsed = System.currentTimeMillis() - start;
        String auditText = backupPath != null
                ? "WRITE " + remotePath + " [BACKUP: " + backupPath + "]"
                : "WRITE " + remotePath;
        securityGateway.recordAudit(TOOL_NAME, sessionLabel, auditText, "ALLOWED", elapsed);
        String resultMsg = backupPath != null
                ? "Successfully wrote " + content.length() + " chars to " + remotePath
                + " (auto-backup saved at: " + backupPath + ")"
                : "Successfully wrote " + content.length() + " chars to " + remotePath;
        return McpToolCallResult.success(resultMsg);
    }

    private McpToolCallResult handlePatch(SftpService sftp, String remotePath, String patchedContent,
                                          String existingContentForBackup, int replacements,
                                          boolean autoBackup, int timeoutSec, String sessionLabel, long start) throws Exception {
        String backupPath = performAutoBackup(sftp, remotePath, existingContentForBackup, autoBackup, timeoutSec);
        sftp.writeTextFile(remotePath, patchedContent).get(timeoutSec, TimeUnit.SECONDS);
        long elapsed = System.currentTimeMillis() - start;
        String auditText = backupPath != null
                ? "PATCH " + remotePath + " (" + replacements + "x) [BACKUP: " + backupPath + "]"
                : "PATCH " + remotePath + " (" + replacements + "x)";
        securityGateway.recordAudit(TOOL_NAME, sessionLabel, auditText, "ALLOWED", elapsed);

        JsonObject structured = new JsonObject();
        structured.addProperty("remotePath", remotePath);
        structured.addProperty("replacements", replacements);
        structured.addProperty("oldChars", existingContentForBackup.length());
        structured.addProperty("newChars", patchedContent.length());
        if (backupPath != null) {
            structured.addProperty("backupPath", backupPath);
        }
        String msg = "Successfully patched " + remotePath + " (" + replacements + " replacement"
                + (replacements > 1 ? "s" : "") + ")"
                + (backupPath != null ? " [backup: " + backupPath + "]" : "");
        return McpToolCallResult.success(msg, structured);
    }

    private static String performAutoBackup(SftpService sftp, String remotePath, String existingContent,
                                            boolean autoBackup, int timeoutSec) {
        if (!autoBackup || existingContent == null) {
            return null;
        }
        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        String candidateBackup = remotePath + ".bovini.bak." + ts;
        try {
            sftp.writeTextFile(candidateBackup, existingContent)
                    .get(Math.min(timeoutSec, 15), TimeUnit.SECONDS);
            return candidateBackup;
        } catch (Exception e) {
            log.debug("写前自动备份 [{}] 失败（降级继续写入）: {}", candidateBackup, e.getMessage());
            return null;
        }
    }

    private static int countOccurrences(String haystack, String needle) {
        int count = 0;
        int idx = 0;
        while ((idx = haystack.indexOf(needle, idx)) >= 0) {
            count++;
            idx += needle.length();
        }
        return count;
    }

    private static String replaceFirstLiteral(String haystack, String needle, String replacement) {
        int idx = haystack.indexOf(needle);
        if (idx < 0) {
            return haystack;
        }
        return haystack.substring(0, idx) + replacement + haystack.substring(idx + needle.length());
    }

    private static String getStringArg(JsonObject args, String key) {
        if (args == null || !args.has(key) || args.get(key).isJsonNull()) {
            return "";
        }
        return args.get(key).getAsString().trim();
    }
}
