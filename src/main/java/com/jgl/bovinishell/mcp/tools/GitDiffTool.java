package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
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

/**
 * MCP 工具：获取 Git 工作区或指定文件的 Unified Diff 差异对比内容 (`bovini_git_diff`)。
 * <p>
 * 支持 HEAD 差异对比、暂存区差异对比与指定文件对比，配备长文本输出截断防爆保护。
 */
@Singleton
public class GitDiffTool implements McpToolHandler {
    private static final Logger log = LoggerFactory.getLogger(GitDiffTool.class);
    public static final String TOOL_NAME = "bovini_git_diff";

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

        List<String> cmdArgs = new ArrayList<>();
        cmdArgs.add("diff");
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

    private File resolveRepoDir(JsonObject arguments) {
        if (arguments != null && arguments.has("repoPath") && !arguments.get("repoPath").isJsonNull()) {
            String path = arguments.get("repoPath").getAsString().trim();
            if (!path.isEmpty()) {
                return new File(path);
            }
        }
        try {
            AppConfig appConfig = configRepository != null ? configRepository.loadConfig() : null;
            if (appConfig == null) {
                ConfigRepository repo = AppContext.getService(ConfigRepository.class);
                if (repo != null) {
                    appConfig = repo.loadConfig();
                }
            }
            CloudSyncConfig syncCfg = appConfig != null ? appConfig.getCloudSync() : null;
            String custom = syncCfg != null ? syncCfg.getGitLocalRepoDir() : "";
            File dir = new File((custom != null && !custom.isBlank()) ? custom : AppConstants.DEFAULT_GIT_LOCAL_REPO_DIR);
            if (dir.exists()) {
                return dir;
            }
        } catch (Throwable t) {
            log.trace("解析默认 Git 仓库目录异常: {}", t.getMessage());
        }
        return new File(".");
    }
}
