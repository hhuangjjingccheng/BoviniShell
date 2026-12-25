package com.jgl.bovinishell.sync.git;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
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
            Files.writeString(testFile.toPath(), "{\"revision\":1,\"cipher\":\"AES\"}");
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

    @Test
    @DisplayName("回归测试：空仓库 unborn 分支或仅拉取远端时检出 main 绝不报 pathspec 'main' did not match any file(s) known to git")
    void testCheckoutUnbornBranchAndRemoteTrackingAlignmentWithoutPathspecError() throws Exception {
        String gitPath = gitService.detectGitExecutable(null);
        if (gitPath.isBlank()) {
            return;
        }

        // 1. 全新初始化但尚未产生任何 commit 的 unborn 仓库
        File unbornRepo = tempDir.resolve("unborn-repo").toFile();
        gitService.ensureRepository(gitPath, unbornRepo, null, "main");
        assertFalse(gitService.hasLocalBranchRef(gitPath, unbornRepo, "main"), "尚未提交时 refs/heads/main 尚未落盘");

        // 在 unborn 状态下直接执行 checkoutBranch("main", false) 与控制台 checkout main，必须平滑成功而不报 pathspec 错误
        GitEnvironmentService.GitExecResult coUnborn = gitService.checkoutBranch(gitPath, unbornRepo, "main", false);
        assertTrue(coUnborn.isSuccess(), "在空仓库检出 main 分支应自动自愈成功，不报 pathspec 错误: " + coUnborn.getMergedOutput());
        assertFalse(coUnborn.getMergedOutput().contains("did not match any file(s) known to git"));

        GitEnvironmentService.GitExecResult consoleCo = gitService.execConsoleGit(gitPath, unbornRepo, List.of("checkout", "main"), 5);
        assertTrue(consoleCo.isSuccess(), "Git Console 执行 checkout main 同样不得报 pathspec 错误: " + consoleCo.getMergedOutput());

        // 2. 模拟远端仓库已有 main 分支提交，本地刚 init + fetch 但本地 refs/heads/main 尚不存在的场景
        File bareRemote = tempDir.resolve("bare-remote.git").toFile();
        gitService.execGit(gitPath, null, List.of("init", "--bare", "-b", "main", bareRemote.getAbsolutePath()), 5);

        File seedRepo = tempDir.resolve("seed-remote").toFile();
        gitService.ensureRepository(gitPath, seedRepo, bareRemote.getAbsolutePath(), "main");
        Files.writeString(new File(seedRepo, "sessions.json").toPath(), "[{\"name\":\"vps-01\"}]\n");
        gitService.commitAllWorkingTreeChanges(gitPath, seedRepo, "chore(sync): rev #2", "Tester", "tester@example.com");
        gitService.push(gitPath, seedRepo, "main");

        File freshLocal = tempDir.resolve("fresh-local").toFile();
        gitService.ensureRepository(gitPath, freshLocal, bareRemote.getAbsolutePath(), "main");
        gitService.fetch(gitPath, freshLocal);
        assertFalse(gitService.hasLocalBranchRef(gitPath, freshLocal, "main"), "fetch 后本地 refs/heads/main 仍未创建");
        assertTrue(gitService.hasRemoteBranchRef(gitPath, freshLocal, "origin/main"), "fetch 后 refs/remotes/origin/main 已存在");

        // 执行 checkoutBranch("main", false) 应自动对齐到 origin/main 并建立本地 refs/heads/main
        GitEnvironmentService.GitExecResult coAligned = gitService.checkoutBranch(gitPath, freshLocal, "main", false);
        assertTrue(coAligned.isSuccess(), "存在 origin/main 时检出 main 应自动对齐远端分支: " + coAligned.getMergedOutput());
        assertTrue(gitService.hasLocalBranchRef(gitPath, freshLocal, "main"), "对齐后本地 refs/heads/main 必须真实存在");
    }

    @Test
    @DisplayName("回归测试：中文文件名（如 runbooks/linux-服务器基准健康巡检.md）在全平台扫描与 commitSelectedFiles 不得出现八进制转义或提交失败")
    void testUnicodeChineseFilePathsScanAndCommitSelectedFiles() throws Exception {
        String quotedEscaped = "\"runbooks/linux-\\346\\234\\215\\345\\212\\241\\345\\231\\250\\345\\237\\272\\345\\207\\206\\345\\201\\245\\345\\272\\267\\345\\267\\241\\346\\243\\200.md\"";
        assertEquals("runbooks/linux-服务器基准健康巡检.md",
                GitEnvironmentService.unescapeGitQuotedPath(quotedEscaped),
                "必须正确解码 Git 八进制 UTF-8 路径转义");

        String gitPath = gitService.detectGitExecutable(null);
        if (gitPath.isBlank()) {
            return;
        }

        File repoDir = tempDir.resolve("unicode-commit-repo").toFile();
        gitService.ensureRepository(gitPath, repoDir, null, "main");

        // 首次提交基础配置文件
        Files.writeString(repoDir.toPath().resolve("sessions.json"), "[]\n");
        Files.writeString(repoDir.toPath().resolve("playbooks.json"), "[]\n");
        gitService.commitSelectedFiles(gitPath, repoDir, List.of("sessions.json", "playbooks.json"),
                "chore(sync): init", "Tester", "tester@example.com", false);

        // 修改已有 JSON 并新增中文 Runbook 文件
        Files.writeString(repoDir.toPath().resolve("sessions.json"), "[{\"name\":\"prod\"}]\n");
        Files.writeString(repoDir.toPath().resolve("playbooks.json"), "[{\"name\":\"巡检\"}]\n");
        Path runbooksDir = repoDir.toPath().resolve("runbooks");
        Files.createDirectories(runbooksDir);
        String chineseRelPath = "runbooks/linux-服务器基准健康巡检.md";
        Files.writeString(repoDir.toPath().resolve(chineseRelPath), "# Linux 服务器基准健康巡检\n\nuptime\n");

        List<GitEnvironmentService.GitFileChange> changes = gitService.getWorkingTreeChanges(gitPath, repoDir);
        List<String> paths = changes.stream().map(GitEnvironmentService.GitFileChange::relativePath).toList();
        assertTrue(paths.contains("sessions.json"), "应扫描到 sessions.json");
        assertTrue(paths.contains("playbooks.json"), "应扫描到 playbooks.json");
        assertTrue(paths.contains(chineseRelPath), "应直接扫描出真实中文路径而非八进制转义串，实际: " + paths);

        // 勾选全部变更文件执行精准提交（复现原报错场景）
        String sha = gitService.commitSelectedFiles(
                gitPath, repoDir, paths,
                "feat(runbooks): export chinese runbook",
                "Tester", "tester@example.com", false);
        assertNotNull(sha);
        assertEquals(40, sha.length(), "含中文路径的精准提交应成功生成 40 位 SHA");
        assertTrue(gitService.getWorkingTreeChanges(gitPath, repoDir).isEmpty(), "提交后工作区应完全干净");

        // 验证提交详情文件列表同样能正确解析中文路径
        List<GitEnvironmentService.GitFileChange> committedFiles = gitService.getCommitChangedFiles(gitPath, repoDir, sha);
        assertTrue(committedFiles.stream().anyMatch(f -> chineseRelPath.equals(f.relativePath())),
                "Commit 详情中的中文文件名不应被八进制转义");
    }
}
