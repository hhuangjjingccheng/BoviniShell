package com.jgl.bovinishell.ui;

import com.google.gson.Gson;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.playbook.JsonPlaybookRepository;
import com.jgl.bovinishell.playbook.Playbook;
import com.jgl.bovinishell.playbook.PlaybookExecutionEngine;
import com.jgl.bovinishell.repository.impl.JsonCommandRepository;
import com.jgl.bovinishell.repository.impl.JsonConfigRepository;
import com.jgl.bovinishell.repository.impl.JsonHistoryRepository;
import com.jgl.bovinishell.repository.impl.JsonKeyRepository;
import com.jgl.bovinishell.repository.impl.JsonProjectRepository;
import com.jgl.bovinishell.repository.impl.JsonSessionRepository;
import com.jgl.bovinishell.service.impl.ConfigImportExportServiceImpl;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.impl.CloudSyncServiceImpl;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.sync.model.ConflictResolution;
import com.jgl.bovinishell.sync.model.SyncResult;
import com.jgl.bovinishell.sync.provider.CloudSyncProvider;
import com.jgl.bovinishell.sync.provider.impl.GitNativeSyncProvider;
import com.jgl.bovinishell.sync.provider.impl.GitRepoContentsSyncProvider;
import com.jgl.bovinishell.sync.snapshot.SyncSnapshotAssembler;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.WindowsWindowUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Windows 端三大高频回归问题专项自动化测试：
 * <ol>
 *   <li>Windows 字体中文与符号缺字乱码（复合字体回退 + Playbook 表格字体 + 本地命令编码 + Git UTF-8 参数）；</li>
 *   <li>窗口拉伸/放大/缩小瞬间底部状态栏图标越界隐藏（陈旧 centerWrapper 尺寸保护 + rx 边界钳制）；</li>
 *   <li>首次配置 Git 同步拉取模块化仓库（无旧版 bovinishell-vault.json 且含历史 /usr/bin/git 默认路径）自动识别本机 Git 并即时展示数据。</li>
 * </ol>
 */
@DisplayName("Windows 端乱码修复、底栏缩放防隐藏与首次 Git 同步拉取展示回归测试")
public class WindowsThreeBugsRegressionTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("问题1：Windows 端 UI 字体与等宽终端字体（含 deriveFont）均完整支持中文与运维状态符号，杜绝 □□□ 豆腐块")
    void testCompositeFontsDisplayChineseAndSymbols() {
        Font uiFont = FontUtils.getUIFont(Font.PLAIN, 12f);
        Font uiBold = FontUtils.getUIBoldFont(13f);
        Font termFont = FontUtils.getTerminalFont(Font.PLAIN, 11.5f);
        Font termBold = FontUtils.getTerminalBoldFont(12f);

        String sampleChinese = "检查系统运行时间与平均负载 CPU 内存磁盘 Inode";
        String sampleSymbols = "✓✔✕✖⚠✨";

        assertNotNull(uiFont, "UI 字体不能为空");
        assertNotNull(uiBold, "UI 粗体不能为空");
        assertNotNull(termFont, "终端等宽字体不能为空");
        assertNotNull(termBold, "终端粗体不能为空");

        // Windows 端使用 FlatLaf 复合字体封装回退链，须在 cmap 级完整覆盖中文与状态符号；
        // macOS 端原生走 CoreText 渲染期系统回退，Menlo/JetBrains Mono 物理字体自身 cmap 不含 CJK，因此仅在 Windows 断言 canDisplayUpTo。
        if (WindowsWindowUtils.isWindows()) {
            assertEquals(-1, uiFont.canDisplayUpTo(sampleChinese), "UI 字体必须完整显示中文: " + uiFont);
            assertEquals(-1, uiBold.canDisplayUpTo(sampleChinese), "UI 粗体必须完整显示中文: " + uiBold);
            assertEquals(-1, termFont.canDisplayUpTo(sampleChinese), "终端等宽字体必须完整显示中文（避免表格/日志出现 □□□）: " + termFont);
            assertEquals(-1, termBold.canDisplayUpTo(sampleChinese), "终端粗体必须完整显示中文: " + termBold);
            assertEquals(-1, uiFont.canDisplayUpTo(sampleSymbols), "Windows UI 复合字体应完整支持状态符号: " + uiFont);
            assertEquals(-1, termFont.canDisplayUpTo(sampleSymbols), "Windows 终端复合字体应完整支持状态符号: " + termFont);
        }
    }

    @Test
    @DisplayName("问题1：PlaybookPanel 步骤表各列字体支持中文且 Windows 本地命令解码字符集正确")
    void testPlaybookPanelTableFontsAndLocalCommandCharset() throws Exception {
        File pbFile = tempDir.resolve("playbooks.json").toFile();
        JsonPlaybookRepository repo = new JsonPlaybookRepository(pbFile);
        PlaybookExecutionEngine engine = new PlaybookExecutionEngine();

        SwingUtilities.invokeAndWait(() -> {
            PlaybookPanel panel = new PlaybookPanel(null, repo, engine);
            JTable stepsTable = findFirstTable(panel);
            assertNotNull(stepsTable, "PlaybookPanel 必须包含步骤表格");
            assertTrue(stepsTable.getRowCount() > 0, "默认模板剧本应包含预置步骤");

            Component nameCell = stepsTable.prepareRenderer(stepsTable.getCellRenderer(0, 1), 0, 1);
            Component cmdCell = stepsTable.prepareRenderer(stepsTable.getCellRenderer(0, 2), 0, 2);
            assertNotNull(nameCell.getFont(), "名称列字体不能为空");
            assertNotNull(cmdCell.getFont(), "命令列字体不能为空");
            if (WindowsWindowUtils.isWindows()) {
                assertEquals(-1, nameCell.getFont().canDisplayUpTo("检查系统运行时间与平均负载"),
                        "Windows 名称列复合字体必须完整支持中文渲染");
                assertEquals(-1, cmdCell.getFont().canDisplayUpTo("echo 中文日志"),
                        "Windows 命令列复合字体必须完整支持中文与命令混排");
            }
        });

        assertEquals(StandardCharsets.UTF_8, PlaybookPanel.resolveLocalCommandCharset(false),
                "macOS/Linux 本地命令输出必须保持 UTF-8");
        Charset winCharset = PlaybookPanel.resolveLocalCommandCharset(true);
        assertNotNull(winCharset, "Windows 本地命令输出字符集不能为空");
    }

    @Test
    @DisplayName("问题2：窗口拉伸、最大化与缩小还原时，底栏右侧图标区始终钳制在可视边界内绝不越界隐藏")
    void testStatusBarRightIconsNeverClippedAcrossWindowResizes() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JPanel host = new JPanel(new BorderLayout());
            JPanel fakeCenter = new JPanel();
            fakeCenter.setBorder(new EmptyBorder(0, 4, 4, 4));
            host.add(fakeCenter, BorderLayout.CENTER);

            StatusBarPanel statusBar = new StatusBarPanel(null);
            host.add(statusBar, BorderLayout.SOUTH);

            // 模拟窗口依次在宽屏最大化 -> 缩小 -> 极窄 -> 再放大之间剧烈切换
            int[] testWidths = {1920, 1280, 960, 640, 320, 1440, 1920, 800};
            for (int w : testWidths) {
                statusBar.setBounds(0, 700, w, 24);
                statusBar.doLayout();

                JPanel rightBox = statusBar.getRightBox();
                assertNotNull(rightBox, "rightBox 不能为空");
                assertTrue(rightBox.getWidth() > 0, "底栏图标区宽度必须大于 0 (width=" + w + ")");
                assertTrue(rightBox.getHeight() > 0, "底栏图标区高度必须大于 0 (width=" + w + ")");
                assertTrue(rightBox.getX() >= 0, "rightBox X 不得小于 0 (width=" + w + ", x=" + rightBox.getX() + ")");
                assertTrue(rightBox.getX() + rightBox.getWidth() <= w,
                        "rightBox 右边界绝不能超出底栏可视宽度 (width=" + w + ", right=" + (rightBox.getX() + rightBox.getWidth()) + ")");
                assertTrue(rightBox.getY() >= 0 && rightBox.getY() + rightBox.getHeight() <= 24,
                        "rightBox Y 坐标必须严格位于底栏高度内");
            }
        });
    }

    @Test
    @DisplayName("问题3：默认 app_config.json 不再硬编码 /usr/bin/git，且 Windows 遇到历史 /usr/bin/git 自动探测本机 Git")
    void testDefaultConfigAndCrossPlatformGitAutoFallback() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/json/app_config.json")) {
            assertNotNull(in, "必须存在默认 app_config.json 资源");
            String content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            AppConfig defaultCfg = new Gson().fromJson(content, AppConfig.class);
            assertNotNull(defaultCfg.getCloudSync());
            assertTrue(defaultCfg.getCloudSync().getGitExecutablePath().isBlank(),
                    "默认模板 app_config.json 不应硬编码平台专属路径 /usr/bin/git");
        }

        GitEnvironmentService gitService = new GitEnvironmentService();
        if (WindowsWindowUtils.isWindows()) {
            assertTrue(GitEnvironmentService.isCrossPlatformDefaultGitPath("/usr/bin/git"),
                    "Windows 下必须识别 /usr/bin/git 为跨平台遗留默认路径");
            assertFalse(GitEnvironmentService.isCrossPlatformDefaultGitPath("/path/does/not/exist/git-fake-binary"),
                    "人为输入的非法路径不得被误判为跨平台默认路径");

            String detectedFromAuto = gitService.detectGitExecutable("");
            if (!detectedFromAuto.isBlank()) {
                String healed = gitService.detectGitExecutable("/usr/bin/git");
                assertFalse(healed.isBlank(), "Windows 下遇到遗留 /usr/bin/git 时必须自动回退探测到本机 Git");
                assertTrue(new File(healed).exists(), "自愈探测到的 Git 可执行文件必须真实存在");
            }
            assertEquals("", gitService.detectGitExecutable("/path/does/not/exist/git-fake-binary"),
                    "显式非法路径仍需返回空字符串以供界面诊断提示");
        }
    }

    @Test
    @DisplayName("问题3：首次配置模块化 Git 仓库（无 bovinishell-vault.json 且带历史 /usr/bin/git）拉取后立即导入并广播刷新")
    void testFirstTimeModularGitPullImportsDataAndBroadcastsRefresh() throws Exception {
        GitEnvironmentService gitService = new GitEnvironmentService();
        String gitPath = gitService.detectGitExecutable("");
        if (gitPath.isBlank()) {
            return; // 无本机 Git 环境时跳过
        }

        // 1. 准备远端 bare 仓库：仅包含现代模块化 JSON 文件（sessions.json / project_management.json / playbooks.json），不含已废弃的 bovinishell-vault.json
        File bareRemote = tempDir.resolve("remote-modular.git").toFile();
        assertTrue(gitService.execGit(gitPath, null,
                List.of("init", "--bare", "-b", "main", bareRemote.getAbsolutePath()), 10).isSuccess());

        File seedDir = tempDir.resolve("seed-work").toFile();
        gitService.ensureRepository(gitPath, seedDir, bareRemote.getAbsolutePath(), "main");
        Files.writeString(new File(seedDir, "project_management.json").toPath(),
                "[\"default\",\"生产集群\"]\n", StandardCharsets.UTF_8);
        Files.writeString(new File(seedDir, "sessions.json").toPath(),
                "[{\"id\":\"s-win-1\",\"name\":\"生产网关\",\"host\":\"10.20.30.40\",\"port\":22,\"username\":\"root\",\"folder\":\"生产集群\",\"protocol\":\"SSH\"}]\n",
                StandardCharsets.UTF_8);
        Files.writeString(new File(seedDir, "playbooks.json").toPath(),
                "[{\"id\":\"pb-remote-1\",\"name\":\"远端巡检剧本\",\"description\":\"desc\",\"steps\":[{\"name\":\"步骤一\",\"command\":\"uptime\"}]}]\n",
                StandardCharsets.UTF_8);
        gitService.commitAllWorkingTreeChanges(gitPath, seedDir, "feat: modular sync data", "Tester", "tester@example.com");
        GitEnvironmentService.GitExecResult pushRes = gitService.push(gitPath, seedDir, "main");
        assertTrue(pushRes.isSuccess(), "seed push 失败: " + pushRes.getMergedOutput());

        // 2. 构造全新的本地设备栈，模拟 Windows 首次配置完成（故意保留遗留 /usr/bin/git 以验证端到端自愈）
        Path localAppDir = tempDir.resolve("fresh-win-device");
        Files.createDirectories(localAppDir);
        EventBusManager bus = new EventBusManager();
        JsonFileDataStorageService storage = new JsonFileDataStorageService(localAppDir.toString(), bus);
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        JsonSessionRepository sessionRepo = new JsonSessionRepository(storage);
        JsonProjectRepository projectRepo = new JsonProjectRepository(storage);
        JsonKeyRepository keyRepo = new JsonKeyRepository(storage);
        JsonCommandRepository commandRepo = new JsonCommandRepository(storage);
        JsonHistoryRepository historyRepo = new JsonHistoryRepository(storage);
        ConfigImportExportServiceImpl importExport = new ConfigImportExportServiceImpl(
                commandRepo, historyRepo, keyRepo, projectRepo, sessionRepo, storage, localAppDir.toString());
        SyncSnapshotAssembler assembler = new SyncSnapshotAssembler(
                commandRepo, historyRepo, keyRepo, projectRepo, sessionRepo,
                importExport, localAppDir.toString());

        Set<CloudSyncProvider> providers = Set.of(
                new GitNativeSyncProvider(gitService),
                new GitRepoContentsSyncProvider()
        );
        CloudSyncServiceImpl syncService = new CloudSyncServiceImpl(
                configRepo, assembler, providers, bus, gitService);

        AppConfig appCfg = configRepo.loadConfig();
        CloudSyncConfig syncCfg = appCfg.getCloudSync();
        syncCfg.setEnabled(true);
        syncCfg.setProviderTypeEnum(CloudSyncProviderType.GIT_NATIVE);
        syncCfg.setGitRemoteUrl(bareRemote.getAbsolutePath());
        syncCfg.setRepoBranch("main");
        syncCfg.setGitLocalRepoDir(localAppDir.toString());
        if (WindowsWindowUtils.isWindows()) {
            syncCfg.setGitExecutablePath("/usr/bin/git");
        }
        configRepo.saveConfig(appCfg);

        AtomicBoolean gitSyncEventFired = new AtomicBoolean(false);
        bus.doSubscribe(LocalDataSavedEvent.class, evt -> {
            if (evt != null && "GitSync".equals(evt.getFileName())) {
                gitSyncEventFired.set(true);
            }
        }, EventBusManager.ThreadMode.BACKGROUND);

        // 3. 模拟设置页点击「确定/应用」后的首次同步（allowSilentUpload = false）
        SyncResult res = syncService.syncSmart(info -> ConflictResolution.CANCEL, false);
        assertTrue(res.success(), "首次模块化 Git 拉取必须成功: " + res.errorMessage());
        assertEquals(SyncResult.ActionType.PULLED, res.actionType(),
                "远端存在模块化数据时必须返回 PULLED，而非误报无同步记录");
        assertTrue(gitSyncEventFired.get(), "拉取模块化数据后必须广播 LocalDataSavedEvent(GitSync) 触发全界面刷新");

        List<SessionConfig> pulledSessions = sessionRepo.findAll();
        assertEquals(1, pulledSessions.size(), "拉取后会话仓储必须立即包含远端会话");
        assertEquals("生产网关", pulledSessions.getFirst().getName());

        List<String> pulledProjects = projectRepo.findAll();
        assertTrue(pulledProjects.contains("生产集群"), "拉取后工程列表必须立即包含远端工程");

        JsonPlaybookRepository pulledPbRepo = new JsonPlaybookRepository(localAppDir.resolve("playbooks.json").toFile());
        List<Playbook> pulledPlaybooks = pulledPbRepo.getAll();
        assertTrue(pulledPlaybooks.stream().anyMatch(pb -> "远端巡检剧本".equals(pb.getName())),
                "拉取后剧本文件必须落盘并可被仓储立即加载");
    }

    private static JTable findFirstTable(Component root) {
        if (root instanceof JTable table) {
            return table;
        }
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                JTable found = findFirstTable(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
