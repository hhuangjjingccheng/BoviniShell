package com.jgl.bovinishell.sync.provider.impl;

import com.google.gson.Gson;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.sync.model.RepoMetadata;
import com.jgl.bovinishell.sync.model.SyncVaultEnvelope;
import com.jgl.bovinishell.sync.provider.CloudSyncProvider;
import com.jgl.bovinishell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * 基于本机原生 Git 命令行工具的云端同步存储后端实现 (GitNativeSyncProvider)。
 * <p>
 * 核心架构优势（参考 IntelliJ IDEA Git 模块设计）：
 * 1. **原生环境复用**：直接探测并复用用户本机已安装的 Git CLI，零外部臃肿依赖；
 * 2. **全协议覆盖**：完美支持 SSH 密钥认证（{@code git@github.com:...}、GitLab、自建 Gitea 等）与凭据助手，告别繁琐的 Token 申请；
 * 3. **完整版本追溯**：本地检出目录拥有完整的 Git 历史链，每次推送与智能同步均生成规范的原子 Git 提交；
 * 4. **双模支持**：支持纯本地 Git 保险箱快照管理或绑定远程 Origin 自动双向 Push/Pull。
 */
@Singleton
public class GitNativeSyncProvider implements CloudSyncProvider {
    private static final Logger log = LoggerFactory.getLogger(GitNativeSyncProvider.class);

    private final GitEnvironmentService gitEnvironmentService;
    private final Gson gson = new Gson();

    @Inject
    public GitNativeSyncProvider(GitEnvironmentService gitEnvironmentService) {
        this.gitEnvironmentService = gitEnvironmentService;
    }

    @Override
    public Set<CloudSyncProviderType> getSupportedTypes() {
        return EnumSet.of(CloudSyncProviderType.GIT_NATIVE);
    }

    @Override
    public void testConnection(CloudSyncConfig config) {
        String gitPath = requireGitPath(config);
        GitEnvironmentService.GitTestResult testResult = gitEnvironmentService.testGit(gitPath);
        if (!testResult.available()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_GIT_NOT_FOUND) + "\n" + testResult.errorMessage());
        }

        String remoteUrl = config.getGitRemoteUrl();
        if (remoteUrl != null && !remoteUrl.isBlank()) {
            gitEnvironmentService.testRemoteConnection(gitPath, remoteUrl);
        } else {
            // 未填远程地址时，检查并确保本地工作区目录具备可写权限
            File localDir = resolveLocalRepoDir(config);
            if (!localDir.exists() && !localDir.mkdirs()) {
                throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                        "无法创建本地 Git 工作区目录: " + localDir.getAbsolutePath());
            }
        }
    }

    /**
     * 通过本机原生 {@code git ls-remote --symref} 探测通用 Git 远程仓库的默认分支与路径元信息。
     */
    public RepoMetadata fetchRepoMetadata(CloudSyncConfig config) {
        if (config == null) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR, "云同步配置不能为空");
        }
        String remoteUrl = config.getRawGitRemoteUrl();
        if (remoteUrl.isBlank()) {
            remoteUrl = config.getEffectiveGitRemoteUrl();
        }
        if (remoteUrl.isBlank()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR, "请先填写仓库远端地址");
        }
        String gitPath = requireGitPath(config);
        String defaultBranch = gitEnvironmentService.detectRemoteDefaultBranch(gitPath, remoteUrl);
        String[] ownerRepo = CloudSyncConfig.parseOwnerAndRepo(remoteUrl);
        String owner = !ownerRepo[0].isBlank() ? ownerRepo[0] : config.getRepoOwner();
        String repo = !ownerRepo[1].isBlank() ? ownerRepo[1] : config.getRepoName();
        return new RepoMetadata(owner, repo, defaultBranch, remoteUrl, true, "");
    }

    @Override
    public Optional<RemoteVaultRecord> fetchRemoteVault(CloudSyncConfig config) {
        String gitPath = requireGitPath(config);
        File localDir = resolveLocalRepoDir(config);
        String branch = resolveBranch(config);
        String remoteUrl = config.getGitRemoteUrl();

        gitEnvironmentService.ensureRepository(gitPath, localDir, remoteUrl, branch);

        if (remoteUrl != null && !remoteUrl.isBlank()) {
            if (gitEnvironmentService.isRebaseInProgress(localDir)) {
                log.warn("检测到本地 Git 仓库处于历史未竟的 rebase 冲突中，自动执行 git rebase --abort 复原...");
                gitEnvironmentService.abortRebase(gitPath, localDir);
            }
            GitEnvironmentService.GitExecResult pullRes = gitEnvironmentService.pullRebase(gitPath, localDir, branch);
            if (!pullRes.isSuccess()) {
                handlePullRebaseFailure(gitPath, localDir, pullRes);
            }
        }

        File vaultFile = new File(localDir, AppConstants.CLOUD_SYNC_VAULT_FILENAME);
        try {
            String rawJson = "";
            if (vaultFile.exists() && vaultFile.isFile()) {
                rawJson = Files.readString(vaultFile.toPath(), StandardCharsets.UTF_8);
            } else if (remoteUrl != null && !remoteUrl.isBlank()) {
                // 当 unborn 本地仓库通过 reset --mixed 无损对齐远端分支时，工作区尚未落盘 vault 文件，直接从远端分支对象读取
                rawJson = gitEnvironmentService.getFileContentAtRevision(
                        gitPath, localDir, "origin/" + branch, vaultFile.getName());
            }
            if (rawJson == null || rawJson.isBlank()) {
                return Optional.empty();
            }
            SyncVaultEnvelope envelope = gson.fromJson(rawJson, SyncVaultEnvelope.class);
            if (envelope == null || envelope.getPayload() == null) {
                return Optional.empty();
            }
            String commitSha = gitEnvironmentService.getLastCommitSha(gitPath, localDir, vaultFile.getName());
            return Optional.of(new RemoteVaultRecord(envelope, rawJson, commitSha, localDir.getAbsolutePath()));
        } catch (Exception e) {
            log.error("Failed to read vault file from local git directory {}: {}", localDir, e.getMessage());
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    "读取本地 Git 仓库保险箱异常: " + e.getMessage(), e);
        }
    }

    @Override
    public RemoteUploadResult uploadRemoteVault(CloudSyncConfig config, String envelopeJson, String expectedVersionToken) {
        return doCommitAndOptionalPush(config, envelopeJson, true);
    }

    /**
     * 仅将保险箱提交至本地 Git 仓库（不执行 push origin，专供离线模式或纯本地版本控制使用）。
     *
     * @param config       云同步配置
     * @param envelopeJson 加密保险箱 JSON
     * @return 上传/提交结果记录
     */
    public RemoteUploadResult commitLocally(CloudSyncConfig config, String envelopeJson) {
        return doCommitAndOptionalPush(config, envelopeJson, false);
    }

    private RemoteUploadResult doCommitAndOptionalPush(CloudSyncConfig config, String envelopeJson, boolean pushToRemote) {
        String gitPath = requireGitPath(config);
        File localDir = resolveLocalRepoDir(config);
        String branch = resolveBranch(config);
        String remoteUrl = config.getGitRemoteUrl();

        gitEnvironmentService.ensureRepository(gitPath, localDir, remoteUrl, branch);

        if (pushToRemote && remoteUrl != null && !remoteUrl.isBlank()) {
            if (gitEnvironmentService.isRebaseInProgress(localDir)) {
                log.warn("检测到本地 Git 仓库处于历史未竟的 rebase 冲突中，自动执行 git rebase --abort 复原...");
                gitEnvironmentService.abortRebase(gitPath, localDir);
            }
            GitEnvironmentService.GitExecResult pullRes = gitEnvironmentService.pullRebase(gitPath, localDir, branch);
            if (!pullRes.isSuccess()) {
                handlePullRebaseFailure(gitPath, localDir, pullRes);
            }
        }

        File vaultFile = new File(localDir, AppConstants.CLOUD_SYNC_VAULT_FILENAME);
        try {
            Path tmpFile = localDir.toPath().resolve(".vault.tmp");
            Files.writeString(tmpFile, envelopeJson, StandardCharsets.UTF_8);
            Files.move(tmpFile, vaultFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    "写入保险箱至本地 Git 工作区失败: " + e.getMessage(), e);
        }

        SyncVaultEnvelope envelope = gson.fromJson(envelopeJson, SyncVaultEnvelope.class);
        long rev = envelope != null ? envelope.getRevision() : 1L;
        String commitMsg = config.resolveCommitMessage(rev);

        String authorName = config.getGitAuthorName();
        String authorEmail = config.getGitAuthorEmail();
        if (authorName.isBlank() || authorEmail.isBlank()) {
            GitEnvironmentService.GitTestResult testResult = gitEnvironmentService.testGit(gitPath);
            if (authorName.isBlank()) authorName = testResult.userName();
            if (authorEmail.isBlank()) authorEmail = testResult.userEmail();
        }

        String commitSha = gitEnvironmentService.addAndCommit(
                gitPath, localDir, vaultFile.getName(), commitMsg, authorName, authorEmail);

        if (pushToRemote && remoteUrl != null && !remoteUrl.isBlank()) {
            GitEnvironmentService.GitExecResult pushRes = gitEnvironmentService.push(gitPath, localDir, branch);
            if (!pushRes.isSuccess()) {
                throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                        "推送至 Git 远程仓库失败: " + pushRes.getMergedOutput());
            }
        }

        return new RemoteUploadResult(commitSha, localDir.getAbsolutePath());
    }

    private void handlePullRebaseFailure(String gitPath, File localDir, GitEnvironmentService.GitExecResult pullRes) {
        String output = pullRes.getMergedOutput();
        log.warn("Git pull --rebase 在本地仓库 [{}] 执行未成功 (exitCode={}): {}", localDir, pullRes.exitCode(), output);
        // 如果是全新远端仓库或空分支尚不存在，允许继续以便首次推送
        if (output.contains("couldn't find remote ref") || output.contains("Couldn't find remote ref")
                || output.contains("does not appear to be a git repository")
                || output.contains("no such ref was fetched")) {
            log.info("远端分支可能尚未初始化，跳过 pull --rebase 阻断，允许首次推送");
            return;
        }
        // 如果产生了 rebase 冲突或挂起，立即自动执行 abort，清除冲突标记与 .git/rebase-* 目录
        if (gitEnvironmentService.isRebaseInProgress(localDir) || output.toLowerCase().contains("conflict") || output.toLowerCase().contains("rebase")) {
            log.warn("检测到 Git 变基发生冲突，自动执行 git rebase --abort 以解锁本地仓库避免长期死锁...");
            GitEnvironmentService.GitExecResult abortRes = gitEnvironmentService.abortRebase(gitPath, localDir);
            log.info("自动 rebase --abort 执行完成: exitCode={}", abortRes.exitCode());
        }
        throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                "Git 远程变基同步失败（已自动中止变基并复原工作区，防止仓库死锁）: " + output);
    }

    private String requireGitPath(CloudSyncConfig config) {
        String detected = gitEnvironmentService.detectGitExecutable(
                config != null ? config.getGitExecutablePath() : "");
        if (detected.isEmpty()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_GIT_NOT_FOUND));
        }
        return detected;
    }

    private static File resolveLocalRepoDir(CloudSyncConfig config) {
        String path = (config != null && !config.getGitLocalRepoDir().isBlank())
                ? config.getGitLocalRepoDir()
                : AppConstants.DEFAULT_GIT_LOCAL_REPO_DIR;
        return new File(path);
    }

    private static String resolveBranch(CloudSyncConfig config) {
        return (config != null && !config.getRepoBranch().isBlank())
                ? config.getRepoBranch()
                : AppConstants.DEFAULT_CLOUD_SYNC_BRANCH;
    }
}
