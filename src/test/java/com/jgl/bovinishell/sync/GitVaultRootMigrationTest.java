package com.jgl.bovinishell.sync;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证 Git 仓库根目录重构架构：
 * 1. 默认仓库目录直接对齐 BoviniShell 应用数据根目录 (APP_DATA_DIR)，不再生成嵌套的 git-vault 子目录；
 * 2. 自动检测并迁移旧版本留在子目录的 git-vault/.git 至应用根目录，并递归彻底清理 git-vault 目录；
 * 3. 自动注入与维护 .gitignore 规则，强力防御 .master.key、active_sessions.json、sync-backups 等敏感/运行时文件被 Git 误提交；
 * 4. 远程拉取后直接覆盖应用根目录内的核心 JSON 配置文件。
 */
public class GitVaultRootMigrationTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("验证默认仓库目录对齐 APP_DATA_DIR 且旧版 git-vault 配置自动平滑归一化")
    void testDefaultRepoDirAndObsoletePathNormalization() {
        // 1. 常量默认值校验
        assertEquals(AppConstants.APP_DATA_DIR, AppConstants.DEFAULT_GIT_LOCAL_REPO_DIR,
                "默认本地 Git 仓库路径必须直接对齐 APP_DATA_DIR 根目录，严禁附加 /git-vault");

        CloudSyncConfig cfg = new CloudSyncConfig();
        assertEquals(AppConstants.APP_DATA_DIR, cfg.getGitLocalRepoDir(),
                "新创建的配置默认本地 Git 目录应为 APP_DATA_DIR");

        // 2. 模拟旧版 app_config.json 保存的带 git-vault 的过时路径
        cfg.setGitLocalRepoDir(AppConstants.APP_DATA_DIR + File.separator + "git-vault");
        assertEquals(AppConstants.APP_DATA_DIR, cfg.getGitLocalRepoDir(),
                "当配置为旧版 APP_DATA_DIR/git-vault 时，必须自动平滑归一化重定向至 APP_DATA_DIR");

        cfg.setGitLocalRepoDir("/Users/test/Library/Application Support/BoviniShell/git-vault");
        assertEquals(AppConstants.APP_DATA_DIR, cfg.getGitLocalRepoDir(),
                "macOS 路径下的 git-vault 结尾配置亦应自动归一化至 APP_DATA_DIR");
    }

    @Test
    @DisplayName("验证 ensureRepository 自动无缝迁移旧版 git-vault/.git 并彻底删除 git-vault 文件夹")
    void testEnsureRepositoryMigratesOldGitVaultAndCleansUp() throws Exception {
        GitEnvironmentService gitService = new GitEnvironmentService();
        String gitPath = gitService.detectGitExecutable("");
        if (gitPath.isBlank()) {
            return; // 缺少 Git 环境时安全跳过
        }

        File appDataDir = tempDir.resolve("BoviniShell").toFile();
        assertTrue(appDataDir.mkdirs());

        // 模拟旧版本在 BoviniShell 下建立了 git-vault 子目录，并在内部初始化了 .git 和重复的 JSON
        File oldVault = new File(appDataDir, "git-vault");
        assertTrue(oldVault.mkdirs());
        gitService.ensureRepository(gitPath, oldVault, "", "main");
        File oldGit = new File(oldVault, ".git");
        assertTrue(oldGit.isDirectory(), "旧版 git-vault 内部应成功初始化 .git");

        // 在旧版 git-vault 中写入一些冗余文件
        Files.writeString(new File(oldVault, "sessions.json").toPath(), "[]", StandardCharsets.UTF_8);
        Files.writeString(new File(oldVault, "command_management.json").toPath(), "[]", StandardCharsets.UTF_8);

        // 在 BoviniShell 根目录下创建真实本地配置与主密钥
        Files.writeString(new File(appDataDir, ".master.key").toPath(), "LOCAL-AES-KEY-123456", StandardCharsets.UTF_8);
        Files.writeString(new File(appDataDir, "app_config.json").toPath(), "{\"version\": 1}", StandardCharsets.UTF_8);

        // 调用针对应用根目录 appDataDir 的 ensureRepository
        gitService.ensureRepository(gitPath, appDataDir, "", "main");

        // 验证：
        // 1. .git 已成功移到 BoviniShell 根目录
        File rootGit = new File(appDataDir, ".git");
        assertTrue(rootGit.isDirectory(), ".git 必须已成功迁移至应用根目录 BoviniShell/.git");

        // 2. git-vault 目录已彻底被清理删除
        assertFalse(oldVault.exists(), "旧版的 git-vault 目录及其内部文件必须被彻底递归清理删除");

        // 3. 应用根目录生成了严谨的 .gitignore 文件
        File gitignore = new File(appDataDir, ".gitignore");
        assertTrue(gitignore.isFile(), "应用根目录必须已自动生成 .gitignore 文件");
        String gitignoreContent = Files.readString(gitignore.toPath(), StandardCharsets.UTF_8);
        assertTrue(gitignoreContent.contains(".master.key"), ".gitignore 必须屏蔽 .master.key 本地主密钥");
        assertTrue(gitignoreContent.contains("synced-keys/"), ".gitignore 必须屏蔽 synced-keys/ 明文私钥目录");
        assertTrue(gitignoreContent.contains("*.pem"), ".gitignore 必须屏蔽 *.pem 私钥文件");
        assertTrue(gitignoreContent.contains("*.key"), ".gitignore 必须屏蔽 *.key 密钥文件");
        assertTrue(gitignoreContent.contains("app_config.json"), ".gitignore 必须屏蔽含本机路径与同步游标的 app_config.json");
        assertTrue(gitignoreContent.contains("active_sessions.json"), ".gitignore 必须屏蔽 active_sessions.json");
        assertTrue(gitignoreContent.contains("notifications.json"), ".gitignore 必须屏蔽 notifications.json");
        assertTrue(gitignoreContent.contains("sync-backups/"), ".gitignore 必须屏蔽 sync-backups/ 备份目录");
        assertTrue(gitignoreContent.contains("logs/"), ".gitignore 必须屏蔽 logs/ 目录");
        assertTrue(gitignoreContent.contains(".*.tmp"), ".gitignore 必须屏蔽隐藏原子临时文件 .*.tmp");

        // 4. Git 状态应忽略 .master.key、app_config.json 与 synced-keys/ 下明文私钥，不产生任何泄漏或脏提交风险
        File syncedKeysDir = new File(appDataDir, "synced-keys");
        assertTrue(syncedKeysDir.mkdirs());
        Files.writeString(new File(syncedKeysDir, "id_rsa.pem").toPath(), "PRIVATE_KEY_MOCK");
        Files.writeString(new File(appDataDir, "app_config.json").toPath(), "{\"theme\":\"dark\"}");

        List<GitEnvironmentService.GitFileChange> changes = gitService.getWorkingTreeChanges(gitPath, appDataDir);
        for (GitEnvironmentService.GitFileChange change : changes) {
            assertNotEquals(".master.key", change.relativePath(), ".master.key 绝不能出现在 Git 未跟踪或变更列表中");
            assertNotEquals("app_config.json", change.relativePath(), "app_config.json 绝不能出现在 Git 变更列表中");
            assertFalse(change.relativePath().startsWith("synced-keys/"), "synced-keys/ 下的明文私钥绝不能出现在 Git 变更列表中");
        }
    }

    @Test
    @DisplayName("验证云端同步未配置时安全自愈：自动清理误创的空 .git 与 .gitignore，且有提交或远程仓库时绝对保护")
    void testCleanupUnconfiguredEmptyRepoSafeguards() throws Exception {
        GitEnvironmentService gitService = new GitEnvironmentService();
        String gitPath = gitService.detectGitExecutable("");
        if (gitPath.isBlank()) {
            return;
        }

        File appDataDir = tempDir.resolve("BoviniShellClean").toFile();
        assertTrue(appDataDir.mkdirs());
        Files.writeString(new File(appDataDir, "app_config.json").toPath(), "{}", StandardCharsets.UTF_8);

        // 1. 模拟未配置时被误触初始化了一个空 .git 和 .gitignore
        gitService.ensureRepository(gitPath, appDataDir, "", "main");
        assertTrue(new File(appDataDir, ".git").isDirectory(), "初始化后 .git 应当存在");
        assertTrue(new File(appDataDir, ".gitignore").isFile(), "初始化后 .gitignore 应当存在");

        // 2. 当云端同步未配置时执行自愈清理
        CloudSyncConfig unconfigured = new CloudSyncConfig();
        assertFalse(unconfigured.isConfigured(), "新建配置应为未启用/未配置态");
        gitService.cleanupUnconfiguredEmptyRepo(gitPath, appDataDir, unconfigured);

        // 验证空仓库与标准 .gitignore 已被干净移除，恢复普通应用目录状态
        assertFalse(new File(appDataDir, ".git").exists(), "未配置云同步时，空 .git 必须被彻底清除");
        assertFalse(new File(appDataDir, ".gitignore").exists(), "未配置云同步时，自动生成的标准 .gitignore 必须被清除");
        assertTrue(new File(appDataDir, "app_config.json").exists(), "业务核心 JSON 文件必须完好无损保留");

        // 3. 安全防护测试：若用户仓库已有有效 commit，即使未配置云同步也绝不可被删除
        gitService.ensureRepository(gitPath, appDataDir, "", "main");
        gitService.commitAllWorkingTreeChanges(gitPath, appDataDir, "initial commit", "Tester", "tester@test.com");
        assertTrue(gitService.hasAnyCommits(gitPath, appDataDir));

        gitService.cleanupUnconfiguredEmptyRepo(gitPath, appDataDir, unconfigured);
        assertTrue(new File(appDataDir, ".git").isDirectory(), "已有提交历史的仓库即使未配置云同步也严禁删除");

        // 4. 安全防护测试：若仓库配置了 remote URL，也严禁被删除
        File remoteTestDir = tempDir.resolve("BoviniShellRemote").toFile();
        assertTrue(remoteTestDir.mkdirs());
        gitService.ensureRepository(gitPath, remoteTestDir, "https://github.com/user/my-vault.git", "main");
        gitService.cleanupUnconfiguredEmptyRepo(gitPath, remoteTestDir, unconfigured);
        assertTrue(new File(remoteTestDir, ".git").isDirectory(), "已关联远程仓库 URL 的仓库严禁被删除");
    }
}
