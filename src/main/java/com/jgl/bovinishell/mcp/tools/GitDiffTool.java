package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.core.McpToolKind;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitExecResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * MCP 工具：获取 Git 工作区或指定文件的 Unified Diff 差异对比内容 (`bovini_git_diff`)。
 * <p>
 * 支持 HEAD 差异对比、暂存区差异对比与指定文件对比，配备长文本输出截断防爆保护。
 */
@Singleton
public class GitDiffTool implements McpToolHandler {
    private static final Logger log = LoggerFactory.getLogger(GitDiffTool.class);
    public static final String TOOL_NAME = "bovini_git_diff";
    private static final int MAX_REVISION_LENGTH = 256;
    private static final Pattern SAFE_GIT_REVISION_PATTERN = Pattern.compile(
            "^[A-Za-z0-9._/~^@{}][A-Za-z0-9._/~^@{}:-]*$"
    );

    private final GitEnvironmentService gitEnvironmentService;
    private final McpSecurityGateway securityGateway;
    private final ConfigRepository configRepository;

    @Inject
    public GitDiffTool(GitEnvironmentService gitEnvironmentService,
                       McpSecurityGateway securityGateway,
                       ConfigRepository configRepository) {
        this.gitEnvironmentService = gitEnvironmentService;
        this.securityGateway = securityGateway;
        this.configRepository = configRepository;
    }

    public GitDiffTool(GitEnvironmentService gitEnvironmentService, McpSecurityGateway securityGateway) {
        this(gitEnvironmentService, securityGateway, null);
    }

    @Override
    public McpToolKind getToolKind() {
        return McpToolKind.READ;
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "Get unified diff of working tree changes or compare specific file against HEAD or commit revision in BoviniShell workspace or local repository.",
                SchemaBuilder.object()
                        .addString("repoPath", "Absolute path to the Git repository. If omitted, uses BoviniShell workspace repository.", false)
                        .addString("filePath", "Specific file relative path to compare. If omitted, diffs entire repository.", false)
                        .addBoolean("staged", "Whether to view staged changes (--cached). Default is false (working tree vs HEAD).", false)
                        .addString("revision", "Base revision or commit hash to compare against (e.g., HEAD, HEAD~1). Default is HEAD.", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        File repoDir = resolveRepoDir(arguments);
        if (repoDir == null || !repoDir.exists() || !repoDir.isDirectory()) {
            return McpToolCallResult.error("Target repository directory does not exist: " + (repoDir != null ? repoDir.getAbsolutePath() : "null"));
        }

        String gitPath = gitEnvironmentService.detectGitExecutable(null);
        if (gitPath == null) {
            return McpToolCallResult.error("Git executable not found on host system.");
        }

        File dotGit = new File(repoDir, ".git");
        if (!dotGit.exists()) {
            return McpToolCallResult.error("Not a Git repository (missing .git directory): " + repoDir.getAbsolutePath());
        }

        String filePath = arguments.has("filePath") && !arguments.get("filePath").isJsonNull()
                ? arguments.get("filePath").getAsString().trim() : null;
        boolean staged = arguments.has("staged") && !arguments.get("staged").isJsonNull()
                && arguments.get("staged").getAsBoolean();
        String revision = arguments.has("revision") && !arguments.get("revision").isJsonNull()
                ? arguments.get("revision").getAsString().trim() : null;

        if (revision != null && !revision.isBlank() && !isSafeGitRevision(revision)) {
            securityGateway.recordAudit(TOOL_NAME, "local-git", "[INJECTION_GUARD] Rejected revision: " + revision,
                    "BLOCKED", System.currentTimeMillis() - start);
            return McpToolCallResult.error(
                    "Invalid 'revision' parameter: git option flags (leading '-') or unsafe characters are forbidden.");
        }
        if (filePath != null && !filePath.isEmpty() && !isSafeRelativeFilePath(filePath)) {
            securityGateway.recordAudit(TOOL_NAME, "local-git", "[PATH_GUARD] Rejected filePath: " + filePath,
                    "BLOCKED", System.currentTimeMillis() - start);
            return McpToolCallResult.error(
                    "Invalid 'filePath' parameter: path traversal ('..') or NUL characters are forbidden.");
        }

        List<String> cmdArgs = new ArrayList<>();
        cmdArgs.add("diff");
        cmdArgs.add("--no-ext-diff");
        cmdArgs.add("--no-textconv");
        if (staged) {
            cmdArgs.add("--cached");
        }
        if (revision != null && !revision.isBlank() && !"HEAD".equalsIgnoreCase(revision)) {
            cmdArgs.add(revision);
        }
        if (filePath != null && !filePath.isEmpty()) {
            cmdArgs.add("--");
            cmdArgs.add(filePath);
        }

        try {
            GitExecResult execResult = gitEnvironmentService.execGit(gitPath, repoDir, cmdArgs, 15);
            if (!execResult.isSuccess()) {
                String err = execResult.stderr() != null && !execResult.stderr().isBlank()
                        ? execResult.stderr() : execResult.stdout();
                securityGateway.recordAudit(TOOL_NAME, "local-git", "Diff failed on " + repoDir.getName(), "ERROR", System.currentTimeMillis() - start);
                return McpToolCallResult.error("git diff failed (code " + execResult.exitCode() + "): " + err);
            }

            String rawDiff = execResult.stdout() != null ? execResult.stdout() : "";
            int linesAdded = 0;
            int linesDeleted = 0;
            for (String line : rawDiff.split("\\r?\\n")) {
                if (line.startsWith("+") && !line.startsWith("+++")) {
                    linesAdded++;
                } else if (line.startsWith("-") && !line.startsWith("---")) {
                    linesDeleted++;
                }
            }

            String truncatedDiff = securityGateway.truncateOutput(rawDiff);

            JsonObject result = new JsonObject();
            result.addProperty("repoPath", repoDir.getAbsolutePath());
            if (filePath != null) {
                result.addProperty("filePath", filePath);
            }
            result.addProperty("staged", staged);
            result.addProperty("revision", revision != null ? revision : "HEAD");
            result.addProperty("linesAdded", linesAdded);
            result.addProperty("linesDeleted", linesDeleted);
            result.addProperty("diff", truncatedDiff);

            long duration = System.currentTimeMillis() - start;
            String summary = "Diff " + (filePath != null ? filePath : repoDir.getName()) + " (+" + linesAdded + " / -" + linesDeleted + ")";
            securityGateway.recordAudit(TOOL_NAME, "local-git", summary, "ALLOWED", duration);

            return McpToolCallResult.success(JsonRpcMessage.gson().toJson(result));
        } catch (Exception e) {
            log.error("Failed to execute bovini_git_diff on {}: {}", repoDir.getAbsolutePath(), e.getMessage(), e);
            securityGateway.recordAudit(TOOL_NAME, "local-git", "Diff error on " + repoDir.getName(), "ERROR", System.currentTimeMillis() - start);
            return McpToolCallResult.error("Git diff failed: " + e.getMessage());
        }
    }

    /**
     * 严格校验 Git revision 参数，防止通过 {@code --output=...}、{@code --ext-diff} 等前导短横线标志注入任意参数。
     *
     * @param revision 待校验的分支、Tag 或提交范围字符串
     * @return 若安全合法返回 true
     */
    public static boolean isSafeGitRevision(String revision) {
        if (revision == null || revision.isBlank() || revision.length() > MAX_REVISION_LENGTH) {
            return false;
        }
        if (revision.startsWith("-") || revision.indexOf('\0') >= 0) {
            return false;
        }
        return SAFE_GIT_REVISION_PATTERN.matcher(revision).matches();
    }

    private static boolean isSafeRelativeFilePath(String filePath) {
        if (filePath.indexOf('\0') >= 0) {
            return false;
        }
        String normalized = filePath.replace('\\', '/');
        if (normalized.startsWith("/")) {
            return false;
        }
        for (String segment : normalized.split("/")) {
            if ("..".equals(segment)) {
                return false;
            }
        }
        return true;
    }

    private File resolveRepoDir(JsonObject arguments) {
        String explicitPath = (arguments != null && arguments.has("repoPath") && !arguments.get("repoPath").isJsonNull())
                ? arguments.get("repoPath").getAsString()
                : null;
        return gitEnvironmentService.resolveWorkspaceRepoDir(explicitPath, configRepository);
    }
}
