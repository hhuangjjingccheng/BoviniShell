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

    private static String buildSampleEnvelopeJson(long revision, String contentSha) {
        SyncVaultEnvelope env = com.jgl.bovinishell.sync.crypto.SyncVaultCrypto.seal(
                "{\"test\":true}", contentSha, "TestPwd123".toCharArray(), revision, "UnitTest-Device", 10_000
        );
        return new Gson().toJson(env);
    }
}
