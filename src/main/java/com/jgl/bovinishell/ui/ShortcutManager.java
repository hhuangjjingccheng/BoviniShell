package com.jgl.bovinishell.ui;

import com.jediterm.terminal.ui.TerminalPanel;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent;
import com.jgl.bovinishell.core.event.OpenSessionEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.ui.editor.SftpFileEditorPanel;
import com.jgl.bovinishell.ui.remotedesktop.RemoteDesktopPanel;
import com.jgl.bovinishell.utils.MacWindowUtils;

import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * 全局快捷键调度与注册中心 (ShortcutManager - Single Source of Truth)
 * <p>
 * 核心架构职责：
 * <ul>
 *   <li><b>单一数据源 (SSOT)</b>：统一维护 6 大分类共 41 项快捷键元数据，驱动设置中心 Keymap 面板与工具栏提示；</li>
 *   <li><b>窗口焦点隔离</b>：严格校验事件源顶层窗口归属，彻底阻断模态弹窗（如设置、新建会话）打开时的快捷键穿透；</li>
 *   <li><b>POSIX TTY 零冲突路由</b>：在终端面板焦点下绝不劫持 Ctrl+C / Ctrl+L / Ctrl+W / Ctrl+F / Ctrl+R / Ctrl+D 等原生 Shell 控制符；</li>
 *   <li><b>纯净双击 Ctrl 状态机</b>：仅响应无组合键穿插、无长按自动连发的纯 Ctrl 双击唤醒底部快速命令栏。</li>
 * </ul>
 */
public class ShortcutManager implements KeyEventDispatcher {

    public static final long DOUBLE_CTRL_INTERVAL_MS = 350L;

    private final MainWindow mainWindow;
    private boolean macPlatform;
    private boolean installed = false;

    // 纯净双击 Ctrl 检测状态机
    private boolean ctrlDownClean = false;
    private long lastCleanCtrlReleaseTime = 0L;

    // 可插拔顶层动作处理器（默认绑定生产动作，支持自动化测试无阻塞断言）
    private Runnable openNewSessionHandler;
    private Runnable openSettingsHandler;
    private Runnable exitApplicationHandler;

    public ShortcutManager(MainWindow mainWindow) {
        this(mainWindow, MacWindowUtils.isMac());
    }

    public ShortcutManager(MainWindow mainWindow, boolean macPlatform) {
        this.mainWindow = mainWindow;
        this.macPlatform = macPlatform;
        this.openNewSessionHandler = () -> EventBusManager.post(new OpenNewSessionDialogEvent());
        this.openSettingsHandler = () -> SettingsDialog.showDialog(this.mainWindow);
        this.exitApplicationHandler = () -> {
            if (this.mainWindow != null) {
                this.mainWindow.handleWindowClosing();
            }
        };
    }

    /**
     * Headless 安全的跨平台主菜单修饰掩码获取方法
     */
    public static int getMenuShortcutMask() {
        if (GraphicsEnvironment.isHeadless()) {
            return MacWindowUtils.isMac() ? InputEvent.META_DOWN_MASK : InputEvent.CTRL_DOWN_MASK;
        }
        return Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
    }

    /**
     * 获取工具窗口切换快捷键提示后缀
     */
    public static String getToolWindowShortcutHint(int number) {
        return "";
    }

    /**
     * 安装全局键盘事件调度器
     */
    public void install() {
        if (!installed) {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(this);
            installed = true;
        }
    }

    /**
     * 卸载全局键盘事件调度器
     */
    public void uninstall() {
        if (installed) {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(this);
            installed = false;
        }
        resetDoubleCtrlState();
    }

    public boolean isInstalled() {
        return installed;
    }

    public boolean isMacPlatform() {
        return macPlatform;
    }

    public void setMacPlatform(boolean macPlatform) {
        this.macPlatform = macPlatform;
        resetDoubleCtrlState();
    }

    public void setOpenNewSessionHandler(Runnable handler) {
        this.openNewSessionHandler = handler != null ? handler : () -> EventBusManager.post(new OpenNewSessionDialogEvent());
    }

    public void setOpenSettingsHandler(Runnable handler) {
        this.openSettingsHandler = handler != null ? handler : () -> SettingsDialog.showDialog(this.mainWindow);
    }

    public void setExitApplicationHandler(Runnable handler) {
        this.exitApplicationHandler = handler != null ? handler : () -> {
            if (this.mainWindow != null) {
                this.mainWindow.handleWindowClosing();
            }
        };
    }

    public void resetDoubleCtrlState() {
        ctrlDownClean = false;
        lastCleanCtrlReleaseTime = 0L;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e == null || e.isConsumed() || mainWindow == null) {
            return false;
        }

        // 1. 顶层窗口归属隔离：若事件源于独立模态/非模态对话框，严禁穿透至主窗口
        Component src = e.getComponent();
        if (src != null) {
            Window srcWindow = (src instanceof Window w) ? w : SwingUtilities.getWindowAncestor(src);
            if (srcWindow != null && srcWindow != mainWindow) {
                resetDoubleCtrlState();
                return false;
            }
        }

        // 2. 纯净双击 Ctrl 状态机跟踪（唤醒底部快速命令栏）
        if (handleDoubleCtrlDetection(e)) {
            e.consume();
            return true;
        }

        if (e.getID() != KeyEvent.KEY_PRESSED) {
            return false;
        }

        TerminalAreaController tac = mainWindow.getTerminalAreaController();
        int code = e.getKeyCode();
        boolean ctrl = e.isControlDown();
        boolean meta = e.isMetaDown();
        boolean shift = e.isShiftDown();
        boolean alt = e.isAltDown();

        boolean inTerminal = isTerminalComponent(src);
        boolean inRemoteDesktop = isRemoteDesktopComponent(src);
        boolean inInteractiveSession = inTerminal || inRemoteDesktop;
        TerminalTab activeTab = tac != null ? tac.getActiveTab() : null;
        boolean inFileEditorTab = (activeTab != null && activeTab.isFileTab()) || isInsideFileEditor(src);

        // 3. Esc：关闭终端搜索浮层（若历史弹窗组件或远程桌面画布处于焦点，则放行给组件自身处理）
        if (code == KeyEvent.VK_ESCAPE && !ctrl && !meta && !alt && !shift) {
            if (!inFileEditorTab && !inRemoteDesktop && tac != null && tac.isSearchOverlayVisible() && !isInsideHistoryPopup(src, tac)) {
                tac.hideSearchOverlay();
                e.consume();
                return true;
            }
            return false;
        }

        // 4. 标签页前后切换：Ctrl + Tab / Ctrl + Shift + Tab，以及 macOS 原生 ⌘ ] / ⌘ [ (兼容 ⌘ ⇧ ] / ⌘ ⇧ [)
        if (code == KeyEvent.VK_TAB && ctrl && !alt && !meta) {
            if (tac != null) {
                if (shift) {
                    tac.selectPreviousTab();
                } else {
                    tac.selectNextTab();
                }
                e.consume();
                return true;
            }
        }
        if (macPlatform && meta && !ctrl && !alt) {
            if (code == KeyEvent.VK_CLOSE_BRACKET && tac != null) {
                tac.selectNextTab();
                e.consume();
                return true;
            }
            if (code == KeyEvent.VK_OPEN_BRACKET && tac != null) {
                tac.selectPreviousTab();
                e.consume();
                return true;
            }
        }

        // 5. 新建 SSH / 会话连接：Mac ⌘ N | Win/Linux Ctrl + Shift + N（非终端/远程桌面焦点兼容 Ctrl + N）
        if (code == KeyEvent.VK_N) {
            boolean matchNewSession = macPlatform
                    ? (meta && !ctrl && !alt && !shift)
                    : (ctrl && !meta && !alt && (shift || !inInteractiveSession));
            if (matchNewSession) {
                openNewSessionHandler.run();
                e.consume();
                return true;
            }
        }

        // 6. 新建本地终端：Mac ⌘ T | Win/Linux Ctrl + Shift + T
        if (code == KeyEvent.VK_T) {
            boolean matchNewLocal = macPlatform
                    ? (meta && !ctrl && !alt && !shift)
                    : (ctrl && shift && !alt && !meta);
            if (matchNewLocal) {
                openLocalTerminal(tac);
                e.consume();
                return true;
            }

            // 7. 切换多终端平铺/单标签排版：Mac ⌥ ⌘ T | Win/Linux Alt + Shift + T
            boolean matchToggleTiled = macPlatform
                    ? (meta && alt && !ctrl && !shift)
                    : (alt && shift && !ctrl && !meta);
            if (matchToggleTiled && tac != null) {
                tac.toggleArrangeMode();
                e.consume();
                return true;
            }
        }

        // 8. 关闭当前标签页：Mac ⌘ W | Win/Linux Ctrl + Shift + W 或 Ctrl + F4（非终端/远程桌面焦点或文件编辑标签兼容 Ctrl + W）
        if (code == KeyEvent.VK_W) {
            boolean matchCloseTab = macPlatform
                    ? (meta && !ctrl && !alt && !shift)
                    : (ctrl && !meta && !alt && (shift || !inInteractiveSession || inFileEditorTab));
            if (matchCloseTab && tac != null && tac.getActiveTab() != null) {
                tac.closeCurrentTab();
                e.consume();
                return true;
            }
        }
        if (!macPlatform && code == KeyEvent.VK_F4 && ctrl && !shift && !alt && !meta) {
            if (tac != null && tac.getActiveTab() != null) {
                tac.closeCurrentTab();
                e.consume();
                return true;
            }
        }

        // 9. 重新连接当前会话：Mac ⌘ ⇧ R | Win/Linux Ctrl + Shift + R
        if (code == KeyEvent.VK_R) {
            boolean matchReconnect = macPlatform
                    ? (meta && shift && !ctrl && !alt)
                    : (ctrl && shift && !alt && !meta);
            if (matchReconnect && tac != null && tac.getActiveTab() != null) {
                tac.reconnectCurrentSession();
                e.consume();
                return true;
            }
        }

        // 10. 打开系统设置：Mac ⌘ , | Win/Linux Ctrl + Alt + S
        if (macPlatform && code == KeyEvent.VK_COMMA && meta && !ctrl && !alt && !shift) {
            openSettingsHandler.run();
            e.consume();
            return true;
        }
        if (!macPlatform && code == KeyEvent.VK_S && ctrl && alt && !shift && !meta) {
            openSettingsHandler.run();
            e.consume();
            return true;
        }

        // 11. 退出应用程序：Mac ⌘ Q | Win/Linux Alt + F4
        if (macPlatform && code == KeyEvent.VK_Q && meta && !ctrl && !alt && !shift) {
            exitApplicationHandler.run();
            e.consume();
            return true;
        }
        if (!macPlatform && code == KeyEvent.VK_F4 && alt && !ctrl && !shift && !meta) {
            exitApplicationHandler.run();
            e.consume();
            return true;
        }

        // 12. 6 大工具窗口快速切换：Mac ⌘ 1 ~ ⌘ 6 | Win/Linux Alt + 1 ~ Alt + 6
        boolean matchToolModifier = macPlatform
                ? (meta && !ctrl && !alt && !shift)
                : (alt && !ctrl && !meta && !shift);
        if (matchToolModifier && code >= KeyEvent.VK_1 && code <= KeyEvent.VK_6) {
            dispatchToolWindowToggle(code - KeyEvent.VK_0);
            e.consume();
            return true;
        }

        // 13. 终端内容查找：Mac ⌘ F | Win/Linux Ctrl + Shift + F（非终端/远程桌面且非文本编辑器焦点兼容 Ctrl + F）
        if (code == KeyEvent.VK_F) {
            boolean matchSearch = macPlatform
                    ? (meta && !ctrl && !alt && !shift)
                    : (ctrl && !meta && !alt && (shift || (!inInteractiveSession && !(src instanceof JTextComponent))));
            if (matchSearch) {
                // 若当前处于 SftpFileEditorPanel 远程文件编辑标签或远程图形桌面，放行给组件自身处理
                if (inFileEditorTab || inRemoteDesktop) {
                    return false;
                }
                if (tac != null && tac.getActiveTab() != null) {
                    tac.toggleSearchOverlay();
                    e.consume();
                    return true;
                }
            }
        }

        // 14. 终端字号动态缩放与重置：⌘ + / ⌘ = / ⌘ - / ⌘ 0 | Ctrl + + / Ctrl + = / Ctrl + - / Ctrl + 0
        boolean primaryNoAlt = macPlatform ? (meta && !ctrl && !alt) : (ctrl && !meta && !alt);
        if (primaryNoAlt && tac != null && !inRemoteDesktop) {
            if (code == KeyEvent.VK_EQUALS || code == KeyEvent.VK_PLUS || code == KeyEvent.VK_ADD) {
                tac.zoomTerminalFont(1);
                e.consume();
                return true;
            }
            if (!shift && (code == KeyEvent.VK_MINUS || code == KeyEvent.VK_SUBTRACT)) {
                tac.zoomTerminalFont(-1);
                e.consume();
                return true;
            }
            if (!shift && (code == KeyEvent.VK_0 || code == KeyEvent.VK_NUMPAD0)) {
                tac.resetTerminalFont();
                e.consume();
                return true;
            }
        }

        return false;
    }

    private boolean handleDoubleCtrlDetection(KeyEvent e) {
        int id = e.getID();
        int code = e.getKeyCode();
        if (id == KeyEvent.KEY_PRESSED) {
            if (code == KeyEvent.VK_CONTROL) {
                if (e.isAltDown() || e.isMetaDown() || e.isShiftDown()) {
                    resetDoubleCtrlState();
                    return false;
                }
                // 忽略长按 Ctrl 产生的自动连发 KEY_PRESSED，必须经过一次完整 KEY_RELEASED
                if (!ctrlDownClean) {
                    long now = e.getWhen() > 0 ? e.getWhen() : System.currentTimeMillis();
                    if (lastCleanCtrlReleaseTime > 0 && (now - lastCleanCtrlReleaseTime) <= DOUBLE_CTRL_INTERVAL_MS) {
                        resetDoubleCtrlState();
                        TerminalAreaController tac = mainWindow.getTerminalAreaController();
                        if (tac != null && TerminalAreaController.supportsCommandBottomBar(tac.getActiveTab())) {
                            tac.focusQuickCommandBar();
                            return true;
                        }
                        return false;
                    }
                    ctrlDownClean = true;
                }
            } else {
                // 中间穿插了任何其他按键（如 Ctrl+C、Ctrl+V），立即作废本次双击序列
                resetDoubleCtrlState();
            }
        } else if (id == KeyEvent.KEY_RELEASED) {
            if (code == KeyEvent.VK_CONTROL) {
                if (ctrlDownClean) {
                    lastCleanCtrlReleaseTime = e.getWhen() > 0 ? e.getWhen() : System.currentTimeMillis();
                }
                ctrlDownClean = false;
            }
        }
        return false;
    }

    private void openLocalTerminal(TerminalAreaController tac) {
        String folder = tac != null ? tac.getCurrentFolder() : AppConstants.DEFAULT_FOLDER;
        SessionConfig localConfig = SessionConfig.createLocalSession();
        localConfig.setFolderName(folder);
        EventBusManager.post(new OpenSessionEvent(localConfig));
    }

    private void dispatchToolWindowToggle(int toolNumber) {
        ToolWindowManager twm = mainWindow.getToolWindowManager();
        switch (toolNumber) {
            case 1 -> toggleOrPost(twm, "Explorer");
            case 2 -> toggleOrPost(twm, "Sftp");
            case 3 -> toggleOrPost(twm, "CommandEditor");
            case 4 -> {
                if (twm != null && "SystemInfo".equals(twm.getActiveRightWindow())) {
                    twm.hideRight();
                } else if (mainWindow.getFarRightBarPanel() != null) {
                    mainWindow.getFarRightBarPanel().toggleSystemInfo();
                } else {
                    toggleOrPost(twm, "SystemInfo");
                }
            }
            case 5 -> toggleOrPost(twm, "Notification");
            case 6 -> toggleOrPost(twm, "KeyManager");
            default -> {
            }
        }
    }

    private void toggleOrPost(ToolWindowManager twm, String toolWindowId) {
        if (twm != null) {
            twm.toggleToolWindow(toolWindowId);
        } else {
            EventBusManager.post(new ToggleToolWindowEvent(toolWindowId));
        }
    }

    public static boolean isTerminalComponent(Component c) {
        Component cur = c;
        while (cur != null) {
            if (cur instanceof TerminalPanel || cur instanceof SwingTerminalPanel) {
                return true;
            }
            cur = cur.getParent();
        }
        return false;
    }

    public static boolean isInsideFileEditor(Component c) {
        Component cur = c;
        while (cur != null) {
            if (cur instanceof SftpFileEditorPanel) {
                return true;
            }
            cur = cur.getParent();
        }
        return false;
    }

    public static boolean isRemoteDesktopComponent(Component c) {
        Component cur = c;
        while (cur != null) {
            if (cur instanceof RemoteDesktopPanel) {
                return true;
            }
            cur = cur.getParent();
        }
        return false;
    }

    private static boolean isInsideHistoryPopup(Component c, TerminalAreaController tac) {
        if (c == null || tac == null) {
            return false;
        }
        return c == tac.getHistorySearchField() || c == tac.getHistoryListView();
    }

    /**
     * 构建全量快捷键目录（设置中心「快捷键」面板的唯一权威数据源，共 6 大分类 41 项）
     */
    public static List<SettingsDialog.KeymapEntry> getAllKeymapEntries() {
        List<SettingsDialog.KeymapEntry> list = new ArrayList<>();

        // 1. 主菜单与窗口导航 (9 项)
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_MAIN_WINDOW, I18nKeys.KEYMAP_ACTION_NEW_SESSION,
                "⌘ N", "Ctrl + Shift + N", "new session connect ssh 新建会话 连接"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_MAIN_WINDOW, I18nKeys.KEYMAP_ACTION_NEW_LOCAL_TERM,
                "⌘ T", "Ctrl + Shift + T", "new local terminal shell 本地终端"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_MAIN_WINDOW, I18nKeys.KEYMAP_ACTION_CLOSE_TAB,
                "⌘ W", "Ctrl + F4", "close tab terminal file 关闭标签 Ctrl + Shift + W"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_MAIN_WINDOW, I18nKeys.KEYMAP_ACTION_NEXT_TAB,
                "⌘ ]", "Ctrl + Tab", "next switch tab forward 下一标签 Ctrl + Tab"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_MAIN_WINDOW, I18nKeys.KEYMAP_ACTION_PREV_TAB,
                "⌘ [", "Ctrl + Shift + Tab", "previous switch tab backward 上一标签 Ctrl + Shift + Tab"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_MAIN_WINDOW, I18nKeys.KEYMAP_ACTION_RECONNECT,
                "⌘ ⇧ R", "Ctrl + Shift + R", "reconnect ssh session 重新连接 重连"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_MAIN_WINDOW, I18nKeys.KEYMAP_ACTION_TOGGLE_TILED,
                "⌥ ⌘ T", "Alt + Shift + T", "tile tiled arrange split grid 平铺 分屏"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_MAIN_WINDOW, I18nKeys.KEYMAP_ACTION_SETTINGS,
                "⌘ ,", "Ctrl + Alt + S", "settings preference config 设置 首选项"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_MAIN_WINDOW, I18nKeys.KEYMAP_ACTION_EXIT_APP,
                "⌘ Q", "Alt + F4", "quit exit app window 退出 关闭应用"));

        // 2. 工具窗口与视图切换 (6 项)
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TOOL_WINDOWS, I18nKeys.KEYMAP_ACTION_TOOL_EXPLORER,
                "⌘ 1", "Alt + 1", "explorer session tree sidebar 资源管理器 会话列表"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TOOL_WINDOWS, I18nKeys.KEYMAP_ACTION_TOOL_SFTP,
                "⌘ 2", "Alt + 2", "sftp file transfer manager 文件管理 传输"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TOOL_WINDOWS, I18nKeys.KEYMAP_ACTION_TOOL_CMD_EDITOR,
                "⌘ 3", "Alt + 3", "command script editor 命令编辑器 脚本"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TOOL_WINDOWS, I18nKeys.KEYMAP_ACTION_TOOL_SYS_INFO,
                "⌘ 4", "Alt + 4", "system monitor cpu memory disk 系统信息 监控"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TOOL_WINDOWS, I18nKeys.KEYMAP_ACTION_TOOL_NOTIFICATION,
                "⌘ 5", "Alt + 5", "notification message alert 通知 消息"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TOOL_WINDOWS, I18nKeys.KEYMAP_ACTION_TOOL_KEY_MANAGER,
                "⌘ 6", "Alt + 6", "ssh key pem ed25519 密钥 私钥 公钥"));

        // 3. 终端交互与查找 (13 项)
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TERMINAL, I18nKeys.KEYMAP_ACTION_SEARCH_TERM,
                "⌘ F", "Ctrl + Shift + F", "search find terminal grep 查找 搜索"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TERMINAL, I18nKeys.KEYMAP_ACTION_CLOSE_SEARCH,
                "Esc", "Esc", "close escape cancel overlay 关闭搜索"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TERMINAL, I18nKeys.KEYMAP_ACTION_FIND_NEXT,
                "↓", "↓", "next match search down 下一处 Enter"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TERMINAL, I18nKeys.KEYMAP_ACTION_FIND_PREV,
                "↑", "↑", "previous match search up 上一处 Shift + Enter"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TERMINAL, I18nKeys.KEYMAP_ACTION_TERM_COPY,
                "⌘ C", "Ctrl + Shift + C", "copy clipboard selection 复制 Ctrl + Insert"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TERMINAL, I18nKeys.KEYMAP_ACTION_TERM_PASTE,
                "⌘ V", "Ctrl + Shift + V", "paste insert terminal 粘贴 Shift + Insert"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TERMINAL, I18nKeys.KEYMAP_ACTION_TERM_SELECT_ALL,
                "⌘ A", "Ctrl + Shift + A", "select all terminal text 全选"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TERMINAL, I18nKeys.KEYMAP_ACTION_FONT_ZOOM_IN,
                "⌘ =", "Ctrl + =", "font size larger zoom in 放大字体 ⌘ + Ctrl + +"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TERMINAL, I18nKeys.KEYMAP_ACTION_FONT_ZOOM_OUT,
                "⌘ -", "Ctrl + -", "font size smaller zoom out 缩小字体"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TERMINAL, I18nKeys.KEYMAP_ACTION_FONT_RESET,
                "⌘ 0", "Ctrl + 0", "font size reset default 重置字号"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TERMINAL, I18nKeys.KEYMAP_ACTION_TERM_CLEAR_BUFFER,
                "⌘ K", "Ctrl + Shift + K", "clear scrollback buffer 清空回滚 缓冲区"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TERMINAL, I18nKeys.KEYMAP_ACTION_TERM_CLEAR,
                "Ctrl + L", "Ctrl + L", "clear screen terminal tty cls 清屏"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TERMINAL, I18nKeys.KEYMAP_ACTION_TERM_SIGINT,
                "Ctrl + C", "Ctrl + C", "interrupt stop process cancel sigint 中断"));

        // 4. 脚本与远程文件编辑 (4 项)
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_SCRIPT_EDITOR, I18nKeys.KEYMAP_ACTION_SEND_COMMAND,
                "⌘ Enter", "Ctrl + Enter", "send execute run command editor 发送命令"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_SCRIPT_EDITOR, I18nKeys.KEYMAP_ACTION_SAVE_SCRIPT,
                "⌘ S", "Ctrl + S", "save script command remote file 保存"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_SCRIPT_EDITOR, I18nKeys.KEYMAP_ACTION_FORMAT_SCRIPT,
                "⌥ ⌘ L", "Ctrl + Alt + L", "format code shfmt beautify 格式化"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_SCRIPT_EDITOR, I18nKeys.KEYMAP_ACTION_EDITOR_UNDO_REDO,
                "⌘ Z", "Ctrl + Z", "undo redo remote file editor 撤销 重做 ⌘ ⇧ Z Ctrl + Y"));

        // 5. 底部快速命令栏 (5 项)
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_QUICK_COMMAND, I18nKeys.KEYMAP_ACTION_FOCUS_QUICK_CMD,
                "Ctrl Ctrl", "Ctrl Ctrl", "double ctrl focus quick command input 双击 聚焦 命令栏"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_QUICK_COMMAND, I18nKeys.KEYMAP_ACTION_EXECUTE_CMD,
                "Enter", "Enter", "execute send quick run 执行"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_QUICK_COMMAND, I18nKeys.KEYMAP_ACTION_HISTORY_PREV,
                "↑", "↑", "history previous up arrow 上一条历史"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_QUICK_COMMAND, I18nKeys.KEYMAP_ACTION_HISTORY_NEXT,
                "↓", "↓", "history next down arrow 下一条历史"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_QUICK_COMMAND, I18nKeys.KEYMAP_ACTION_CANCEL_ESC,
                "Esc", "Esc", "cancel close defocus esc 取消聚焦"));

        // 6. 会话、文件传输与弹窗 (4 项)
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TRANSFER_DIALOG, I18nKeys.KEYMAP_ACTION_EXPLORER_CONNECT,
                "Enter", "Enter", "session tree connect open server 连接服务器"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TRANSFER_DIALOG, I18nKeys.KEYMAP_ACTION_SFTP_REFRESH,
                "⌘ R", "Ctrl + R", "sftp refresh reload local remote files 刷新目录 F5"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TRANSFER_DIALOG, I18nKeys.KEYMAP_ACTION_SFTP_DELETE,
                "⌘ ⌫", "Delete", "delete remove file session 删除文件 删除会话 Delete"));
        list.add(new SettingsDialog.KeymapEntry(I18nKeys.KEYMAP_CAT_TRANSFER_DIALOG, I18nKeys.KEYMAP_ACTION_DIALOG_CLOSE,
                "Esc", "Esc", "dialog popup close cancel esc 关闭弹窗"));

        return list;
    }
}
