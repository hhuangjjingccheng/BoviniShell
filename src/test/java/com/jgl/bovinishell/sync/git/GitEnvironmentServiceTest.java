package com.jgl.bovinishell.sync.git;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 本机 Git 环境检测与命令执行单元测试（参考 IDEA Git 架构测试用例）。
 */
public class GitEnvironmentServiceTest {

    @TempDir
    Path tempDir;

    private final GitEnvironmentService gitService = new GitEnvironmentService();

    @Test
    @DisplayName("测试自动探测本机 Git 可执行文件：若系统已安装 Git，则应探测到有效绝对路径")
    void testDetectGitExecutable() {
        String detected = gitService.detectGitExecutable(null);
        assertNotNull(detected);
        if (!detected.isBlank()) {
            File gitFile = new File(detected);
            assertTrue(gitFile.exists(), "探测到的 Git 路径必须存在");
            assertTrue(gitFile.canExecute(), "探测到的 Git 路径必须具备可执行权限");
        }
    }

    @Test
    @DisplayName("测试 Git 探活与版本解析（对应 IDEA 的「Test」测试按钮）")
    void testTestGitLive() {
        String detected = gitService.detectGitExecutable(null);
        if (detected.isBlank()) {
            // 系统未安装 Git 时返回不可用状态与错误说明
            GitEnvironmentService.GitTestResult failedResult = gitService.testGit("/non/existent/git/binary");
            assertFalse(failedResult.available());
            assertNotNull(failedResult.errorMessage());
            return;
        }

        GitEnvironmentService.GitTestResult res = gitService.testGit(detected);
        assertTrue(res.available(), "已安装 Git 的机器探活必须返回 available=true");
        assertNotNull(res.version(), "Git 版本号不应为空");
        assertFalse(res.version().isBlank(), "Git 版本号必须被成功解析");
        assertTrue(res.executablePath().equalsIgnoreCase(detected) || new File(res.executablePath()).equals(new File(detected)));

        String summary = res.getFormattedSummary();
        assertNotNull(summary);
        assertTrue(summary.contains(res.version()) || summary.contains("Git"));
    }

    @Test
    @DisplayName("测试非法 Git 路径校验防御机制")
    void testTestGitWithInvalidPath() {
        GitEnvironmentService.GitTestResult res = gitService.testGit("/path/does/not/exist/git-fake-binary");
        assertFalse(res.available());
        assertFalse(res.getFormattedSummary().isBlank());
    }

    @Test
    @DisplayName("测试本地 Git 仓库生命周期：init、ensureRepository、addAndCommit 与 getLastCommitSha")
    void testLocalGitRepositoryLifecycle() {
        String gitPath = gitService.detectGitExecutable(null);
        if (gitPath.isBlank()) {
            return; // 无 Git 环境跳过 CLI 细粒度操作
        }

        File repoDir = tempDir.resolve("test-git-repo").toFile();
        gitService.ensureRepository(gitPath, repoDir, null, "main");

        File gitDir = new File(repoDir, ".git");
        assertTrue(gitDir.exists() && gitDir.isDirectory(), ".git 目录必须初始化成功");

        // 写入测试文件并提交
        File testFile = new File(repoDir, "bovinishell-vault.json");
        try {
            java.nio.file.Files.writeString(testFile.toPath(), "{\"revision\":1,\"cipher\":\"AES\"}");
        } catch (Exception e) {
            fail(e);
        }

        String commitSha1 = gitService.addAndCommit(
                gitPath, repoDir, testFile.getName(),
                "chore(sync): initial vault commit",
                "Tester", "tester@example.com"
        );
        assertNotNull(commitSha1);
        assertFalse(commitSha1.isBlank(), "提交后必须返回有效的 Git Commit SHA");
        assertEquals(40, commitSha1.length(), "Git SHA 长度通常为 40 字符十六进制");

        String retrievedSha = gitService.getLastCommitSha(gitPath, repoDir, testFile.getName());
        assertEquals(commitSha1, retrievedSha, "查询最新提交哈希应与返回的提交 SHA 严格一致");

        // 测试分支创建与重命名
        GitEnvironmentService.GitExecResult branchRes = gitService.checkoutBranch(gitPath, repoDir, "feature-test", true);
        assertTrue(branchRes.isSuccess(), "新建分支必须成功");

        GitEnvironmentService.GitExecResult renameRes = gitService.renameBranch(gitPath, repoDir, "feature-test", "feature-renamed");
        assertTrue(renameRes.isSuccess(), "重命名分支必须成功");

        // 测试标签创建与删除
        GitEnvironmentService.GitExecResult tagRes = gitService.createTag(gitPath, repoDir, "v1.0.0-test", commitSha1);
        assertTrue(tagRes.isSuccess(), "创建标签必须成功");

        GitEnvironmentService.GitExecResult delTagRes = gitService.deleteTag(gitPath, repoDir, "v1.0.0-test");
        assertTrue(delTagRes.isSuccess(), "删除标签必须成功");

        // 测试获取差异列表
        List<String> diffList = gitService.getDiffFileList(gitPath, repoDir, "main", "feature-renamed");
        assertNotNull(diffList);
    }
}
