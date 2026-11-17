package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonArray;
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
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitBranchInfo;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitFileChange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.List;

/**
 * MCP 工具：查询指定或默认 Git 仓库的工作区状态、当前分支与未提交变更文件列表 (`bovini_git_status`)。
 * <p>
 * 为外部 AI 客户端（Cursor、Claude Desktop、Antigravity）提供专业的工作区感知能力。
 */
@Singleton
public class GitStatusTool implements McpToolHandler {
    private static final Logger log = LoggerFactory.getLogger(GitStatusTool.class);
    public static final String TOOL_NAME = "bovini_git_status";

    private final GitEnvironmentService gitEnvironmentService;
    private final McpSecurityGateway securityGateway;
    private final ConfigRepository configRepository;

    @Inject
    public GitStatusTool(GitEnvironmentService gitEnvironmentService,
                         McpSecurityGateway securityGateway,
                         ConfigRepository configRepository) {
        this.gitEnvironmentService = gitEnvironmentService;
        this.securityGateway = securityGateway;
        this.configRepository = configRepository;
    }

    public GitStatusTool(GitEnvironmentService gitEnvironmentService, McpSecurityGateway securityGateway) {
        this(gitEnvironmentService, securityGateway, null);
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "Query Git repository status, active branch, clean/dirty state, and uncommitted or staged files in BoviniShell workspace or local repository.",
                SchemaBuilder.object()
                        .addString("repoPath", "Absolute path to the Git repository. If omitted, uses BoviniShell workspace repository.", false)
                        .addBoolean("detail", "Whether to return full list of changed files (default: true).", false)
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

        boolean detail = !arguments.has("detail") || arguments.get("detail").getAsBoolean();

        try {
            GitBranchInfo branchInfo = gitEnvironmentService.getBranchesAndTags(gitPath, repoDir);
            List<GitFileChange> changes = gitEnvironmentService.getWorkingTreeChanges(gitPath, repoDir);

            JsonObject result = new JsonObject();
            result.addProperty("repoPath", repoDir.getAbsolutePath());
            result.addProperty("currentBranch", branchInfo != null ? branchInfo.currentBranch() : "unknown");
            result.addProperty("isClean", changes.isEmpty());
            result.addProperty("totalChangedFiles", changes.size());

            if (branchInfo != null) {
                JsonArray localBranches = new JsonArray();
                for (String b : branchInfo.localBranches()) {
                    localBranches.add(b);
                }
                result.add("localBranches", localBranches);

                JsonArray remoteBranches = new JsonArray();
                for (String rb : branchInfo.remoteBranches()) {
                    remoteBranches.add(rb);
                }
                result.add("remoteBranches", remoteBranches);

                JsonArray tags = new JsonArray();
                for (String t : branchInfo.tags()) {
                    tags.add(t);
                }
                result.add("tags", tags);
            }

            if (detail) {
                JsonArray filesArray = new JsonArray();
                for (GitFileChange fc : changes) {
                    JsonObject fJson = new JsonObject();
                    fJson.addProperty("path", fc.relativePath());
                    fJson.addProperty("status", fc.status() != null ? fc.status().name() : "UNKNOWN");
                    fJson.addProperty("statusCode", fc.status() != null ? fc.status().getCode() : "?");
                    filesArray.add(fJson);
                }
                result.add("changedFiles", filesArray);
            }

            long duration = System.currentTimeMillis() - start;
            securityGateway.recordAudit(TOOL_NAME, "local-git", "Status " + repoDir.getName() + " (" + changes.size() + " changes)", "ALLOWED", duration);
            return McpToolCallResult.success(JsonRpcMessage.gson().toJson(result));
        } catch (Exception e) {
            log.error("Failed to execute bovini_git_status on {}: {}", repoDir.getAbsolutePath(), e.getMessage(), e);
            securityGateway.recordAudit(TOOL_NAME, "local-git", "Status " + repoDir.getName(), "ERROR", System.currentTimeMillis() - start);
            return McpToolCallResult.error("Git status failed: " + e.getMessage());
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
