package com.jgl.bovinishell.sync.provider;

import com.google.gson.Gson;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.sync.model.SyncVaultEnvelope;
import com.jgl.bovinishell.sync.provider.impl.GitNativeSyncProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 本机原生 Git 引擎存储提供者 (GitNativeSyncProvider) 核心链路单元测试。
 */
public class GitNativeSyncProviderTest {

    @TempDir
    Path tempDir;

    private final GitEnvironmentService gitEnvironmentService = new GitEnvironmentService();
    private final GitNativeSyncProvider provider = new GitNativeSyncProvider(gitEnvironmentService);

    @Test
    @DisplayName("测试支持类型验证：仅声明支持 GIT_NATIVE 类型")
    void testSupportedTypes() {
        assertTrue(provider.getSupportedTypes().contains(CloudSyncProviderType.GIT_NATIVE));
        assertEquals(1, provider.getSupportedTypes().size());
    }

    @Test
    @DisplayName("测试原生 Git 存储后端本地提交与拉取闭环（自定义 Author 与 Commit Message）")
    void testNativeGitUploadAndFetchLifecycle() {
        String gitPath = gitEnvironmentService.detectGitExecutable(null);
        if (gitPath.isBlank()) {
            return; // 无本地 Git 时跳过端到端测试
        }

        File repoDir = tempDir.resolve("vault-workspace").toFile();
        CloudSyncConfig cfg = new CloudSyncConfig();
        cfg.setProviderTypeEnum(CloudSyncProviderType.GIT_NATIVE);
        cfg.setGitExecutablePath(gitPath);
        cfg.setGitLocalRepoDir(repoDir.getAbsolutePath());
        cfg.setGitAuthorName("Test Architect");
        cfg.setGitAuthorEmail("architect@bovinishell.org");
        cfg.setGitCommitMessageTemplate("chore(sync): test rev #{rev} on {deviceName}");
        cfg.setDeviceName("MacBook-Architect");

        // 连通性测试
        provider.testConnection(cfg);

        // 初始状态下拉取为空
        assertTrue(provider.fetchRemoteVault(cfg).isEmpty());

        // 1. 上传版本 #1
        String vaultJson1 = buildSampleEnvelopeJson(1L, "sha-local-1");
        cfg.setPendingCommitMessage("feat(sync): initial vault commit by architect");
        CloudSyncProvider.RemoteUploadResult up1 = provider.uploadRemoteVault(cfg, vaultJson1, "");

        assertNotNull(up1.versionToken());
        assertFalse(up1.versionToken().isBlank());
        assertEquals(repoDir.getAbsolutePath(), up1.resolvedLocationId());

        // 2. 从本地仓库检出读取版本 #1
        Optional<CloudSyncProvider.RemoteVaultRecord> fetched1 = provider.fetchRemoteVault(cfg);
        assertTrue(fetched1.isPresent());
        assertEquals(1L, fetched1.get().envelope().getRevision());
        assertEquals(up1.versionToken(), fetched1.get().versionToken());

        // 3. 再次增量上传版本 #2（使用模板消息）
        String vaultJson2 = buildSampleEnvelopeJson(2L, "sha-local-2");
        CloudSyncProvider.RemoteUploadResult up2 = provider.uploadRemoteVault(cfg, vaultJson2, up1.versionToken());

        assertNotNull(up2.versionToken());
        assertNotEquals(up1.versionToken(), up2.versionToken(), "新提交必须生成新的 Commit SHA");

        Optional<CloudSyncProvider.RemoteVaultRecord> fetched2 = provider.fetchRemoteVault(cfg);
        assertTrue(fetched2.isPresent());
        assertEquals(2L, fetched2.get().envelope().getRevision());
        assertEquals(up2.versionToken(), fetched2.get().versionToken());

        // 4. 仅本地提交测试
        String vaultJson3 = buildSampleEnvelopeJson(3L, "sha-local-3");
        CloudSyncProvider.RemoteUploadResult up3 = provider.commitLocally(cfg, vaultJson3);
        assertNotNull(up3.versionToken());
        Optional<CloudSyncProvider.RemoteVaultRecord> fetched3 = provider.fetchRemoteVault(cfg);
        assertTrue(fetched3.isPresent());
        assertEquals(3L, fetched3.get().envelope().getRevision());
    }

    @Test
    @DisplayName("测试本地未提交空分支目录已有未跟踪配置文件时，fetchRemoteVault 无损对齐远端分支且不报 untracked 覆盖错误")
    void testFetchRemoteVaultOnUnbornRepoWithUntrackedLocalFiles() throws Exception {
        String gitPath = gitEnvironmentService.detectGitExecutable(null);
        if (gitPath.isBlank()) {
            return;
        }

        // 1. 创建远端 bare 仓库并推送一条包含 .gitignore、sessions.json、bovinishell-vault.json 的初始提交
        File bareRemote = tempDir.resolve("remote.git").toFile();
        assertTrue(bareRemote.mkdirs());
        assertTrue(gitEnvironmentService.execGit(gitPath, bareRemote, java.util.List.of("init", "--bare", "-b", "main"), 5).isSuccess());

        File seedDir = tempDir.resolve("seed-client").toFile();
        assertTrue(seedDir.mkdirs());
        gitEnvironmentService.ensureRepository(gitPath, seedDir, bareRemote.getAbsolutePath(), "main");
        java.nio.file.Files.writeString(seedDir.toPath().resolve(".gitignore"), "*.log\n");
        java.nio.file.Files.writeString(seedDir.toPath().resolve("sessions.json"), "{\"remote\":true}");
        java.nio.file.Files.writeString(seedDir.toPath().resolve(AppConstants.CLOUD_SYNC_VAULT_FILENAME),
                buildSampleEnvelopeJson(5L, "sha-remote-5"));
        GitEnvironmentService.GitExecResult addRes = gitEnvironmentService.execGit(
                gitPath, seedDir, java.util.List.of("add", "-f", ".gitignore", "sessions.json", AppConstants.CLOUD_SYNC_VAULT_FILENAME), 5);
        assertTrue(addRes.isSuccess(), "git add failed: " + addRes.getMergedOutput());
        GitEnvironmentService.GitExecResult commitRes = gitEnvironmentService.execGit(gitPath, seedDir,
                java.util.List.of("-c", "user.name=Seed", "-c", "user.email=seed@example.com", "commit", "-m", "init remote"), 5);
        assertTrue(commitRes.isSuccess(), "git commit failed: " + commitRes.getMergedOutput());
        assertTrue(gitEnvironmentService.push(gitPath, seedDir, "main").isSuccess());

        // 2. 创建全新的本地工作区（尚未 git init / 无本地提交），但磁盘上已存在未跟踪的本地配置文件
        File freshLocalDir = tempDir.resolve("fresh-local-appdata").toFile();
        assertTrue(freshLocalDir.mkdirs());
        String localCustomSessions = "{\"localCustom\":true,\"host\":\"10.0.0.88\"}";
        java.nio.file.Files.writeString(freshLocalDir.toPath().resolve(".gitignore"), "*.log\n");
        java.nio.file.Files.writeString(freshLocalDir.toPath().resolve("sessions.json"), localCustomSessions);

        CloudSyncConfig cfg = new CloudSyncConfig();
        cfg.setProviderTypeEnum(CloudSyncProviderType.GIT_NATIVE);
        cfg.setGitExecutablePath(gitPath);
        cfg.setGitLocalRepoDir(freshLocalDir.getAbsolutePath());
        cfg.setGitRemoteUrl(bareRemote.getAbsolutePath());
        cfg.setRepoBranch("main");

        // 3. 调用 fetchRemoteVault：不应抛出 "untracked working tree files would be overwritten" 异常
        Optional<CloudSyncProvider.RemoteVaultRecord> remoteOpt = assertDoesNotThrow(() -> provider.fetchRemoteVault(cfg));
        assertTrue(remoteOpt.isPresent(), "应能读取到远端分支中的加密保险箱版本");
        assertEquals(5L, remoteOpt.get().envelope().getRevision());

        // 4. 验证本地磁盘的自定义 sessions.json 100% 完好保留，未被远端强行覆盖
        assertEquals(localCustomSessions, java.nio.file.Files.readString(freshLocalDir.toPath().resolve("sessions.json")),
                "无损对齐远端分支时绝不可覆盖用户本地磁盘上现有的配置文件");
        assertTrue(gitEnvironmentService.hasAnyCommits(gitPath, freshLocalDir),
                "本地分支应已成功关联远端提交历史（不再处于 unborn 状态）");

        // 5. 验证通用 Git 仓库「拉取...」按钮对应的 fetchRepoMetadata 能自动探测远端默认分支
        com.jgl.bovinishell.sync.model.RepoMetadata meta = provider.fetchRepoMetadata(cfg);
        assertNotNull(meta);
        assertEquals("main", meta.defaultBranch(), "fetchRepoMetadata 应通过 ls-remote --symref 准确探测远端默认分支");
    }

    private static String buildSampleEnvelopeJson(long revision, String contentSha) {
        SyncVaultEnvelope env = com.jgl.bovinishell.sync.crypto.SyncVaultCrypto.seal(
                "{\"test\":true}", contentSha, "TestPwd123".toCharArray(), revision, "UnitTest-Device", 10_000
        );
        return new Gson().toJson(env);
    }
}
