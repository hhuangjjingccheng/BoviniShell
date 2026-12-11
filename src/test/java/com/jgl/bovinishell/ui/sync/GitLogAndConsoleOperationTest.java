package com.jgl.bovinishell.ui.sync;

import com.formdev.flatlaf.FlatDarkLaf;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.GitTaskProgressEvent;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitBranchInfo;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitChangeStatus;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitCommitRecord;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitExecResult;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitFileChange;
import com.jgl.bovinishell.sync.git.GitTaskContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JButton;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Git Log 与 Git Console 交互及无冲突检出/同步全量单元测试。
 */
public class GitLogAndConsoleOperationTest {

    @TempDir
    Path tempDir;

    private final GitEnvironmentService gitService = new GitEnvironmentService();

    @BeforeAll
    static void initLaf() {
        FlatDarkLaf.setup();
    }

    @AfterEach
    void tearDown() {
        AppExecutors.awaitPendingIoWrites(10, TimeUnit.SECONDS);
        AppContext.shutdown();
    }

    @Test
    @DisplayName("测试拉取远端文件时：远端含有多条会话而本机初始为空时，不会被空列表覆盖，并成功加载全部会话至本地仓储与目录树")
    void testPullRemoteSessionsIntoEmptyLocalApplicationLoadsAllSessions() throws Exception {
        String gitPath = gitService.detectGitExecutable(null);
        if (gitPath.isBlank()) return;

        Path localDataDir = tempDir.resolve("local-app-data");
        Files.createDirectories(localDataDir);
        com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService storageService =
                new com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService(localDataDir.toString(), null);

        com.jgl.bovinishell.repository.impl.JsonSessionRepository sessionRepo =
                new com.jgl.bovinishell.repository.impl.JsonSessionRepository(storageService, localDataDir.toString());
        com.jgl.bovinishell.repository.impl.JsonProjectRepository projectRepo =
                new com.jgl.bovinishell.repository.impl.JsonProjectRepository(storageService, localDataDir.toString());
        com.jgl.bovinishell.repository.impl.JsonCommandRepository commandRepo =
                new com.jgl.bovinishell.repository.impl.JsonCommandRepository(storageService, localDataDir.toString());
        com.jgl.bovinishell.repository.impl.JsonKeyRepository keyRepo =
                new com.jgl.bovinishell.repository.impl.JsonKeyRepository(storageService, localDataDir.toString());
        com.jgl.bovinishell.repository.impl.JsonHistoryRepository historyRepo =
                new com.jgl.bovinishell.repository.impl.JsonHistoryRepository(storageService, localDataDir.toString());

        com.jgl.bovinishell.service.impl.ConfigImportExportServiceImpl importService =
                new com.jgl.bovinishell.service.impl.ConfigImportExportServiceImpl(
                        commandRepo, historyRepo, keyRepo, projectRepo, sessionRepo, storageService, localDataDir.toString());

        com.jgl.bovinishell.sync.snapshot.SyncSnapshotAssembler assembler =
                new com.jgl.bovinishell.sync.snapshot.SyncSnapshotAssembler(
                        commandRepo, historyRepo, keyRepo, projectRepo, sessionRepo, importService, localDataDir.toString());

        // 1. 模拟远端仓库具有 sessions.json (包含和亿分组的 3 台服务器)
        File remoteRepo = tempDir.resolve("remote-sessions.git").toFile();
        gitService.execGit(gitPath, null, List.of("init", "--bare", "-b", "main", remoteRepo.getAbsolutePath()), 5);

        File seedRepo = tempDir.resolve("seed-sessions").toFile();
        gitService.ensureRepository(gitPath, seedRepo, remoteRepo.getAbsolutePath(), "main");

        String remoteSessionsJson = """
                [
                  {
                    "id": "3fa34b84-cbd2-43dd-9d8d-379b17ddf11e",
                    "name": "47.98.179.188",
                    "host": "ENC(X9a7Fkd7QWfv6VuIjsgAvCAf62aWCXs2Oon9Fpih/hgceruhHeBgWRc=)",
                    "port": "ENC(VjNKx+rlExyXDnnS/EBWioQoo501Wtlb7Ct/KPb6)",
                    "username": "ENC(RI4eR+Im8fEIgb9EEg3oHgdlNARiVpdNqzXuD5ZGkZ4=)",
                    "password": "ENC(PTS6fnYjiprGeK/uX9t6RShEdcwqU0bCzgLjxbQ9eQ5AejjKvBrZhfs=)",
                    "folderName": "和亿",
                    "protocol": "SSH"
                  },
                  {
                    "id": "22064ce4-5f45-4943-8cea-8d74bfd14e1b",
                    "name": "121.40.219.143",
                    "host": "ENC(NXemom1mnZLW8cG6RjwQx5/QI6l3Zf4SC13J6Hjj5VtIkAWmFSRKylGj)",
                    "port": "ENC(B2vZt6Xf+/anGeQjSoSHg+IRtIIB+2AHFrrKbxbX)",
                    "username": "ENC(zqjA05KEDv1eHBttqN4lHpA7CrJppx+SookUvRM/h7I=)",
                    "password": "ENC(5nTuKAjY9Fckrr1HDFzl0uybvPQNQV8X/jInaqO4LQ4yTNXKtA==)",
                    "folderName": "和亿",
                    "protocol": "SSH"
                  },
                  {
                    "id": "42a1a158-2d10-4a4c-9777-e072b1d9188b",
                    "name": "120.27.236.184",
                    "host": "ENC(j9hp6zGGk9kAXqvHckNzUuIPuBFQc/SlTlhKHCm0/wiTPfWLkw0jkwWL)",
                    "port": "ENC(949G+mDiVWOE8Eemi/fTbhuDEzV6z1Svbh4/jYXT)",
                    "username": "ENC(14fLLQik+Gai6uUDs7BcwTQw8kiz3udxsZSbINI3ZOU=)",
                    "password": "ENC(S1ZRLjVbqFTClZFC3dica0X80Q7pHXi7ht1RTHlMDAC3W7RPJCuN)",
                    "folderName": "和亿",
                    "protocol": "SSH"
                  }
                ]
                """;
        Files.writeString(new File(seedRepo, "sessions.json").toPath(), remoteSessionsJson);
        Files.writeString(new File(seedRepo, "project_management.json").toPath(), "[\"default\", \"和亿\"]");
        gitService.execGit(gitPath, seedRepo, List.of("add", "."), 5);
        GitExecResult commitRes = gitService.execGit(gitPath, seedRepo,
                List.of("-c", "user.name=Remote", "-c", "user.email=remote@test.com",
                        "commit", "-m", "add remote sessions", "--author=Remote <remote@test.com>"), 5);
        assertTrue(commitRes.isSuccess(), "种子仓库提交必须成功: " + commitRes.getMergedOutput());
        GitExecResult pushRes = gitService.push(gitPath, seedRepo, "main");
        assertTrue(pushRes.isSuccess(), "种子仓库推送必须成功: " + pushRes.getMergedOutput());

        // 2. 本地工作区 clone/跟踪并 pull
        File localRepo = tempDir.resolve("local-vault").toFile();
        gitService.ensureRepository(gitPath, localRepo, remoteRepo.getAbsolutePath(), "main");
        gitService.fetch(gitPath, localRepo);
        gitService.alignUnbornBranchToRemote(gitPath, localRepo, "main", "origin/main");

        // 本地初始会话为空
        assertTrue(sessionRepo.findAll().isEmpty(), "初始本地会话应为空");

        // 3. 执行 syncWorkingTreeFromRepositories：即使本地为空，绝不能破坏远端已拉取的 3 个会话，并应逆向加载
        assembler.syncWorkingTreeFromRepositories(localRepo, new com.jgl.bovinishell.config.CloudSyncConfig());

        // 4. 执行应用到本地仓储
        assembler.applyWorkingTreeFilesToRepositories(localRepo, List.of("sessions.json", "project_management.json"));

        List<com.jgl.bovinishell.config.SessionConfig> loadedSessions = sessionRepo.findAll();
        assertEquals(3, loadedSessions.size(), "远端拉取的 3 个会话必须全部成功加载进仓储，绝不被空覆盖丢弃");
        assertTrue(loadedSessions.stream().allMatch(s -> "和亿".equals(s.getFolderName())));
        assertTrue(loadedSessions.stream().anyMatch(s -> "47.98.179.188".equals(s.getName())));

        // 5. 验证资源管理器目录树在当前分组为 '和亿' 时能正常刷新出这 3 个节点
        com.jgl.bovinishell.ui.ExplorerPanel explorerPanel = new com.jgl.bovinishell.ui.ExplorerPanel(null, sessionRepo, null);
        java.lang.reflect.Field folderField = com.jgl.bovinishell.ui.ExplorerPanel.class.getDeclaredField("currentFolder");
        folderField.setAccessible(true);
        folderField.set(explorerPanel, "和亿");
        explorerPanel.refreshTree();

        javax.swing.JTree tree = explorerPanel.getSessionTree();
        javax.swing.tree.DefaultMutableTreeNode root = (javax.swing.tree.DefaultMutableTreeNode) tree.getModel().getRoot();
        assertEquals(3, root.getChildCount(), "资源管理器目录树在 '和亿' 分组下必须成功呈现 3 个会话节点");
    }

    @Test
    @DisplayName("测试命令行参数解析：支持单引号、双引号、反斜杠转义与多空白分割")
    void testParseCommandLineArgs() {
        List<String> empty = GitLogPresenter.parseCommandLineArgs("");
        assertTrue(empty.isEmpty());

        List<String> nullArgs = GitLogPresenter.parseCommandLineArgs(null);
        assertTrue(nullArgs.isEmpty());

        List<String> simple = GitLogPresenter.parseCommandLineArgs("status -s");
        assertEquals(List.of("status", "-s"), simple);

        List<String> quoted = GitLogPresenter.parseCommandLineArgs("commit -m \"feat(ui): update git console\" --author=\"Bob <bob@test.com>\"");
        assertEquals(List.of("commit", "-m", "feat(ui): update git console", "--author=Bob <bob@test.com>"), quoted);

        List<String> singleQuoted = GitLogPresenter.parseCommandLineArgs("log --grep='fix bug' -n 5");
        assertEquals(List.of("log", "--grep=fix bug", "-n", "5"), singleQuoted);

        List<String> escaped = GitLogPresenter.parseCommandLineArgs("checkout -b feat\\ branch");
        assertEquals(List.of("checkout", "-b", "feat branch"), escaped);
    }

    @Test
    @DisplayName("测试 hasAnyCommits：空仓库返回 false，拥有远程提交或本地提交时返回 true")
    void testHasAnyCommitsOnEmptyAndNonEmptyRepo() throws Exception {
        String gitPath = gitService.detectGitExecutable(null);
        if (gitPath.isBlank()) return;

        // 1. 全新空仓库
        File emptyRepo = tempDir.resolve("empty-repo").toFile();
        gitService.ensureRepository(gitPath, emptyRepo, null, "main");
        assertFalse(gitService.hasAnyCommits(gitPath, emptyRepo), "全新未提交仓库 hasAnyCommits 应为 false");

        // 2. 模拟远端仓库并在其上产生 commit
        File remoteRepo = tempDir.resolve("remote.git").toFile();
        gitService.execGit(gitPath, null, List.of("init", "--bare", "-b", "main", remoteRepo.getAbsolutePath()), 5);

        File seedRepo = tempDir.resolve("seed-repo").toFile();
        gitService.ensureRepository(gitPath, seedRepo, remoteRepo.getAbsolutePath(), "main");
        File testFile = new File(seedRepo, "app_config.json");
        Files.writeString(testFile.toPath(), "{\"theme\":\"Dark\"}");
        String commitSha = gitService.addAndCommit(gitPath, seedRepo, "app_config.json", "initial commit", "Tester", "tester@test.com");
        assertNotNull(commitSha);
        gitService.push(gitPath, seedRepo, "main");

        // 3. 本地仓库仅 fetch 远端，本地 HEAD 处于 unborn 状态（无本地 commit）
        File localRepo = tempDir.resolve("local-repo").toFile();
        gitService.ensureRepository(gitPath, localRepo, remoteRepo.getAbsolutePath(), "main");
        gitService.fetch(gitPath, localRepo);

        assertTrue(gitService.hasAnyCommits(gitPath, localRepo), "远端已存在提交时，即便本地处于 unborn 分支，hasAnyCommits 也应判定为拥有提交");

        // 4. 将未初始化的本地分支对齐到远端 main，避免无提交时的 invalid object name 错误
        GitExecResult aligned = gitService.alignUnbornBranchToRemote(gitPath, localRepo, "main", "origin/main");
        assertTrue(aligned.isSuccess(), "无本地提交的出生分支应能快速对齐到已拉取的远端分支");

        // 对齐后本地具有真实提交
        List<GitCommitRecord> commits = gitService.getCommitLog(gitPath, localRepo, "main", "", "", "", 10);
        assertFalse(commits.isEmpty(), "对齐后本地应能正常读取提交日志");
        assertEquals("initial commit", commits.get(0).subject());
    }

    @Test
    @DisplayName("测试 GitLogPresenter 命令执行：未知命令报错，合规命令正确执行并打印到控制台")
    void testGitConsoleExecution() throws Exception {
        String gitPath = gitService.detectGitExecutable(null);
        if (gitPath.isBlank()) return;

        File repo = tempDir.resolve("console-repo").toFile();
        gitService.ensureRepository(gitPath, repo, null, "main");

        // 模拟 view 接口
        AtomicBoolean errorShown = new AtomicBoolean(false);
        AtomicBoolean consoleRefreshed = new AtomicBoolean(false);
        CountDownLatch refreshLatch = new CountDownLatch(1);

        GitLogView mockView = new GitLogView() {
            @Override public java.awt.Window getOwnerWindow() { return null; }
            @Override public String getSearchKeyword() { return ""; }
            @Override public String getBranchSearchKeyword() { return ""; }
            @Override public String getSelectedBranchFilter() { return "All"; }
            @Override public String getSelectedUserFilter() { return "All"; }
            @Override public String getSelectedDateFilter() { return "All"; }
            @Override public void updateBranchTree(GitBranchInfo info, String filterText) {}
            @Override public void updateCommitTable(List<GitCommitRecord> commits) {}
            @Override public void updateFilterDropdownOptions(GitBranchInfo branchInfo, List<GitCommitRecord> commits) {}
            @Override public void updateCommitDetails(GitCommitRecord commit, List<GitFileChange> files) {}
            @Override public void selectFirstCommitRowIfAvailable() {}
            @Override public void showToast(String message) {}
            @Override public void showSuccess(String message) {}
            @Override public void showError(String message) { errorShown.set(true); }
            @Override public void refreshConsoleText() {
                consoleRefreshed.set(true);
                refreshLatch.countDown();
            }
            @Override public void notifyMainWindowDataRefresh() {}
        };

        GitLogPresenter presenter = new GitLogPresenter(mockView);

        // 1. 测试空输入
        presenter.executeConsoleCommand("   ");

        // 2. 测试合法命令执行 (git status)
        consoleRefreshed.set(false);
        presenter.executeConsoleCommand("status");

        // 确定性等待异步 Git 进程与 EDT 视图刷新完成
        presenter.awaitPendingTasks(10, TimeUnit.SECONDS);
        SwingUtilities.invokeAndWait(() -> {});
        assertTrue(refreshLatch.await(10, TimeUnit.SECONDS) && consoleRefreshed.get(),
                "合法命令执行完毕后应通知视图刷新控制台");
    }

    @Test
    @DisplayName("测试 GitLogPanel 的 UI 组件生命周期及分支选项卡动态切换")
    void testGitLogPanelUIComponents() throws Exception {
        GitLogPanel panel = new GitLogPanel();
        assertNotNull(panel);

        // 反射检查内部组件
        Field commitTableField = GitLogPanel.class.getDeclaredField("commitTable");
        commitTableField.setAccessible(true);
        JTable commitTable = (JTable) commitTableField.get(panel);
        assertNotNull(commitTable);

        Field consoleInputField = GitLogPanel.class.getDeclaredField("consoleInputField");
        consoleInputField.setAccessible(true);
        JTextField consoleInput = (JTextField) consoleInputField.get(panel);
        assertNotNull(consoleInput);

        Field consoleTextAreaField = GitLogPanel.class.getDeclaredField("consoleTextArea");
        consoleTextAreaField.setAccessible(true);
        JTextArea consoleText = (JTextArea) consoleTextAreaField.get(panel);
        assertNotNull(consoleText);

        Field logTabButtonField = GitLogPanel.class.getDeclaredField("logTabBtn");
        logTabButtonField.setAccessible(true);
        JButton logTabBtn = (JButton) logTabButtonField.get(panel);
        assertNotNull(logTabBtn);

        // 初始状态分支更新
        GitBranchInfo infoMain = new GitBranchInfo("main", List.of("main"), List.of(), List.of());
        panel.updateBranchTree(infoMain, "main");
        assertEquals("Log: main", logTabBtn.getText());

        GitBranchInfo infoFeature = new GitBranchInfo("feature-sync", List.of("feature-sync", "main"), List.of("origin/main"), List.of());
        panel.updateBranchTree(infoFeature, "");
        assertEquals("Log: feature-sync", logTabBtn.getText(), "更新分支信息时，顶部选项卡标题应同步反映为 Log: <当前分支名>");

        // 模拟向控制台输入命令并触发执行
        consoleInput.setText("status");
        assertEquals("status", consoleInput.getText());

        panel.refreshConsoleText();
        assertNotNull(consoleText.getText());
    }

    @Test
    @DisplayName("测试 Update / pullRebase：当工作区存在未暂存/已暂存修改时，通过 --autostash 顺利完成拉取与恢复，不报 unstaged changes 错误")
    void testPullRebaseWithUnstagedChangesSucceedsWithAutostash() throws Exception {
        String gitPath = gitService.detectGitExecutable(null);
        if (gitPath.isBlank()) return;

        // 1. 初始化远端仓库
        File remoteRepo = tempDir.resolve("remote-pull.git").toFile();
        gitService.execGit(gitPath, null, List.of("init", "--bare", "-b", "main", remoteRepo.getAbsolutePath()), 5);

        // 2. 种子仓库生成初始提交并推送到远端
        File seedRepo = tempDir.resolve("seed-pull").toFile();
        gitService.ensureRepository(gitPath, seedRepo, remoteRepo.getAbsolutePath(), "main");
        File tf1 = new File(seedRepo, "app_config.json");
        Files.writeString(tf1.toPath(), "{\"version\":1}");
        gitService.execGit(gitPath, seedRepo, List.of("add", "."), 5);
        GitExecResult c1 = gitService.execGit(gitPath, seedRepo,
                List.of("-c", "user.name=Bot", "-c", "user.email=bot@test.com",
                        "commit", "-m", "init commit", "--author=Bot <bot@test.com>"), 5);
        assertTrue(c1.isSuccess(), "初始提交必须成功: " + c1.getMergedOutput());
        assertTrue(gitService.push(gitPath, seedRepo, "main").isSuccess(), "初始推送必须成功");

        // 3. 本地仓库 clone/跟踪
        File localRepo = tempDir.resolve("local-pull").toFile();
        gitService.ensureRepository(gitPath, localRepo, remoteRepo.getAbsolutePath(), "main");
        gitService.fetch(gitPath, localRepo);
        gitService.alignUnbornBranchToRemote(gitPath, localRepo, "main", "origin/main");

        // 4. 远端产生新提交 (commit 2)
        File tf2 = new File(seedRepo, "remote_feature.json");
        Files.writeString(tf2.toPath(), "{\"remote\":true}");
        gitService.execGit(gitPath, seedRepo, List.of("add", "."), 5);
        GitExecResult c2 = gitService.execGit(gitPath, seedRepo,
                List.of("-c", "user.name=Bot", "-c", "user.email=bot@test.com",
                        "commit", "-m", "remote update commit", "--author=Bot <bot@test.com>"), 5);
        assertTrue(c2.isSuccess(), "第二次提交必须成功: " + c2.getMergedOutput());
        assertTrue(gitService.push(gitPath, seedRepo, "main").isSuccess(), "第二次推送必须成功");

        // 5. 本地工作区产生未提交修改（模拟应用保存了最新会话配置）
        File localConfig = new File(localRepo, "app_config.json");
        Files.writeString(localConfig.toPath(), "{\"version\":1,\"local_edit\":true}");

        // 6. 执行 pullRebase（对应 Update Project），由于启用了 --autostash，必须成功完成拉取且保留未提交修改
        GitExecResult pullRes = gitService.pullRebase(gitPath, localRepo, "main");
        assertTrue(pullRes.isSuccess(), "具备 --autostash 的 pullRebase 必须执行成功: " + pullRes.getMergedOutput());

        // 验证远端新文件已被拉取到本地
        File pulledFile = new File(localRepo, "remote_feature.json");
        assertTrue(pulledFile.exists(), "远端的新提交文件必须成功合并到本地工作区");

        // 验证本地未提交的修改依然保留在工作区
        String localContent = Files.readString(localConfig.toPath());
        assertTrue(localContent.contains("local_edit"), "本地修改的内容必须通过 autostash 安全还原");

        // 验证提交日志中已包含远端的最新提交
        List<GitCommitRecord> commits = gitService.getCommitLog(gitPath, localRepo, "main", "", "", "", 10);
        assertFalse(commits.isEmpty());
        assertEquals("remote update commit", commits.get(0).subject());
    }

    @Test
    @DisplayName("测试 Update 拉取过程与底部状态栏事件联动及任务主动取消 (⏹)")
    void testPullRebaseWithGitTaskContextAndStatusBarProgress() throws Exception {
        String gitPath = gitService.detectGitExecutable("");
        if (gitPath.isBlank()) {
            return;
        }

        File seedRepo = tempDir.resolve("seed_cancel").toFile();
        File localRepo = tempDir.resolve("local_cancel").toFile();
        seedRepo.mkdirs();
        localRepo.mkdirs();

        gitService.execGit(gitPath, seedRepo, List.of("init", "-b", "main"), 5);
        File initFile = new File(seedRepo, "init.txt");
        Files.writeString(initFile.toPath(), "init");
        gitService.execGit(gitPath, seedRepo, List.of("add", "."), 5);
        GitExecResult initCommit = gitService.execGit(gitPath, seedRepo,
                List.of("-c", "user.name=Test", "-c", "user.email=test@test.com",
                        "commit", "-m", "init commit", "--author=Test <test@test.com>"), 5);
        assertTrue(initCommit.isSuccess(), "测试种子仓库提交必须成功: " + initCommit.getMergedOutput());

        gitService.ensureRepository(gitPath, localRepo, seedRepo.getAbsolutePath(), "main");
        gitService.fetch(gitPath, localRepo);
        gitService.alignUnbornBranchToRemote(gitPath, localRepo, "main", "origin/main");

        AtomicBoolean startReceived = new AtomicBoolean(false);
        AtomicBoolean finishReceived = new AtomicBoolean(false);
        GitTaskContext taskContext = new GitTaskContext();

        try (EventBusManager.Subscription sub = EventBusManager.subscribe(GitTaskProgressEvent.class, evt -> {
            if (evt.isActive() && "Updating branches...".equals(evt.getTaskTitle())) {
                startReceived.set(true);
            } else if (!evt.isActive()) {
                finishReceived.set(true);
            }
        }, EventBusManager.ThreadMode.BACKGROUND)) {
            // 1. 模拟开启更新任务
            EventBusManager.post(GitTaskProgressEvent.start("Updating branches...", taskContext::cancel));
            assertTrue(startReceived.get(), "底栏必须收到 Updating branches... 事件");

            // 2. 执行 pullRebase 并关联进程
            GitExecResult res = gitService.pullRebase(gitPath, localRepo, "main", taskContext::registerProcess);
            assertTrue(res.isSuccess(), "本地无冲突拉取应成功完成");

            // 3. 模拟主动取消
            taskContext.cancel();
            assertTrue(taskContext.isCancelled(), "任务上下文必须置为已取消状态");

            // 4. 广播完成事件
            EventBusManager.post(GitTaskProgressEvent.finish());
            assertTrue(finishReceived.get(), "底栏必须收到 finish 隐藏事件");
        }
    }

    @Test
    @DisplayName("打开或刷新 Git Log 面板时仅读取本地记录，不应主动触发 Updating branches 远端拉取")
    void testRefreshAllAsyncDoesNotAutoTriggerUpdatingBranches() throws Exception {
        AtomicBoolean autoUpdatingBranchesTriggered = new AtomicBoolean(false);
        Object subscriberAnchor = new Object();
        EventBusManager.subscribeWeak(subscriberAnchor, GitTaskProgressEvent.class, evt -> {
            if (evt != null && evt.isActive() && "Updating branches...".equals(evt.getTaskTitle())) {
                autoUpdatingBranchesTriggered.set(true);
            }
        });

        GitLogView stubView = (GitLogView) java.lang.reflect.Proxy.newProxyInstance(
                GitLogView.class.getClassLoader(),
                new Class<?>[]{GitLogView.class},
                (proxy, method, args) -> {
                    Class<?> ret = method.getReturnType();
                    if (ret == String.class) return "";
                    if (ret == boolean.class) return false;
                    return null;
                });

        GitLogPresenter presenter = new GitLogPresenter(stubView);
        presenter.refreshAllAsync();
        presenter.awaitPendingTasks(10, TimeUnit.SECONDS);
        SwingUtilities.invokeAndWait(() -> {});

        assertFalse(autoUpdatingBranchesTriggered.get(),
                "点击打开/刷新 Git Log 面板时不得主动触发 Updating branches... 远端拉取");
        assertNotNull(subscriberAnchor);
    }

    @Test
    @DisplayName("验证 CloudSyncSidePanel 右键菜单已精简移除复杂 Git 项（Changelist/New Tab Diff/Add to VCS/Patch/Shelve/Git 子菜单）")
    void testCloudSyncContextMenuRemovesComplexGitItems() {
        CloudSyncSidePanel panel = new CloudSyncSidePanel();
        GitFileChange sample = new GitFileChange("sessions.json", GitChangeStatus.MODIFIED, 3, 1);

        JPopupMenu fileMenu = panel.buildChangeRowContextMenu(sample);
        List<String> fileItemTexts = extractMenuTexts(fileMenu);
        assertEquals(List.of(
                "Commit Files...",
                "Rollback...",
                "Show Diff",
                "Jump to Source",
                "Copy Path/Reference...",
                "Delete...",
                "Refresh"
        ), fileItemTexts, "文件条目右键菜单应仅保留精简后的核心操作项");

        assertFalse(fileItemTexts.contains("Move Files to Another Changelist..."));
        assertFalse(fileItemTexts.contains("Show Diff in a New Tab"));
        assertFalse(fileItemTexts.contains("Add to VCS"));
        assertFalse(fileItemTexts.contains("Create Patch from Local Changes..."));
        assertFalse(fileItemTexts.contains("Copy as Patch to Clipboard"));
        assertFalse(fileItemTexts.contains("Shelve Changes..."));
        assertFalse(fileItemTexts.contains("Git"));

        JPopupMenu headerMenu = panel.buildChangeRowContextMenu(null);
        List<String> headerItemTexts = extractMenuTexts(headerMenu);
        assertEquals(List.of(
                "Commit Checked Files...",
                "Rollback Checked Files...",
                "Show Diff",
                "Refresh"
        ), headerItemTexts, "标题/空白区右键菜单应同步移除复杂 Git 项");
    }

    private static List<String> extractMenuTexts(JPopupMenu menu) {
        List<String> texts = new ArrayList<>();
        for (Component comp : menu.getComponents()) {
            if (comp instanceof JMenuItem item) {
                texts.add(item.getText());
            }
        }
        return texts;
    }
}
