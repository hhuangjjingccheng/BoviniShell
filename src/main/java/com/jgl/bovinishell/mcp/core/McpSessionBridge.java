package com.jgl.bovinishell.mcp.core;

import com.google.inject.Singleton;
import com.jediterm.terminal.TtyConnector;
import com.jediterm.terminal.model.TerminalLine;
import com.jediterm.terminal.model.TerminalTextBuffer;
import com.jediterm.terminal.ui.JediTermWidget;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.OpenRemoteFileEvent;
import com.jgl.bovinishell.core.event.OpenSessionEvent;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.MainWindow;
import com.jgl.bovinishell.ui.SwingTerminalPanel;
import com.jgl.bovinishell.ui.TerminalAreaController;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.SwingUtilities;

/**
 * MCP 后台服务与前台 Swing 终端会话模型的线程安全桥接器。
 * <p>
 * 负责在主窗口运行期绑定 {@link MainWindow}，为各 MCP Tool 提供统一的终端标签页查找、
 * 屏幕缓冲区文本读取、TTY 命令注入以及远程文件编辑器唤起能力；同时支持在无头单元测试中直接注册模拟会话。
 */
@Singleton
public class McpSessionBridge {
    private static final Logger log = LoggerFactory.getLogger(McpSessionBridge.class);

    private volatile MainWindow mainWindow;
    private final List<TerminalTab> testRegisteredTabs = new CopyOnWriteArrayList<>();

    /**
     * 构造默认会话桥接器。
     */
    public McpSessionBridge() {
    }

    /**
     * 绑定当前活动的主窗口实例。
     *
     * @param mainWindow 主窗口实例
     */
    public void bindMainWindow(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
    }

    /**
     * 获取当前绑定的主窗口实例。
     *
     * @return MainWindow 实例（未启动 UI 时可能为 null）
     */
    public MainWindow getMainWindow() {
        return mainWindow;
    }

    /**
     * 在单元测试或无头环境中注册终端标签页以便测试工具路由。
     *
     * @param tab 终端标签页实例
     */
    public void registerTestTab(TerminalTab tab) {
        if (tab != null && !testRegisteredTabs.contains(tab)) {
            testRegisteredTabs.add(tab);
        }
    }

    /**
     * 清理测试环境注册的终端标签页。
     */
    public void clearTestTabs() {
        testRegisteredTabs.clear();
    }

    /**
     * 获取当前所有已打开的终端标签页列表（排除文件编辑标签页）。
     *
     * @return 活动终端标签页列表
     */
    public List<TerminalTab> getAllOpenTerminalTabs() {
        List<TerminalTab> result = new ArrayList<>(testRegisteredTabs);
        MainWindow mw = this.mainWindow;
        if (mw != null && mw.getTerminalAreaController() != null) {
            TerminalModel model = mw.getTerminalAreaController().getModel();
            if (model != null) {
                for (Map.Entry<String, List<TerminalTab>> entry : model.getFolderTabsMap().entrySet()) {
                    List<TerminalTab> tabs = entry.getValue();
                    if (tabs != null) {
                        for (TerminalTab tab : tabs) {
                            if (tab != null && !tab.isFileTab() && !result.contains(tab)) {
                                result.add(tab);
                            }
                        }
                    }
                }
            }
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * 获取当前处于焦点激活状态的终端标签页。
     *
     * @return 当前激活的 TerminalTab，若无则返回首个可用标签页或 null
     */
    public TerminalTab getActiveTerminalTab() {
        MainWindow mw = this.mainWindow;
        if (mw != null && mw.getTerminalAreaController() != null
                && mw.getTerminalAreaController().getSessionManager() != null) {
            TerminalTab current = mw.getTerminalAreaController().getSessionManager().getCurrentTab();
            if (current != null && !current.isFileTab()) {
                return current;
            }
        }
        List<TerminalTab> all = getAllOpenTerminalTabs();
        return all.isEmpty() ? null : all.get(0);
    }

    /**
     * 严格终端标签解析结果（当多个同名或同 IP 标签同时打开时显式返回歧义候选列表，防止 AI 误操作错误服务器）。
     *
     * @param tab          唯一命中的目标标签页（未命中或存在歧义时为 null）
     * @param ambiguous    是否因多个候选标签页产生歧义
     * @param candidates   命中的候选标签列表
     * @param errorMessage 失败或歧义提示文本
     */
    public record TabResolutionResult(
            TerminalTab tab,
            boolean ambiguous,
            List<TerminalTab> candidates,
            String errorMessage
    ) {
        public boolean resolved() {
            return tab != null && !ambiguous;
        }
    }

    /**
     * 严格解析目标终端标签页：按 {@code tabId} 精确命中永远无歧义；按名称或 IP 命中多于 1 个活动标签时返回歧义提示。
     *
     * @param identifier 标签页 ID、会话名称或主机 IP（可为空，空时返回当前焦点标签）
     * @return 解析结果
     */
    public TabResolutionResult resolveTabStrict(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            TerminalTab active = getActiveTerminalTab();
            if (active == null) {
                return new TabResolutionResult(null, false, List.of(), "No active terminal session found.");
            }
            return new TabResolutionResult(active, false, List.of(active), null);
        }
        String key = identifier.trim();
        List<TerminalTab> all = getAllOpenTerminalTabs();
        for (TerminalTab tab : all) {
            if (key.equalsIgnoreCase(tab.getId())) {
                return new TabResolutionResult(tab, false, List.of(tab), null);
            }
        }
        List<TerminalTab> matched = new ArrayList<>();
        for (TerminalTab tab : all) {
            boolean hit = key.equalsIgnoreCase(tab.getTitle());
            SessionConfig cfg = tab.getConfig();
            if (!hit && cfg != null) {
                hit = (cfg.getName() != null && key.equalsIgnoreCase(cfg.getName().trim()))
                        || (cfg.getHost() != null && key.equalsIgnoreCase(cfg.getHost().trim()));
            }
            if (hit) {
                matched.add(tab);
            }
        }
        if (matched.isEmpty()) {
            return new TabResolutionResult(null, false, List.of(),
                    "No open terminal session found matching: " + key);
        }
        if (matched.size() == 1) {
            return new TabResolutionResult(matched.get(0), false, matched, null);
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Ambiguous tab identifier '").append(key).append("' matched ").append(matched.size())
                .append(" open tabs. Please specify an exact tabId: ");
        for (int i = 0; i < matched.size(); i++) {
            TerminalTab t = matched.get(i);
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(t.getId()).append(" (").append(t.getTitle()).append(")");
        }
        return new TabResolutionResult(null, true, Collections.unmodifiableList(matched), sb.toString());
    }

    /**
     * 根据 tabId、会话名称或主机地址智能解析目标终端标签页；若参数为空则返回当前焦点标签页。
     *
     * @param identifier 标签页 ID、会话名称或主机 IP（可为空）
     * @return 匹配的 TerminalTab，未找到时返回 null
     */
    public TerminalTab resolveTab(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return getActiveTerminalTab();
        }
        String key = identifier.trim();
        List<TerminalTab> all = getAllOpenTerminalTabs();
        // 1. 优先精确匹配 tabId
        for (TerminalTab tab : all) {
            if (key.equalsIgnoreCase(tab.getId())) {
                return tab;
            }
        }
        // 2. 匹配标签页标题或会话名称
        for (TerminalTab tab : all) {
            if (key.equalsIgnoreCase(tab.getTitle())) {
                return tab;
            }
            SessionConfig cfg = tab.getConfig();
            if (cfg != null) {
                if (cfg.getName() != null && key.equalsIgnoreCase(cfg.getName().trim())) {
                    return tab;
                }
                if (cfg.getHost() != null && key.equalsIgnoreCase(cfg.getHost().trim())) {
                    return tab;
                }
            }
        }
        return null;
    }

    /**
     * 向指定终端标签页发送文本命令（支持立即执行或仅作为草稿填入不按回车）。
     *
     * @param tab        目标终端标签页
     * @param command    待发送命令字符串
     * @param pressEnter 是否在末尾自动追加换行符以立即执行
     * @return 若成功写入返回 true，否则返回 false
     */
    public boolean sendCommandToTab(TerminalTab tab, String command, boolean pressEnter) {
        if (tab == null || command == null) {
            return false;
        }
        SwingTerminalPanel panel = tab.getTerminalPanel();
        if (panel == null) {
            return false;
        }
        if (pressEnter) {
            panel.sendCommand(command);
            return true;
        }
        // 仅填入终端草稿（不发送回车换行）
        try {
            JediTermWidget widget = panel.getTerminalWidget();
            if (widget != null && widget.getTtyConnector() != null) {
                TtyConnector connector = widget.getTtyConnector();
                connector.write(command.getBytes(StandardCharsets.UTF_8));
                return true;
            }
        } catch (Exception e) {
            log.warn("向终端写入草稿命令失败: {}", e.getMessage());
        }
        return false;
    }

    /**
     * 向指定终端标签页的底层 PTY 通道发送原始字节序列（用于结构化控制按键如 Ctrl+C、Tab、Esc、方向键）。
     *
     * @param tab   目标终端标签页
     * @param bytes 原始控制字节数组
     * @return 若成功写入返回 true
     */
    public boolean sendRawBytesToTab(TerminalTab tab, byte[] bytes) {
        if (tab == null || bytes == null || bytes.length == 0) {
            return false;
        }
        SwingTerminalPanel panel = tab.getTerminalPanel();
        if (panel == null) {
            return false;
        }
        try {
            JediTermWidget widget = panel.getTerminalWidget();
            if (widget != null && widget.getTtyConnector() != null) {
                widget.getTtyConnector().write(bytes);
                return true;
            }
        } catch (Exception e) {
            log.warn("向终端写入原始按键序列失败: {}", e.getMessage());
        }
        return false;
    }

    /**
     * 展开主窗口底部多行命令编辑器并载入完整排查脚本草稿（不自动执行）。
     *
     * @param scriptTitle   脚本标题（可为空）
     * @param scriptContent 完整多行 Shell 脚本
     * @return 若成功载入返回 true，否则返回 false
     */
    public boolean openCommandEditorWithDraft(String scriptTitle, String scriptContent) {
        MainWindow mw = this.mainWindow;
        if (mw == null || scriptContent == null || scriptContent.isBlank()) {
            return false;
        }
        if (SwingUtilities.isEventDispatchThread()) {
            return mw.openCommandEditorWithDraft(scriptTitle, scriptContent);
        }
        SwingUtilities.invokeLater(() -> mw.openCommandEditorWithDraft(scriptTitle, scriptContent));
        return true;
    }

    /**
     * 线程安全地读取指定终端标签页的最近 N 行屏幕与历史回显文本。
     *
     * @param tab      目标终端标签页
     * @param maxLines 最大读取行数（范围 1 ~ 2000）
     * @return 提取出的多行终端文本
     */
    public String readTerminalScreenLines(TerminalTab tab, int maxLines) {
        if (tab == null || tab.getTerminalPanel() == null) {
            return "";
        }
        SwingTerminalPanel panel = tab.getTerminalPanel();
        JediTermWidget widget = panel.getTerminalWidget();
        if (widget == null || widget.getTerminalTextBuffer() == null) {
            return "";
        }
        int limit = Math.clamp(maxLines, 1, 2000);
        TerminalTextBuffer buffer = widget.getTerminalTextBuffer();
        List<String> lines = new ArrayList<>();
        buffer.lock();
        try {
            int historyCount = buffer.getHistoryLinesCount();
            int screenCount = buffer.getScreenLinesCount();
            for (int r = -historyCount; r < screenCount; r++) {
                try {
                    TerminalLine line = buffer.getLine(r);
                    if (line != null) {
                        lines.add(line.getText().stripTrailing());
                    }
                } catch (Exception e) {
                    log.debug("读取终端第 {} 行缓冲区异常: {}", r, e.getMessage());
                }
            }
        } finally {
            buffer.unlock();
        }
        // 去除尾部连续空行
        while (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) {
            lines.remove(lines.size() - 1);
        }
        if (lines.isEmpty()) {
            return "";
        }
        int start = Math.max(0, lines.size() - limit);
        return String.join("\n", lines.subList(start, lines.size()));
    }

    /**
     * 派发打开新会话标签页事件。
     *
     * @param config 会话配置
     */
    public void requestOpenSession(SessionConfig config) {
        if (config != null) {
            EventBusManager.post(new OpenSessionEvent(config));
        }
    }

    /**
     * 派发在 GUI 中打开远程配置文件编辑标签页事件。
     *
     * @param sshService SSH 服务实例
     * @param config     会话配置
     * @param remotePath 远程文件完整路径
     * @param fileName   文件名
     * @param fileSize   文件字节大小
     */
    public void requestOpenRemoteEditor(SshService sshService, SessionConfig config,
                                        String remotePath, String fileName, long fileSize) {
        EventBusManager.post(new OpenRemoteFileEvent(sshService, config, remotePath, fileName, fileSize));
    }

    /**
     * 解析指定终端标签页所在的项目文件夹名称。
     *
     * @param tab 终端标签页
     * @return 文件夹名称
     */
    public String getFolderNameForTab(TerminalTab tab) {
        MainWindow mw = this.mainWindow;
        if (mw != null) {
            TerminalAreaController ctrl = mw.getTerminalAreaController();
            if (ctrl != null && ctrl.getSessionManager() != null) {
                return ctrl.getSessionManager().getFolderForTab(tab);
            }
        }
        if (tab != null && tab.getConfig() != null && tab.getConfig().getFolderName() != null) {
            return tab.getConfig().getFolderName();
        }
        return "default";
    }
}
