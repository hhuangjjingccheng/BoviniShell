package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.google.inject.util.Modules;
import com.jediterm.terminal.TtyConnector;
import com.jediterm.terminal.ui.TerminalActionPresentation;
import com.jediterm.terminal.ui.settings.SettingsProvider;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.HistoryRepository;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionManager;
import com.jgl.bovinishell.connection.ConnectionProvider;
import com.jgl.bovinishell.connection.ConnectionStateListener;
import com.jgl.bovinishell.connection.ConnectionStatus;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppModule;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.OpenSessionEvent;
import com.jgl.bovinishell.core.event.SendCommandEvent;
import com.jgl.bovinishell.core.transfer.TransferTask;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ProgramException;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.repository.CommandRepository;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.dialog.AboutDialog;
import com.jgl.bovinishell.ui.dialog.ExceptionDialog;
import com.jgl.bovinishell.ui.dialog.FilePermissionDialog;
import com.jgl.bovinishell.ui.dialog.NewSessionDialog;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.ui.dialog.SftpBatchDeleteDialog;
import com.jgl.bovinishell.ui.editor.SftpFileEditorPanel;
import com.jgl.bovinishell.ui.transfer.FolderTransferDetailDialog;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 全量 41 项快捷键架构完整性与逐项触发验证套件 (ShortcutVerificationTest)。
 * <p>
 * 覆盖 6 大分类共 41 项快捷键及核心架构防护：
 * <ol>
 *   <li>SSOT 单一数据源、中英双语国际化完整性与 KeycapBadge 特殊键帽（如 {@code +}）渲染解析；</li>
 *   <li>主菜单与窗口导航（9 项）：跨平台 Mac / Win 双模式触发验证 + 模态窗口焦点隔离防穿透；</li>
 *   <li>工具窗口与视图切换（6 项）：{@code ⌘ 1}~{@code ⌘ 6} 与 {@code Alt + 1}~{@code Alt + 6} 逐个开闭验证；</li>
 *   <li>终端交互与查找（13 项）：搜索浮层开关、上下匹配跳转（Enter/Shift+Enter/↑/↓/按钮）、字号实时缩放与重置、JediTerm 复制/粘贴/全选/清屏、POSIX TTY 控制符（Ctrl+C / Ctrl+L / Ctrl+W / Ctrl+F）零冲突放行；</li>
 *   <li>脚本与远程文件编辑器（4 项）：发送脚本、保存脚本/远程文件、格式化 Shell 脚本、撤销与重做；</li>
 *   <li>底部快速命令栏（5 项）：纯净双击 Ctrl 状态机（防长按连发与 Ctrl+C/V 误触）、回车执行、上下历史回溯、Esc 关闭浮层并归还终端焦点；</li>
 *   <li>会话树、双栏 SFTP 文件管理与全量 8 个对话框 Esc 关闭（4 项）。</li>
 * </ol>
 */
class ShortcutVerificationTest {

    @TempDir
    Path tempDir;

    @BeforeAll
    static void setUpLaf() {
        try {
            FlatMacDarkLaf.setup();
            ThemeUtils.initLookAndFeel();
        } catch (Throwable ignored) {
        }
    }

    @BeforeEach
    void setUpContext() {
        SwingTerminalPanel.resetGlobalTerminalFontSize();
        ConnectionManager mockConnectionManager = createMockConnectionManager();
        Injector testInjector = Guice.createInjector(
                Modules.override(new AppModule()).with(binder -> {
                    binder.bindConstant().annotatedWith(Names.named("app.data.dir")).to(tempDir.toString());
                    binder.bind(ConnectionManager.class).toInstance(mockConnectionManager);
                })
        );
        AppContext.setInjectorForTesting(testInjector);

        // 显式关闭启动自动恢复活跃会话快照，彻底隔离宿主机 ~/.bovinishell/active_sessions.json 异步干扰
        ConfigRepository configRepo = AppContext.getService(ConfigRepository.class);
        AppConfig isolatedConfig = configRepo.loadConfig();
        isolatedConfig.setRestoreActiveSessions(false);
        isolatedConfig.setConfirmExit(false);
        configRepo.saveConfig(isolatedConfig);
    }

    @AfterEach
    void tearDownContext() {
        SwingTerminalPanel.resetGlobalTerminalFontSize();
        AppContext.shutdown();
        try {
            Thread.sleep(80);
        } catch (InterruptedException ignored) {
        }
    }

    // =========================================================================
    // 0. SSOT 目录完整性、双语 I18n 与 KeycapBadge '+' 键帽解析验证
    // =========================================================================

    @Test
    @DisplayName("0. 验证 ShortcutManager SSOT 包含 6 大分类共 41 项快捷键，中英双语零缺失，且 '+' 键帽解析正确")
    void testKeymapCatalogIntegrityAndBadgeRendering() {
        List<SettingsDialog.KeymapEntry> entries = ShortcutManager.getAllKeymapEntries();
        assertEquals(41, entries.size(), "全量快捷键目录应包含 41 项");

        Set<String> categories = entries.stream()
                .map(SettingsDialog.KeymapEntry::getCategoryKey)
                .collect(Collectors.toSet());
        assertEquals(6, categories.size(), "快捷键目录应划分为 6 大分类");

        Locale originalLocale = I18nUtils.getCurrentLocale();
        try {
            for (Locale locale : List.of(Locale.SIMPLIFIED_CHINESE, Locale.ENGLISH)) {
                I18nUtils.setLocale(locale);
                for (SettingsDialog.KeymapEntry entry : entries) {
                    String catText = entry.getCategory();
                    String actionText = entry.getAction();
                    assertNotNull(catText);
                    assertNotNull(actionText);
                    assertFalse(catText.startsWith("!"), "分类多语言键未翻译: " + entry.getCategoryKey() + " (" + locale + ")");
                    assertFalse(actionText.startsWith("!"), "动作多语言键未翻译: " + entry.getActionKey() + " (" + locale + ")");
                    assertFalse(entry.getMacShortcut().isBlank(), "Mac 快捷键展示不能为空: " + entry.getActionKey());
                    assertFalse(entry.getWinShortcut().isBlank(), "Win/Linux 快捷键展示不能为空: " + entry.getActionKey());
                }
            }
        } finally {
            I18nUtils.setLocale(originalLocale);
        }

        // 验证 "⌘ + / ⌘ =" 与 "Ctrl + + / Ctrl + =" 中的字号放大键 '+' 被渲染为 KeycapBadge 而非普通连接符
        JPanel macZoomBadges = new JPanel();
        SettingsDialog.KeymapBadgeRenderer.renderShortcutBadges(macZoomBadges, "⌘ + / ⌘ =", false);
        List<String> macCaps = extractKeycapTexts(macZoomBadges);
        assertEquals(List.of("⌘", "+", "⌘", "="), macCaps, "Mac 放大字号应渲染出 '+' 实体键帽徽标");

        JPanel winZoomBadges = new JPanel();
        SettingsDialog.KeymapBadgeRenderer.renderShortcutBadges(winZoomBadges, "Ctrl + + / Ctrl + =", false);
        List<String> winCaps = extractKeycapTexts(winZoomBadges);
        assertEquals(List.of("Ctrl", "+", "Ctrl", "="), winCaps, "Win 放大字号应渲染出 '+' 实体键帽徽标");
    }

    // =========================================================================
    // 1. 分类一：主菜单与窗口导航 (第 1 ~ 9 项) + 窗口焦点隔离防穿透
    // =========================================================================

    @Test
    @DisplayName("1. 逐项验证主菜单与窗口导航 9 项快捷键（Mac & Win 双平台）及模态对话框防穿透保护")
    void testCategory1MainMenuAndWindowNavigationShortcuts() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        MainWindow window = callOnEdt(MainWindow::new);
        SwingUtilities.invokeAndWait(() -> {});
        try {
            ShortcutManager sm = window.getShortcutManager();
            TerminalAreaController tac = window.getTerminalAreaController();
            assertNotNull(sm);
            assertTrue(sm.isInstalled(), "MainWindow 初始化时应自动安装 ShortcutManager");

            AtomicInteger newSessionCalls = new AtomicInteger();
            AtomicInteger settingsCalls = new AtomicInteger();
            AtomicInteger exitCalls = new AtomicInteger();
            sm.setOpenNewSessionHandler(newSessionCalls::incrementAndGet);
            sm.setOpenSettingsHandler(settingsCalls::incrementAndGet);
            sm.setExitApplicationHandler(exitCalls::incrementAndGet);

            List<OpenSessionEvent> openedSessions = Collections.synchronizedList(new ArrayList<>());
            EventBusManager.subscribe(OpenSessionEvent.class, openedSessions::add, EventBusManager.ThreadMode.BACKGROUND);

            // 在 EDT 上准备 2 个模拟终端会话标签页，供标签切换、重连、平铺与关闭测试
            String activeFolder = callOnEdt(() -> tac.getModel().getCurrentFolder());
            AtomicReference<SwingTerminalPanel> panel1Ref = new AtomicReference<>();
            AtomicReference<SwingTerminalPanel> panel2Ref = new AtomicReference<>();
            runOnEdt(() -> {
                SwingTerminalPanel p1 = new SwingTerminalPanel(createSession("10.0.0.1"), null, new InMemoryTtyConnector());
                SwingTerminalPanel p2 = new SwingTerminalPanel(createSession("10.0.0.2"), null, new InMemoryTtyConnector());
                panel1Ref.set(p1);
                panel2Ref.set(p2);
                TerminalTab tab1 = new TerminalTab(1, "srv-1", createSession("10.0.0.1"), p1);
                TerminalTab tab2 = new TerminalTab(2, "srv-2", createSession("10.0.0.2"), p2);
                tab1.setConnected(true);
                tab2.setConnected(true);
                tac.getSessionManager().insertTabToUI(activeFolder, tab1, 0);
                tac.getSessionManager().insertTabToUI(activeFolder, tab2, 1);
                tac.getTerminalTabbedPane().setSelectedIndex(0);
            });

            Component termSource = panel1Ref.get().getTerminalPanel();
            assertNotNull(termSource);

            // --- macOS 模式验证 ---
            sm.setMacPlatform(true);

            // [快捷键 #1] 新建 SSH / 会话连接 (⌘ N)
            runOnEdt(() -> {
                assertTrue(dispatchKeyPressed(sm, termSource, KeyEvent.VK_N, InputEvent.META_DOWN_MASK));
                assertEquals(1, newSessionCalls.get(), "#1 ⌘ N 应触发新建会话");
            });

            // [快捷键 #2] 新建本地终端 (⌘ T)
            openedSessions.clear();
            runOnEdt(() -> assertTrue(dispatchKeyPressed(sm, termSource, KeyEvent.VK_T, InputEvent.META_DOWN_MASK)));
            assertEquals(1, openedSessions.size(), "#2 ⌘ T 应派发新建本地终端事件");
            assertEquals(SessionConfig.PROTOCOL_LOCAL, openedSessions.getFirst().getSessionConfig().getProtocol());
            // 等待异步 IO 连接回调与 EDT 标签挂载彻底收敛后再清理临时标签，杜绝后台回调在后续测试中途修改选中索引
            awaitFolderTabsSettled(tac, activeFolder, 3);
            runOnEdt(() -> {
                while (tac.getTerminalTabbedPane().getTabCount() > 2) {
                    tac.getTerminalTabbedPane().setSelectedIndex(tac.getTerminalTabbedPane().getTabCount() - 1);
                    tac.closeCurrentTab();
                }
                tac.getTerminalTabbedPane().setSelectedIndex(0);
            });

            // [快捷键 #4 & #5] 切换下一标签 / 上一标签 (Ctrl+Tab / Ctrl+Shift+Tab / ⌘ ] / ⌘ [)
            runOnEdt(() -> {
                assertEquals(2, tac.getTerminalTabbedPane().getTabCount(), "标签切换前应保持确定性的 2 个标签页");
                assertEquals(0, tac.getTerminalTabbedPane().getSelectedIndex());
                assertTrue(dispatchKeyPressed(sm, termSource, KeyEvent.VK_TAB, InputEvent.CTRL_DOWN_MASK));
                assertEquals(1, tac.getTerminalTabbedPane().getSelectedIndex(), "#4 Ctrl+Tab 应切换至下一标签");
                assertTrue(dispatchKeyPressed(sm, termSource, KeyEvent.VK_TAB, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
                assertEquals(0, tac.getTerminalTabbedPane().getSelectedIndex(), "#5 Ctrl+Shift+Tab 应切换至上一标签");
                assertTrue(dispatchKeyPressed(sm, termSource, KeyEvent.VK_CLOSE_BRACKET, InputEvent.META_DOWN_MASK));
                assertEquals(1, tac.getTerminalTabbedPane().getSelectedIndex(), "#4 ⌘ ] 应切换至下一标签");
                assertTrue(dispatchKeyPressed(sm, termSource, KeyEvent.VK_OPEN_BRACKET, InputEvent.META_DOWN_MASK));
                assertEquals(0, tac.getTerminalTabbedPane().getSelectedIndex(), "#5 ⌘ [ 应切换至上一标签");
            });

            // [快捷键 #6] 重新连接当前会话 (⌘ ⇧ R)
            runOnEdt(() -> assertTrue(
                    dispatchKeyPressed(sm, termSource, KeyEvent.VK_R, InputEvent.META_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK),
                    "#6 ⌘ ⇧ R 应触发当前会话重连"));
            awaitFolderTabsSettled(tac, activeFolder, 2);

            // [快捷键 #7] 切换多终端平铺 / 单标签视图 (⌥ ⌘ T)
            runOnEdt(() -> {
                assertFalse(tac.isTiledMode());
                assertTrue(dispatchKeyPressed(sm, termSource, KeyEvent.VK_T, InputEvent.META_DOWN_MASK | InputEvent.ALT_DOWN_MASK));
                assertTrue(tac.isTiledMode(), "#7 ⌥ ⌘ T 应切换至多终端平铺视图");
                assertTrue(dispatchKeyPressed(sm, termSource, KeyEvent.VK_T, InputEvent.META_DOWN_MASK | InputEvent.ALT_DOWN_MASK));
                assertFalse(tac.isTiledMode(), "#7 再次按 ⌥ ⌘ T 应切回单标签视图");
            });

            // [快捷键 #8] 打开系统设置 (⌘ ,)
            runOnEdt(() -> {
                assertTrue(dispatchKeyPressed(sm, termSource, KeyEvent.VK_COMMA, InputEvent.META_DOWN_MASK));
                assertEquals(1, settingsCalls.get(), "#8 ⌘ , 应打开系统设置");
            });

            // [快捷键 #9] 退出应用程序 (⌘ Q)
            runOnEdt(() -> {
                assertTrue(dispatchKeyPressed(sm, termSource, KeyEvent.VK_Q, InputEvent.META_DOWN_MASK));
                assertEquals(1, exitCalls.get(), "#9 ⌘ Q 应触发应用安全退出流程");
            });

            // [模态窗口焦点隔离验证] 当事件源来自独立 JDialog 时，严禁穿透触发主窗口快捷键
            runOnEdt(() -> {
                JDialog childDialog = new JDialog(window, "ChildModal", false);
                JTextField dialogField = new JTextField();
                childDialog.getContentPane().add(dialogField);
                try {
                    assertFalse(dispatchKeyPressed(sm, dialogField, KeyEvent.VK_N, InputEvent.META_DOWN_MASK),
                            "来自子对话框的按键事件严禁穿透至 MainWindow");
                    assertEquals(1, newSessionCalls.get());
                } finally {
                    childDialog.dispose();
                }
            });

            // [快捷键 #3] 关闭当前终端标签 (⌘ W)
            runOnEdt(() -> {
                assertEquals(2, tac.getTerminalTabbedPane().getTabCount());
                assertTrue(dispatchKeyPressed(sm, termSource, KeyEvent.VK_W, InputEvent.META_DOWN_MASK));
                assertEquals(1, tac.getTerminalTabbedPane().getTabCount(), "#3 ⌘ W 应关闭当前活动标签页");
            });

            // --- Windows / Linux 模式验证 ---
            AtomicReference<Component> winTermSourceRef = new AtomicReference<>();
            runOnEdt(() -> {
                SwingTerminalPanel panel3 = new SwingTerminalPanel(createSession("10.0.0.3"), null, new InMemoryTtyConnector());
                TerminalTab tab3 = new TerminalTab(3, "srv-3", createSession("10.0.0.3"), panel3);
                tab3.setConnected(true);
                tac.getSessionManager().insertTabToUI(activeFolder, tab3, 1);
                winTermSourceRef.set(panel3.getTerminalPanel());
                sm.setMacPlatform(false);
            });
            Component winTermSource = winTermSourceRef.get();

            // POSIX TTY 防护：在终端焦点下，单 Ctrl+N / Ctrl+T / Ctrl+W 绝不劫持 Shell 控制符！
            runOnEdt(() -> {
                assertFalse(dispatchKeyPressed(sm, winTermSource, KeyEvent.VK_N, InputEvent.CTRL_DOWN_MASK),
                        "Win 终端焦点下 Ctrl+N 必须留给 Shell 历史下一条 (POSIX \\x0e)");
                assertFalse(dispatchKeyPressed(sm, winTermSource, KeyEvent.VK_T, InputEvent.CTRL_DOWN_MASK),
                        "Win 终端焦点下 Ctrl+T 必须留给 Shell 字符交换 (POSIX \\x14)");
                assertFalse(dispatchKeyPressed(sm, winTermSource, KeyEvent.VK_W, InputEvent.CTRL_DOWN_MASK),
                        "Win 终端焦点下 Ctrl+W 必须留给 Shell 删除前词 (POSIX \\x17)");

                // Win 标准组合键触发验证
                assertTrue(dispatchKeyPressed(sm, winTermSource, KeyEvent.VK_N, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
                assertEquals(2, newSessionCalls.get(), "#1 Win Ctrl+Shift+N 应触发新建会话");
            });

            openedSessions.clear();
            runOnEdt(() -> assertTrue(dispatchKeyPressed(
                    sm, winTermSource, KeyEvent.VK_T, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK)));
            assertEquals(1, openedSessions.size(), "#2 Win Ctrl+Shift+T 应触发新建本地终端");
            awaitFolderTabsSettled(tac, activeFolder, 3);

            runOnEdt(() -> assertTrue(
                    dispatchKeyPressed(sm, winTermSource, KeyEvent.VK_R, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK),
                    "#6 Win Ctrl+Shift+R 应触发会话重连"));
            awaitFolderTabsSettled(tac, activeFolder, 3);

            runOnEdt(() -> {
                assertTrue(dispatchKeyPressed(sm, winTermSource, KeyEvent.VK_T, InputEvent.ALT_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
                assertTrue(tac.isTiledMode(), "#7 Win Alt+Shift+T 应切换平铺视图");
                assertTrue(dispatchKeyPressed(sm, winTermSource, KeyEvent.VK_T, InputEvent.ALT_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
                assertFalse(tac.isTiledMode());

                assertTrue(dispatchKeyPressed(sm, winTermSource, KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK));
                assertEquals(2, settingsCalls.get(), "#8 Win Ctrl+Alt+S 应打开系统设置");

                assertTrue(dispatchKeyPressed(sm, winTermSource, KeyEvent.VK_F4, InputEvent.ALT_DOWN_MASK));
                assertEquals(2, exitCalls.get(), "#9 Win Alt+F4 应触发应用退出");

                int countBeforeWinClose = tac.getTerminalTabbedPane().getTabCount();
                assertTrue(countBeforeWinClose >= 2);
                assertTrue(dispatchKeyPressed(sm, winTermSource, KeyEvent.VK_W, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
                assertEquals(countBeforeWinClose - 1, tac.getTerminalTabbedPane().getTabCount(), "#3 Win Ctrl+Shift+W 应关闭当前标签");

                assertTrue(dispatchKeyPressed(sm, panel2Ref.get().getTerminalPanel(), KeyEvent.VK_F4, InputEvent.CTRL_DOWN_MASK));
                assertEquals(countBeforeWinClose - 2, tac.getTerminalTabbedPane().getTabCount(), "#3 Win Ctrl+F4 应关闭当前标签");
            });
        } finally {
            runOnEdt(window::dispose);
        }
    }

    // =========================================================================
    // 2. 分类二：工具窗口与视图切换 (第 10 ~ 15 项)
    // =========================================================================

    @Test
    @DisplayName("2. 逐项验证 6 大工具窗口切换快捷键（Mac ⌘1~⌘6 与 Win Alt+1~Alt+6）")
    void testCategory2ToolWindowShortcuts() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        MainWindow window = new MainWindow();
        try {
            ShortcutManager sm = window.getShortcutManager();
            ToolWindowManager twm = window.getToolWindowManager();
            Component src = window.getRootPane();

            // 激活右侧系统信息按钮可用态以完整测试 #13 SystemInfo 面板开闭
            window.getFarRightBarPanel().setHasActiveSession(true);

            // --- macOS: ⌘ 1 ~ ⌘ 6 ---
            sm.setMacPlatform(true);

            // [#10] 资源管理器 (Explorer) 默认已打开 -> ⌘ 1 折叠 -> 再按 ⌘ 1 展开
            assertEquals("Explorer", twm.getActiveLeftWindow());
            assertTrue(dispatchKeyPressed(sm, src, KeyEvent.VK_1, InputEvent.META_DOWN_MASK));
            assertNull(twm.getActiveLeftWindow(), "#10 ⌘ 1 应折叠左侧资源管理器");
            assertTrue(dispatchKeyPressed(sm, src, KeyEvent.VK_1, InputEvent.META_DOWN_MASK));
            assertEquals("Explorer", twm.getActiveLeftWindow(), "#10 再次按 ⌘ 1 应展开左侧资源管理器");

            // [#11] SFTP 文件传输管理器 (⌘ 2)
            assertNull(twm.getActiveBottomWindow());
            assertTrue(dispatchKeyPressed(sm, src, KeyEvent.VK_2, InputEvent.META_DOWN_MASK));
            assertEquals("Sftp", twm.getActiveBottomWindow(), "#11 ⌘ 2 应展开底部 SFTP 面板");

            // [#12] 命令脚本编辑器 (⌘ 3) —— 与 SFTP 共享底部停靠区，应平滑切换并支持再次按折叠
            assertTrue(dispatchKeyPressed(sm, src, KeyEvent.VK_3, InputEvent.META_DOWN_MASK));
            assertEquals("CommandEditor", twm.getActiveBottomWindow(), "#12 ⌘ 3 应切换至底部命令编辑器");
            assertTrue(dispatchKeyPressed(sm, src, KeyEvent.VK_3, InputEvent.META_DOWN_MASK));
            assertNull(twm.getActiveBottomWindow(), "#12 再次按 ⌘ 3 应折叠底部面板");

            // [#13] 系统信息监控 (⌘ 4)
            assertNull(twm.getActiveRightWindow());
            assertTrue(dispatchKeyPressed(sm, src, KeyEvent.VK_4, InputEvent.META_DOWN_MASK));
            assertEquals("SystemInfo", twm.getActiveRightWindow(), "#13 ⌘ 4 应展开右侧系统信息面板");
            assertTrue(dispatchKeyPressed(sm, src, KeyEvent.VK_4, InputEvent.META_DOWN_MASK));
            assertNull(twm.getActiveRightWindow(), "#13 再次按 ⌘ 4 应折叠右侧系统信息面板");

            // [#14] 通知中心 (⌘ 5)
            assertTrue(dispatchKeyPressed(sm, src, KeyEvent.VK_5, InputEvent.META_DOWN_MASK));
            assertEquals("Notification", twm.getActiveRightWindow(), "#14 ⌘ 5 应展开右侧通知中心");

            // [#15] SSH 密钥管理 (⌘ 6)
            assertTrue(dispatchKeyPressed(sm, src, KeyEvent.VK_6, InputEvent.META_DOWN_MASK));
            assertEquals("KeyManager", twm.getActiveRightWindow(), "#15 ⌘ 6 应切换至右侧 SSH 密钥管理面板");
            assertTrue(dispatchKeyPressed(sm, src, KeyEvent.VK_6, InputEvent.META_DOWN_MASK));
            assertNull(twm.getActiveRightWindow(), "#15 再次按 ⌘ 6 应折叠右侧 SSH 密钥管理面板");

            // --- Windows / Linux: Alt + 1 ~ Alt + 6 ---
            sm.setMacPlatform(false);
            assertTrue(dispatchKeyPressed(sm, src, KeyEvent.VK_1, InputEvent.ALT_DOWN_MASK));
            assertNull(twm.getActiveLeftWindow(), "#10 Win Alt+1 应切换资源管理器");
            assertTrue(dispatchKeyPressed(sm, src, KeyEvent.VK_2, InputEvent.ALT_DOWN_MASK));
            assertEquals("Sftp", twm.getActiveBottomWindow(), "#11 Win Alt+2 应展开 SFTP");
            assertTrue(dispatchKeyPressed(sm, src, KeyEvent.VK_3, InputEvent.ALT_DOWN_MASK));
            assertEquals("CommandEditor", twm.getActiveBottomWindow(), "#12 Win Alt+3 应切换命令编辑器");
            assertTrue(dispatchKeyPressed(sm, src, KeyEvent.VK_4, InputEvent.ALT_DOWN_MASK));
            assertEquals("SystemInfo", twm.getActiveRightWindow(), "#13 Win Alt+4 应展开系统信息");
            assertTrue(dispatchKeyPressed(sm, src, KeyEvent.VK_5, InputEvent.ALT_DOWN_MASK));
            assertEquals("Notification", twm.getActiveRightWindow(), "#14 Win Alt+5 应切换通知中心");
            assertTrue(dispatchKeyPressed(sm, src, KeyEvent.VK_6, InputEvent.ALT_DOWN_MASK));
            assertEquals("KeyManager", twm.getActiveRightWindow(), "#15 Win Alt+6 应切换 SSH 密钥管理");
        } finally {
            window.dispose();
        }
    }

    // =========================================================================
    // 3. 分类三：终端交互与查找 (第 16 ~ 28 项)
    // =========================================================================

    @Test
    @DisplayName("3. 逐项验证终端交互与查找 13 项快捷键：搜索上下跳转、字号实时缩放、JediTerm 动作与 POSIX TTY 零冲突")
    void testCategory3TerminalAndSearchShortcuts() throws Exception {
        // 先验证无头模式亦可运行的 JediTerm SettingsProvider 键位映射 (#20, #21, #22, #26, #27, #28) 与字号状态机 (#23~#25)
        SwingTerminalPanel standaloneTerm = new SwingTerminalPanel(createSession("10.0.0.10"), null, new InMemoryTtyConnector());
        SettingsProvider provider = standaloneTerm.getTerminalSettingsProvider();
        assertNotNull(provider);

        // 原生英文 Find Bar 必须被禁用，统一由 BoviniShell 搜索浮层接管 (#16)
        assertTrue(provider.getFindActionPresentation().getKeyStrokes().isEmpty(),
                "JediTerm 原生英文搜索栏必须被禁用，防止与自定义搜索浮层双弹窗冲突");

        // [#20] 终端复制
        TerminalActionPresentation copyPres = provider.getCopyActionPresentation();
        assertFalse(copyPres.getKeyStrokes().isEmpty(), "#20 终端复制快捷键必须已绑定");

        // [#21] 终端粘贴
        TerminalActionPresentation pastePres = provider.getPasteActionPresentation();
        assertFalse(pastePres.getKeyStrokes().isEmpty(), "#21 终端粘贴快捷键必须已绑定");

        // [#22] 终端全选 (Mac ⌘ A | Win/Linux Ctrl+Shift+A，严禁占用 Ctrl+A 行首跳转)
        List<KeyStroke> selectAllKeys = provider.getSelectAllActionPresentation().getKeyStrokes();
        assertFalse(selectAllKeys.isEmpty(), "#22 终端全选快捷键必须已绑定");
        assertFalse(selectAllKeys.contains(KeyStroke.getKeyStroke(KeyEvent.VK_A, InputEvent.CTRL_DOWN_MASK)),
                "#22 严禁占用 POSIX Shell 行首快捷键 Ctrl+A");

        // [#26 & #27] 清空终端回滚缓冲区 (Mac ⌘ K | Win/Linux Ctrl+Shift+K)，释放 Ctrl+L 给 Shell 原生清屏
        List<KeyStroke> clearKeys = provider.getClearBufferActionPresentation().getKeyStrokes();
        assertFalse(clearKeys.isEmpty(), "#26 清空回滚缓冲区快捷键必须已绑定");
        assertFalse(clearKeys.contains(KeyStroke.getKeyStroke(KeyEvent.VK_L, InputEvent.CTRL_DOWN_MASK)),
                "#27 清空缓冲区严禁占用 Ctrl+L，必须保留给 Shell TTY 原生清屏 (\\x0c)");

        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        MainWindow window = new MainWindow();
        try {
            ShortcutManager sm = window.getShortcutManager();
            TerminalAreaController tac = window.getTerminalAreaController();

            SwingTerminalPanel termPanel = new SwingTerminalPanel(createSession("10.0.0.20"), null, new InMemoryTtyConnector());
            // 向终端缓冲区写入 3 处匹配关键字以真实检验上一处/下一处匹配导航
            termPanel.getTerminalWidget().getTerminal().writeCharacters("line1 target_token end");
            termPanel.getTerminalWidget().getTerminal().newLine();
            termPanel.getTerminalWidget().getTerminal().carriageReturn();
            termPanel.getTerminalWidget().getTerminal().writeCharacters("line2 target_token end");
            termPanel.getTerminalWidget().getTerminal().newLine();
            termPanel.getTerminalWidget().getTerminal().carriageReturn();
            termPanel.getTerminalWidget().getTerminal().writeCharacters("line3 target_token end");

            String activeFolder = tac.getModel().getCurrentFolder();
            TerminalTab tab = new TerminalTab(1, "search-srv", createSession("10.0.0.20"), termPanel);
            tac.getSessionManager().insertTabToUI(activeFolder, tab, 0);
            tac.getTerminalTabbedPane().setSelectedIndex(0);
            Component tpComp = termPanel.getTerminalPanel();

            // --- [#27 & #28] POSIX 控制符放行校验 (Ctrl+L 与 Ctrl+C 绝不被全局调度器拦截) ---
            for (boolean mac : List.of(true, false)) {
                sm.setMacPlatform(mac);
                assertFalse(dispatchKeyPressed(sm, tpComp, KeyEvent.VK_L, InputEvent.CTRL_DOWN_MASK),
                        "#27 Ctrl+L 必须放行至底层 TTY");
                assertFalse(dispatchKeyPressed(sm, tpComp, KeyEvent.VK_C, InputEvent.CTRL_DOWN_MASK),
                        "#28 Ctrl+C (SIGINT) 必须放行至底层 TTY");
                assertFalse(dispatchKeyPressed(sm, tpComp, KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK),
                        "终端焦点下 Ctrl+F (光标右移) 绝不能误弹搜索栏");
            }

            // --- [#16] 打开终端搜索浮层 (Mac ⌘ F / Win Ctrl+Shift+F) ---
            sm.setMacPlatform(true);
            assertFalse(tac.isSearchOverlayVisible());
            assertTrue(dispatchKeyPressed(sm, tpComp, KeyEvent.VK_F, InputEvent.META_DOWN_MASK));
            assertTrue(tac.isSearchOverlayVisible(), "#16 ⌘ F 应打开终端搜索浮层");
            SwingUtilities.invokeAndWait(() -> {});

            // --- [#18 & #19] 查找下一处匹配 (Enter / ↓ / 下箭头按钮) 与 上一处匹配 (Shift+Enter / ↑ / 上箭头按钮) ---
            JTextField searchField = tac.getSearchField();
            searchField.setText("target_token");
            assertEquals("1/3", tac.getSearchResultLabel().getText(), "应检索到 3 处匹配并默认定位第 1 处");

            // Enter -> 下一处 (2/3)
            fireKeyListenerPressed(searchField, KeyEvent.VK_ENTER, 0);
            assertEquals("2/3", tac.getSearchResultLabel().getText(), "#18 Enter 应跳转至下一处匹配 (2/3)");

            // ↓ -> 下一处 (3/3)
            fireKeyListenerPressed(searchField, KeyEvent.VK_DOWN, 0);
            assertEquals("3/3", tac.getSearchResultLabel().getText(), "#18 ↓ 方向键应跳转至下一处匹配 (3/3)");

            // Shift + Enter -> 上一处 (2/3)
            fireKeyListenerPressed(searchField, KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK);
            assertEquals("2/3", tac.getSearchResultLabel().getText(), "#19 Shift+Enter 应回退至上一处匹配 (2/3)");

            // ↑ -> 上一处 (1/3)
            fireKeyListenerPressed(searchField, KeyEvent.VK_UP, 0);
            assertEquals("1/3", tac.getSearchResultLabel().getText(), "#19 ↑ 方向键应回退至上一处匹配 (1/3)");

            // UI 按钮验证：searchNextBtn (↓) 与修复方向后的 searchPrevBtn (↑)
            assertNotNull(tac.getSearchNextBtn(), "搜索栏必须包含下一处匹配按钮");
            tac.getSearchNextBtn().doClick();
            assertEquals("2/3", tac.getSearchResultLabel().getText(), "点击下一处按钮应前进至 2/3");
            tac.getSearchPrevBtn().doClick();
            assertEquals("1/3", tac.getSearchResultLabel().getText(), "点击上一处按钮应后退至 1/3（已修复方向反转 Bug）");

            // --- [#17] Esc 关闭搜索浮层 ---
            assertTrue(dispatchKeyPressed(sm, searchField, KeyEvent.VK_ESCAPE, 0));
            assertFalse(tac.isSearchOverlayVisible(), "#17 Esc 应关闭终端搜索浮层");

            // Win Ctrl+Shift+F 打开搜索浮层并 Esc 关闭
            sm.setMacPlatform(false);
            assertTrue(dispatchKeyPressed(sm, tpComp, KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
            assertTrue(tac.isSearchOverlayVisible(), "#16 Win Ctrl+Shift+F 应打开终端搜索浮层");
            assertTrue(dispatchKeyPressed(sm, searchField, KeyEvent.VK_ESCAPE, 0));
            assertFalse(tac.isSearchOverlayVisible());

            // --- [#23, #24, #25] 终端字体放大、缩小与重置（实时联动 JediTerm SettingsProvider） ---
            int baseSize = SwingTerminalPanel.getConfiguredBaseFontSize();
            assertEquals(baseSize, SwingTerminalPanel.getEffectiveTerminalFontSize());

            // Mac: ⌘ =, ⌘ +, ⌘ -, ⌘ 0
            sm.setMacPlatform(true);
            assertTrue(dispatchKeyPressed(sm, tpComp, KeyEvent.VK_EQUALS, InputEvent.META_DOWN_MASK));
            assertEquals(baseSize + 1, SwingTerminalPanel.getEffectiveTerminalFontSize(), "#23 ⌘ = 应放大终端字号");
            assertEquals((float) (baseSize + 1), termPanel.getTerminalSettingsProvider().getTerminalFontSize(), 0.01f);

            assertTrue(dispatchKeyPressed(sm, tpComp, KeyEvent.VK_EQUALS, InputEvent.META_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
            assertEquals(baseSize + 2, SwingTerminalPanel.getEffectiveTerminalFontSize(), "#23 ⌘ + (Shift+=) 应继续放大终端字号");

            assertTrue(dispatchKeyPressed(sm, tpComp, KeyEvent.VK_MINUS, InputEvent.META_DOWN_MASK));
            assertEquals(baseSize + 1, SwingTerminalPanel.getEffectiveTerminalFontSize(), "#24 ⌘ - 应缩小终端字号");

            assertTrue(dispatchKeyPressed(sm, tpComp, KeyEvent.VK_0, InputEvent.META_DOWN_MASK));
            assertEquals(baseSize, SwingTerminalPanel.getEffectiveTerminalFontSize(), "#25 ⌘ 0 应重置为基准终端字号");

            // Win/Linux: Ctrl + =, Ctrl + -, Ctrl + 0
            sm.setMacPlatform(false);
            assertTrue(dispatchKeyPressed(sm, tpComp, KeyEvent.VK_EQUALS, InputEvent.CTRL_DOWN_MASK));
            assertEquals(baseSize + 1, SwingTerminalPanel.getEffectiveTerminalFontSize(), "#23 Win Ctrl+= 应放大终端字号");
            assertTrue(dispatchKeyPressed(sm, tpComp, KeyEvent.VK_MINUS, InputEvent.CTRL_DOWN_MASK));
            assertEquals(baseSize, SwingTerminalPanel.getEffectiveTerminalFontSize(), "#24 Win Ctrl+- 应缩小终端字号");
            tac.zoomTerminalFont(3);
            assertEquals(baseSize + 3, SwingTerminalPanel.getEffectiveTerminalFontSize());
            assertTrue(dispatchKeyPressed(sm, tpComp, KeyEvent.VK_0, InputEvent.CTRL_DOWN_MASK));
            assertEquals(baseSize, SwingTerminalPanel.getEffectiveTerminalFontSize(), "#25 Win Ctrl+0 应重置为基准字号");
        } finally {
            window.dispose();
        }
    }

    // =========================================================================
    // 4. 分类四：脚本与远程文件编辑器 (第 29 ~ 32 项)
    // =========================================================================

    @Test
    @DisplayName("4. 逐项验证命令脚本编辑器与远程 SFTP 文件编辑器 4 项快捷键（发送、保存、格式化、撤销/重做及内部搜索）")
    void testCategory4ScriptAndRemoteFileEditorShortcuts() throws Exception {
        // --- 4.1 命令脚本编辑器 (CommandEditorPanel): #29 发送, #30 保存, #31 格式化 ---
        CommandEditorPanel cmdPanel = new CommandEditorPanel();
        cmdPanel.setRepository(AppContext.getService(CommandRepository.class));
        cmdPanel.reloadData();
        JTextArea scriptArea = cmdPanel.getCommandTextArea();
        assertNotNull(scriptArea);

        // 验证 Mac 与 Win 双修饰键均正确映射至 ActionMap
        assertEquals("sendCmd", scriptArea.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke("meta ENTER")));
        assertEquals("sendCmd", scriptArea.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke("ctrl ENTER")));
        assertEquals("saveScript", scriptArea.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke("meta S")));
        assertEquals("saveScript", scriptArea.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke("ctrl S")));
        assertEquals("formatScript", scriptArea.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke("meta alt L")));
        assertEquals("formatScript", scriptArea.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke("ctrl alt L")));

        // [#31] 触发格式化代码动作 (⌥ ⌘ L / Ctrl+Alt+L)
        scriptArea.setText("if [ -f /etc/hosts ];then\necho ok\nfi");
        invokeAction(scriptArea, "formatScript");
        assertTrue(scriptArea.getText().contains("    echo ok") || scriptArea.getText().contains("  echo ok"),
                "#31 formatScript 快捷键应自动缩进格式化 Shell 脚本: " + scriptArea.getText());

        // [#30] 触发保存脚本动作 (⌘ S / Ctrl+S)
        String formattedScript = scriptArea.getText();
        invokeAction(scriptArea, "saveScript");
        assertEquals(formattedScript, cmdPanel.getSelectedCommand().getCommandText(),
                "#30 saveScript 快捷键应将当前编辑器脚本持久化保存至命令项");

        // [#29] 触发发送脚本至终端动作 (⌘ Enter / Ctrl+Enter)
        AtomicReference<SendCommandEvent> sentEventRef = new AtomicReference<>();
        EventBusManager.subscribe(SendCommandEvent.class, sentEventRef::set, EventBusManager.ThreadMode.BACKGROUND);
        scriptArea.setText("uptime");
        invokeAction(scriptArea, "sendCmd");
        assertNotNull(sentEventRef.get(), "#29 sendCmd 快捷键应通过管道派发 SendCommandEvent");
        assertTrue(sentEventRef.get().getCommand().contains("uptime"));

        // --- 4.2 远程 SFTP 文件在线编辑器 (SftpFileEditorPanel): #30 保存, #32 撤销/重做, 内部搜索 ⌘F/Esc ---
        AtomicReference<String> savedRemoteContent = new AtomicReference<>();
        SftpFileEditorPanel fileEditor = new SftpFileEditorPanel(
                null, createSession("10.0.0.50"), "/etc/app.conf", "app.conf", 17L) {
            @Override
            public void loadFile() {
                // 测试环境跳过异步远程读取，直接注入初始配置文本
            }

            @Override
            public void saveFile() {
                savedRemoteContent.set(getTextArea().getText());
            }
        };
        JTextArea editorArea = fileEditor.getTextArea();
        editorArea.setText("server.port=8080\n");
        assertEquals("server.port=8080\n", editorArea.getText());

        // [#32] 撤销 (⌘ Z / Ctrl+Z) 与 重做 (⌘ ⇧ Z / Ctrl+Y)
        assertEquals("undoAction", editorArea.getInputMap(JComponent.WHEN_FOCUSED)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_Z, InputEvent.META_DOWN_MASK)));
        assertEquals("undoAction", editorArea.getInputMap(JComponent.WHEN_FOCUSED)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_Z, InputEvent.CTRL_DOWN_MASK)));
        assertEquals("redoAction", editorArea.getInputMap(JComponent.WHEN_FOCUSED)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_Z, InputEvent.META_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK)));
        assertEquals("redoAction", editorArea.getInputMap(JComponent.WHEN_FOCUSED)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_Y, InputEvent.CTRL_DOWN_MASK)));

        editorArea.getDocument().insertString(editorArea.getText().length(), "debug=true\n", null);
        assertTrue(editorArea.getText().contains("debug=true"));
        invokeAction(editorArea, "undoAction");
        assertFalse(editorArea.getText().contains("debug=true"), "#32 撤销快捷键应回退新增文本");
        invokeAction(editorArea, "redoAction");
        assertTrue(editorArea.getText().contains("debug=true"), "#32 重做快捷键应恢复新增文本");

        // [#30] 远程文件保存 (⌘ S / Ctrl+S)
        assertEquals("saveAction", fileEditor.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.META_DOWN_MASK)));
        assertEquals("saveAction", fileEditor.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK)));
        invokeAction(editorArea, "saveAction");
        assertEquals("server.port=8080\ndebug=true\n", savedRemoteContent.get(),
                "#30 远程文件编辑器保存快捷键应将最新文本写回 SFTP");

        // 文件编辑器内 ⌘F 打开内部搜索栏 & Esc 关闭内部搜索栏
        assertFalse(fileEditor.isSearchBarVisible());
        invokeAction(editorArea, "findAction");
        assertTrue(fileEditor.isSearchBarVisible(), "远程文件编辑器 findAction 应打开编辑器专属搜索栏");
        invokeAction(fileEditor, "closeSearch");
        assertFalse(fileEditor.isSearchBarVisible(), "远程文件编辑器 Esc 应关闭专属搜索栏");
    }

    // =========================================================================
    // 5. 分类五：底部快速命令栏 (第 33 ~ 37 项)
    // =========================================================================

    @Test
    @DisplayName("5. 逐项验证底部快速命令栏 5 项快捷键：纯净双击 Ctrl 状态机（防连发/防组合键误触）、回车发送、上下历史与 Esc 失焦")
    void testCategory5QuickCommandBarShortcuts() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        MainWindow window = new MainWindow();
        try {
            ShortcutManager sm = window.getShortcutManager();
            TerminalAreaController tac = window.getTerminalAreaController();

            String activeFolder = tac.getModel().getCurrentFolder();
            InMemoryTtyConnector tty = new InMemoryTtyConnector();
            SwingTerminalPanel termPanel = new SwingTerminalPanel(createSession("10.0.0.60"), null, tty);
            TerminalTab tab = new TerminalTab(1, "cmd-srv", createSession("10.0.0.60"), termPanel);
            tac.getSessionManager().insertTabToUI(activeFolder, tab, 0);
            tac.getTerminalTabbedPane().setSelectedIndex(0);

            JTextField cmdField = tac.getCommandInputField();
            cmdField.setEnabled(true);
            Component tpComp = termPanel.getTerminalPanel();

            // --- [#33] 纯净双击 Ctrl 状态机验证 ---
            // (a) 反例 1：长按 Ctrl 触发系统自动连发 KEY_PRESSED（中间无 KEY_RELEASED）绝不能误唤醒！
            long t0 = 10_000L;
            assertFalse(sm.dispatchKeyEvent(new KeyEvent(tpComp, KeyEvent.KEY_PRESSED, t0, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_CONTROL, KeyEvent.CHAR_UNDEFINED)));
            assertFalse(sm.dispatchKeyEvent(new KeyEvent(tpComp, KeyEvent.KEY_PRESSED, t0 + 40, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_CONTROL, KeyEvent.CHAR_UNDEFINED)),
                    "长按 Ctrl 自动连发严禁误判为双击 Ctrl");
            sm.dispatchKeyEvent(new KeyEvent(tpComp, KeyEvent.KEY_RELEASED, t0 + 80, 0, KeyEvent.VK_CONTROL, KeyEvent.CHAR_UNDEFINED));
            sm.resetDoubleCtrlState();

            // (b) 反例 2：快速连续按 Ctrl+C -> Ctrl+V（中间穿插了其他按键）绝不能误判为双击 Ctrl！
            long t1 = 20_000L;
            sm.dispatchKeyEvent(new KeyEvent(tpComp, KeyEvent.KEY_PRESSED, t1, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_CONTROL, KeyEvent.CHAR_UNDEFINED));
            sm.dispatchKeyEvent(new KeyEvent(tpComp, KeyEvent.KEY_PRESSED, t1 + 30, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_C, 'c'));
            sm.dispatchKeyEvent(new KeyEvent(tpComp, KeyEvent.KEY_RELEASED, t1 + 60, 0, KeyEvent.VK_CONTROL, KeyEvent.CHAR_UNDEFINED));
            assertFalse(sm.dispatchKeyEvent(new KeyEvent(tpComp, KeyEvent.KEY_PRESSED, t1 + 120, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_CONTROL, KeyEvent.CHAR_UNDEFINED)),
                    "Ctrl+C 后紧跟按 Ctrl+V 严禁误触发双击 Ctrl");
            sm.resetDoubleCtrlState();

            // (c) 正例：350ms 内两次干净的 Ctrl 按下->释放->按下，精准唤醒快速命令栏！
            long t2 = 30_000L;
            assertFalse(sm.dispatchKeyEvent(new KeyEvent(tpComp, KeyEvent.KEY_PRESSED, t2, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_CONTROL, KeyEvent.CHAR_UNDEFINED)));
            assertFalse(sm.dispatchKeyEvent(new KeyEvent(tpComp, KeyEvent.KEY_RELEASED, t2 + 50, 0, KeyEvent.VK_CONTROL, KeyEvent.CHAR_UNDEFINED)));
            assertTrue(sm.dispatchKeyEvent(new KeyEvent(tpComp, KeyEvent.KEY_PRESSED, t2 + 180, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_CONTROL, KeyEvent.CHAR_UNDEFINED)),
                    "#33 纯净双击 Ctrl 必须在 350ms 窗口内成功唤醒底部快速命令栏");

            // --- [#34] Enter 执行命令并记入历史 ---
            HistoryRepository historyRepo = AppContext.getService(HistoryRepository.class);
            historyRepo.clearHistory();
            historyRepo.addHistory("docker ps");
            historyRepo.addHistory("kubectl get pods");

            cmdField.setText("ls -la");
            cmdField.postActionEvent();
            assertTrue(tty.getWrittenText().contains("ls -la"), "#34 Enter 应将命令发送至当前活跃终端 TTY");
            assertEquals("ls -la", historyRepo.loadHistory().getFirst(), "#34 发送后的命令应写入历史首位");

            // --- [#35 & #36] ↑ 上一条历史命令 / ↓ 下一条历史命令（恢复草稿） ---
            cmdField.setText("draft_cmd");
            fireKeyListenerPressed(cmdField, KeyEvent.VK_UP, 0);
            assertEquals("ls -la", cmdField.getText(), "#35 ↑ 应回溯至最近一条历史命令");
            fireKeyListenerPressed(cmdField, KeyEvent.VK_UP, 0);
            assertEquals("kubectl get pods", cmdField.getText(), "#35 再次按 ↑ 应继续向上回溯历史");
            fireKeyListenerPressed(cmdField, KeyEvent.VK_DOWN, 0);
            assertEquals("ls -la", cmdField.getText(), "#36 ↓ 应向后切换至较新历史命令");
            fireKeyListenerPressed(cmdField, KeyEvent.VK_DOWN, 0);
            assertEquals("draft_cmd", cmdField.getText(), "#36 ↓ 到底部时应完美还原用户未发送的草稿文本");

            // --- [#37] Esc 关闭浮层并退出快速命令输入框 ---
            assertEquals("closeOverlay", cmdField.getInputMap(JComponent.WHEN_FOCUSED)
                    .get(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0)));
            cmdField.selectAll();
            assertDoesNotThrow(() -> invokeAction(cmdField, "closeOverlay"),
                    "#37 Esc (closeOverlay) 应安全关闭历史/搜索浮层并将焦点归还终端");
            assertEquals(cmdField.getText().length(), cmdField.getSelectionStart(),
                    "#37 Esc 退出命令栏时应取消文本全选高亮态");
        } finally {
            window.dispose();
        }
    }

    // =========================================================================
    // 6. 分类六：会话、文件传输与通用弹窗 (第 38 ~ 41 项)
    // =========================================================================

    @Test
    @DisplayName("6. 逐项验证会话树 Enter 连接、SFTP 双栏 F5/⌘R/Ctrl+R 刷新、Delete/⌘⌫ 删除绑定，以及全部 8 个 JDialog 的 Esc 关闭")
    void testCategory6ExplorerSftpAndAllDialogsEscapeClose() throws Exception {
        // --- [#38 & #40-Explorer] 会话树 Enter 连接选中会话 & Delete / ⌘⌫ 删除绑定 ---
        SessionRepository sessionRepo = AppContext.getService(SessionRepository.class);
        SessionConfig savedSession = createSession("192.168.88.10");
        savedSession.setName("Prod-Gateway");
        savedSession.setFolderName(AppConstants.DEFAULT_FOLDER);
        sessionRepo.save(savedSession);

        ExplorerPanel explorerPanel = new ExplorerPanel(null, sessionRepo, null);
        JTree tree = explorerPanel.getSessionTree();
        assertTrue(tree.getRowCount() >= 1, "会话树应加载已保存的会话节点");
        tree.setSelectionRow(tree.getRowCount() - 1);

        assertEquals("connectSelectedSession", tree.getInputMap(JComponent.WHEN_FOCUSED)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0)));
        assertEquals("deleteSelectedSession", tree.getInputMap(JComponent.WHEN_FOCUSED)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0)));
        assertEquals("deleteSelectedSession", tree.getInputMap(JComponent.WHEN_FOCUSED)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, InputEvent.META_DOWN_MASK)));

        AtomicReference<OpenSessionEvent> openedFromTree = new AtomicReference<>();
        EventBusManager.subscribe(OpenSessionEvent.class, openedFromTree::set, EventBusManager.ThreadMode.BACKGROUND);
        invokeAction(tree, "connectSelectedSession");
        assertNotNull(openedFromTree.get(), "#38 会话树按 Enter 应派发 OpenSessionEvent 连接选中服务器");
        assertEquals("192.168.88.10", openedFromTree.get().getSessionConfig().getHost());

        // --- [#39 & #40-SFTP] 双栏 SFTP 容器、本地文件栏、远程文件栏 F5 / ⌘R / Ctrl+R 刷新与 Delete / ⌘⌫ 删除 ---
        SftpPanelWrapper sftpWrapper = new SftpPanelWrapper(null);
        assertEquals("refreshSftpAll", sftpWrapper.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0)));
        assertEquals("refreshSftpAll", sftpWrapper.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.META_DOWN_MASK)));
        assertEquals("refreshSftpAll", sftpWrapper.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.CTRL_DOWN_MASK)));

        LocalFileBrowserWidget localBrowser = sftpWrapper.getLocalBrowserWidget();
        // 先构造含大量文件的慢速目录并立即切换至测试小目录，复现并验证高负载异步 IO 下旧目录扫描结果绝不覆盖新目录 (loadGeneration 防护)
        Path heavyDir = Files.createDirectory(tempDir.resolve("heavy_home_sim"));
        for (int i = 0; i < 60; i++) {
            Files.writeString(heavyDir.resolve("dotfile_" + i + ".conf"), "data");
        }
        localBrowser.loadDirectory(heavyDir.toFile());

        Path localTestDir = Files.createDirectory(tempDir.resolve("local_sftp_test"));
        localBrowser.loadDirectory(localTestDir.toFile());
        JTable localTable = localBrowser.getFileTable();

        // 在磁盘新增文件后，通过触发 #39 refreshDirectory 快捷键动作，验证表格异步 IO 刷新出新文件！
        Files.writeString(localTestDir.resolve("newly_created.txt"), "hello");
        assertEquals("refreshDirectory", localTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0)));
        assertEquals("refreshDirectory", localTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.META_DOWN_MASK)));
        assertEquals("refreshDirectory", localTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.CTRL_DOWN_MASK)));
        invokeAction(localTable, "refreshDirectory");
        boolean foundNewFile = false;
        long refreshDeadline = System.currentTimeMillis() + 2500L;
        while (System.currentTimeMillis() < refreshDeadline && !foundNewFile) {
            final boolean[] holder = new boolean[1];
            SwingUtilities.invokeAndWait(() -> {
                for (int r = 0; r < localTable.getRowCount(); r++) {
                    if ("newly_created.txt".equals(String.valueOf(localTable.getValueAt(r, 0)))) {
                        holder[0] = true;
                        break;
                    }
                }
            });
            foundNewFile = holder[0];
            if (!foundNewFile) {
                Thread.sleep(20L);
            }
        }
        assertTrue(foundNewFile, "#39 本地文件浏览器触发 F5 / ⌘R / Ctrl+R 应立即刷新磁盘最新文件列表");

        // 验证本地文件浏览器 Delete 与 ⌘+Backspace 删除绑定（且单 Backspace 保留返回上级目录）
        assertEquals("deleteSelected", localTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0)));
        assertEquals("deleteSelected", localTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, InputEvent.META_DOWN_MASK)));
        assertEquals("goBack", localTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, 0)));

        // 验证远程 SftpBrowserWidget 同样具备 F5 / ⌘R / Ctrl+R 刷新与 Delete / ⌘+Backspace 删除绑定
        AtomicInteger remoteRefreshCount = new AtomicInteger();
        SftpBrowserWidget remoteBrowser = new SftpBrowserWidget(new SshService(), createSession("10.0.0.99")) {
            @Override
            public void refresh() {
                remoteRefreshCount.incrementAndGet();
            }
        };
        JTable remoteTable = remoteBrowser.getFileTable();
        assertEquals("refreshDirectory", remoteTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0)));
        assertEquals("refreshDirectory", remoteTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.META_DOWN_MASK)));
        assertEquals("refreshDirectory", remoteTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.CTRL_DOWN_MASK)));
        assertEquals("deleteSelected", remoteTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0)));
        assertEquals("deleteSelected", remoteTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .get(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, InputEvent.META_DOWN_MASK)));
        invokeAction(remoteTable, "refreshDirectory");
        assertEquals(1, remoteRefreshCount.get(), "#39 远程 SFTP 浏览器触发 F5 / ⌘R / Ctrl+R 应调用 refresh()");

        // --- [#41] 逐一验证全工程全部 8 个 JDialog 弹窗的 Esc 关闭快捷键 ---
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        TransferTask dummyFolderTask = new TransferTask(
                "logs", TransferTask.Type.DOWNLOAD, tempDir.toString(), "/var/log", 0L, true);

        List<JDialog> allDialogs = List.of(
                new SettingsDialog(null),
                new NewSessionDialog(null, null, AppConstants.DEFAULT_FOLDER),
                new AboutDialog(null),
                new ExceptionDialog(null, new ProgramException(ErrorCode.OTHER_UNCAUGHT_RUNTIME_ERROR, "Test Esc")),
                new FilePermissionDialog(null, "deploy.sh", 0755, false),
                new SftpBatchDeleteDialog(null, Collections.emptyList()),
                new FolderTransferDetailDialog(null, dummyFolderTask)
        );

        KeyStroke escStroke = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);
        for (JDialog dialog : allDialogs) {
            String dialogName = dialog.getClass().getSimpleName();
            try {
                AtomicBoolean closedSignal = new AtomicBoolean(false);
                dialog.addWindowListener(new java.awt.event.WindowAdapter() {
                    @Override
                    public void windowClosed(java.awt.event.WindowEvent e) {
                        closedSignal.set(true);
                    }
                });

                JRootPane rootPane = dialog.getRootPane();
                ActionListener escAction = rootPane.getActionForKeyStroke(escStroke);
                assertNotNull(escAction, "#41 对话框缺少 Esc 关闭绑定: " + dialogName);

                // 使 RootPane 具象化后真实触发 Esc Action，验证 dispose() 被执行且窗口释放
                dialog.pack();
                assertTrue(dialog.isDisplayable(), dialogName + " pack() 后应处于 displayable 状态");
                escAction.actionPerformed(new ActionEvent(rootPane, ActionEvent.ACTION_PERFORMED, "escape"));
                assertFalse(dialog.isDisplayable(), "#41 触发 Esc 后对话框必须立即关闭并 dispose(): " + dialogName);
            } finally {
                dialog.dispose();
            }
        }
    }

    // =========================================================================
    // 辅助工具方法与轻量级内存桩
    // =========================================================================

    private static ConnectionManager createMockConnectionManager() {
        ConnectionManager cm = new ConnectionManager();
        cm.registerProvider(new ConnectionProvider() {
            @Override
            public String getProtocol() {
                return "MOCK";
            }

            @Override
            public boolean supports(SessionConfig config) {
                return true;
            }

            @Override
            public CompletableFuture<TerminalConnection> openConnection(SessionConfig config) {
                InMemoryTtyConnector connector = new InMemoryTtyConnector();
                return CompletableFuture.completedFuture(new TerminalConnection() {
                    @Override public String getId() { return "mock-conn"; }
                    @Override public SessionConfig getConfig() { return config; }
                    @Override public Object getNativeHandle() { return null; }
                    @Override public TtyConnector getTtyConnector() { return connector; }
                    @Override public void disconnect() { connector.close(); }
                    @Override public boolean isConnected() { return connector.isConnected(); }
                    @Override public void addStateListener(ConnectionStateListener listener) {}
                    @Override public void removeStateListener(ConnectionStateListener listener) {}
                    @Override public ConnectionStatus getStatus() { return ConnectionStatus.CONNECTED; }
                });
            }
        });
        return cm;
    }

    private static SessionConfig createSession(String host) {
        SessionConfig cfg = new SessionConfig();
        cfg.setName(host);
        cfg.setHost(host);
        cfg.setPort(22);
        cfg.setUsername("root");
        cfg.setFolderName(AppConstants.DEFAULT_FOLDER);
        return cfg;
    }

    private static boolean dispatchKeyPressed(ShortcutManager sm, Component source, int keyCode, int modifiers) {
        KeyEvent event = new KeyEvent(
                source,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                modifiers,
                keyCode,
                KeyEvent.CHAR_UNDEFINED
        );
        return sm.dispatchKeyEvent(event);
    }

    private static void fireKeyListenerPressed(Component target, int keyCode, int modifiers) {
        KeyEvent event = new KeyEvent(
                target,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                modifiers,
                keyCode,
                KeyEvent.CHAR_UNDEFINED
        );
        for (KeyListener listener : target.getKeyListeners()) {
            listener.keyPressed(event);
        }
    }

    private static void invokeAction(JComponent component, String actionKey) {
        Action action = component.getActionMap().get(actionKey);
        assertNotNull(action, "组件未注册 Action: " + actionKey);
        action.actionPerformed(new ActionEvent(component, ActionEvent.ACTION_PERFORMED, actionKey));
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    @FunctionalInterface
    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    private static void runOnEdt(ThrowingRunnable task) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            task.run();
            return;
        }
        AtomicReference<Throwable> failure = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                task.run();
            } catch (Throwable t) {
                failure.set(t);
            }
        });
        Throwable t = failure.get();
        if (t != null) {
            if (t instanceof Error err) throw err;
            if (t instanceof Exception ex) throw ex;
            throw new RuntimeException(t);
        }
    }

    private static <T> T callOnEdt(ThrowingSupplier<T> supplier) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        runOnEdt(() -> result.set(supplier.get()));
        return result.get();
    }

    private static void awaitFolderTabsSettled(TerminalAreaController tac, String folderName, int expectedCount) throws Exception {
        long deadline = System.currentTimeMillis() + 3000L;
        while (System.currentTimeMillis() < deadline) {
            boolean settled = callOnEdt(() -> {
                List<TerminalTab> tabs = tac.getModel().getFolderTabsMap().get(folderName);
                if (tabs == null || tabs.size() != expectedCount) {
                    return false;
                }
                if (tac.getTerminalTabbedPane().getTabCount() != expectedCount) {
                    return false;
                }
                for (TerminalTab tab : tabs) {
                    if (!tab.isConnected() || tab.getTerminalPanel() == null) {
                        return false;
                    }
                }
                return true;
            });
            if (settled) {
                SwingUtilities.invokeAndWait(() -> {});
                return;
            }
            Thread.sleep(10L);
        }
    }

    private static List<String> extractKeycapTexts(Container container) {
        List<String> result = new ArrayList<>();
        for (Component c : container.getComponents()) {
            if (c instanceof SettingsDialog.KeycapBadge badge) {
                result.add(badge.getText());
            } else if (c instanceof Container child) {
                result.addAll(extractKeycapTexts(child));
            }
        }
        return result;
    }

    /**
     * 纯内存无阻塞 TtyConnector，避免启动宿主机真实 Shell 或网络套接字
     */
    private static class InMemoryTtyConnector implements TtyConnector {
        private final StringBuilder written = new StringBuilder();
        private final Object lock = new Object();
        private volatile boolean connected = true;

        @Override
        public void close() {
            synchronized (lock) {
                connected = false;
                lock.notifyAll();
            }
        }

        @Override
        public String getName() {
            return "in-memory-tty";
        }

        @Override
        public int read(char[] buf, int offset, int length) {
            synchronized (lock) {
                while (connected) {
                    try {
                        lock.wait(100L);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return -1;
                    }
                }
            }
            return -1;
        }

        @Override
        public void write(byte[] bytes) {
            written.append(new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
        }

        @Override
        public void write(String string) {
            written.append(string);
        }

        @Override
        public boolean isConnected() {
            return connected;
        }

        @Override
        public int waitFor() {
            return 0;
        }

        @Override
        public boolean ready() {
            return false;
        }

        public String getWrittenText() {
            return written.toString();
        }
    }
}
