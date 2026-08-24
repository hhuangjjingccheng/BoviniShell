package com.jgl.bovinishell.ui;

import com.jediterm.terminal.ProcessTtyConnector;
import com.jediterm.terminal.TerminalColor;
import com.jediterm.terminal.TextStyle;
import com.jediterm.terminal.TtyConnector;
import com.jediterm.terminal.model.StyleState;
import com.jediterm.terminal.model.TerminalTextBuffer;
import com.jediterm.terminal.ui.JediTermWidget;
import com.jediterm.terminal.ui.TerminalPanel;
import com.jediterm.terminal.ui.settings.DefaultSettingsProvider;
import com.jediterm.terminal.ui.settings.SettingsProvider;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.awt.im.InputMethodRequests;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Swing 原生终端面板，直接使用 JediTerm 的 JediTermWidget，
 * <p>
 * 不再通过 JavaFX SwingNode 桥接。
 */

public class SwingTerminalPanel extends JPanel {
    private static final Logger log = LoggerFactory.getLogger(SwingTerminalPanel.class);
    private final JediTermWidget jediTermWidget;
    private final SessionConfig config;
    private final SshService sshService;
    private TtyConnector ttyConnector;
    private boolean isDarkTheme;

    /**
     * 创建本地终端面板（用于本地 shell）
     */
    public SwingTerminalPanel() throws IOException {
        this(null, null, null);
    }

    /**
     * 创建 SSH 终端面板
     *
     * @param config     会话配置
     * @param sshService SSH 服务
     * @param connector  已建立连接的 TtyConnector（在后台线程创建）
     */
    public SwingTerminalPanel(SessionConfig config, SshService sshService, TtyConnector connector) throws IOException {
        this.config = config;
        this.sshService = sshService;
        this.ttyConnector = connector;
        setLayout(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder());
        isDarkTheme = ThemeUtils.getEffectiveTheme() != null &&
                ThemeUtils.getEffectiveTheme().toLowerCase().contains("dark");
        Color bg = isDarkTheme ? new Color(43, 45, 48) : Color.WHITE;
        setBackground(bg);
        setOpaque(true);
        // 创建 JediTerm JediTermWidget
        jediTermWidget = createTerminalWidget();
        jediTermWidget.getComponent().setBackground(bg);
        jediTermWidget.getComponent().setOpaque(true);
        add(jediTermWidget.getComponent(), BorderLayout.CENTER);

        // 递归禁用终端内部所有组件的输入法，彻底杜绝 macOS OpenJDK 下 CapsLock/中文输入法触发的 CInputMethod 空指针异常
        disableInputMethodsRecursively(this);
        disableInputMethodsRecursively(jediTermWidget);
        if (jediTermWidget.getTerminalPanel() != null) {
            jediTermWidget.getTerminalPanel().enableInputMethods(false);
        }

        // 启动终端
        if (ttyConnector != null) {
            jediTermWidget.setTtyConnector(ttyConnector);
            jediTermWidget.start();
        } else if (config == null) {
            // 本地终端
            startLocalTerminal();
        }
        // 应用主题
        applyTheme();
        // 设置最小尺寸防止布局异常
        setMinimumSize(new Dimension(400, 300));
        setPreferredSize(new Dimension(800, 600));
    }

    private static void disableInputMethodsRecursively(Component c) {
        if (c == null) return;
        c.enableInputMethods(false);
        if (c instanceof Container container) {
            for (Component child : container.getComponents()) {
                disableInputMethodsRecursively(child);
            }
        }
    }

    /**
     * 更新所有终端面板的主题
     */
    public static void updateAllThemes() {
        // 这里可以遍历所有打开的终端面板并更新主题
    }

    private JediTermWidget createTerminalWidget() {
        DefaultSettingsProvider settingsProvider = new DefaultSettingsProvider() {
            @Override
            public Font getTerminalFont() {
                return FontUtils.getTerminalFont(Font.PLAIN, getTerminalFontSize());
            }

            @Override
            public float getTerminalFontSize() {
                int size = AppConfigManager.loadConfig().getTerminalFontSize();
                return size > 0 ? (float) size : 13f;
            }

            @Override
            public TextStyle getDefaultStyle() {
                Color panelBg = isDarkTheme ? new Color(0x2B, 0x2D, 0x30) : Color.WHITE;
                com.jediterm.core.Color bgColor = new com.jediterm.core.Color(panelBg.getRed(), panelBg.getGreen(), panelBg.getBlue());
                if (isDarkTheme) {
                    return new TextStyle(
                            new TerminalColor(new com.jediterm.core.Color(223, 225, 229)),
                            new TerminalColor(bgColor)
                    );
                }
                return new TextStyle(
                        new TerminalColor(new com.jediterm.core.Color(30, 30, 30)),
                        new TerminalColor(bgColor)
                );
            }
        };
        return new JediTermWidget(settingsProvider) {
            @Override
            protected JScrollBar createScrollBar() {
                JScrollBar scrollBar = super.createScrollBar();
                ScrollBarUtils.applyIdeaScrollBar(scrollBar);
                return scrollBar;
            }

            @Override
            protected TerminalPanel createTerminalPanel(
                    SettingsProvider settingsProvider,
                    StyleState styleState,
                    TerminalTextBuffer textBuffer) {
                Color bg = isDarkTheme ? new Color(43, 45, 48) : Color.WHITE;
                TerminalPanel panel = new TerminalPanel(settingsProvider, textBuffer, styleState) {
                    @Override
                    public InputMethodRequests getInputMethodRequests() {
                        return null;
                    }

                    @Override
                    protected Font getFontToDisplay(char[] text, int offset, int length, TextStyle style) {
                        Font baseFont = super.getFontToDisplay(text, offset, length, style);
                        if (text != null && length > 0 && offset >= 0 && offset < text.length) {
                            int end = Math.min(text.length, offset + length);
                            for (int i = offset; i < end; i++) {
                                char c = text[i];
                                // ASCII 字符 (<= 127) 快速跳过；非 ASCII 字符若主字体无法显示，则回退至思源黑体
                                if (c > 127 && (baseFont == null || !baseFont.canDisplay(c))) {
                                    return FontUtils.getUIFont(
                                            baseFont != null ? baseFont.getStyle() : Font.PLAIN,
                                            baseFont != null ? baseFont.getSize2D() : 13f
                                    );
                                }
                            }
                        }
                        return baseFont;
                    }
                };
                panel.setBackground(bg);
                panel.setOpaque(true);
                panel.enableInputMethods(false);
                return panel;
            }
        };
    }

    private void startLocalTerminal() throws IOException {
        ProcessBuilder pb = new ProcessBuilder(getShellCommand());
        pb.directory(new File(System.getProperty("user.home")));
        Process process = pb.start();
        // 使用匿名内部类实现 ProcessTtyConnector（它是抽象类）
        ttyConnector = new ProcessTtyConnector(process, StandardCharsets.UTF_8) {
            @Override
            public String getName() {
                return "Local Shell";
            }
        };
        jediTermWidget.setTtyConnector(ttyConnector);
        jediTermWidget.start();
    }

    private List<String> getShellCommand() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            return List.of("powershell.exe");
        } else {
            String shell = System.getenv("SHELL");
            if (shell != null && !shell.isBlank() && new File(shell).canExecute()) {
                return List.of(shell, "-l");
            }
            return List.of(os.contains("mac") ? "/bin/zsh" : "/bin/bash", "-l");
        }
    }

    /**
     * 应用当前主题
     */
    public void applyTheme() {
        isDarkTheme = ThemeUtils.getEffectiveTheme() != null &&
                ThemeUtils.getEffectiveTheme().toLowerCase().contains("dark");
        Color bg = isDarkTheme ? new Color(43, 45, 48) : Color.WHITE;
        Color fg = isDarkTheme ? new Color(223, 225, 229) : new Color(30, 30, 30);
        setBackground(bg);
        if (jediTermWidget != null) {
            jediTermWidget.getComponent().setBackground(bg);
            // 通过 TerminalPanel 更新样式
            TerminalPanel terminalPanel = jediTermWidget.getTerminalPanel();
            if (terminalPanel != null) {
                terminalPanel.setBackground(bg);
                terminalPanel.repaint();
            }
        }
        revalidate();
        repaint();
    }

    public void sendCommand(String command) {
        if (ttyConnector != null) {
            try {
                ttyConnector.write((command + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch (IOException e) {
                log.error("Failed to send command to TTY", e);
            }
        }
    }

    /**
     * 关闭终端并释放资源
     */
    public void close() {
        if (ttyConnector != null) {
            try {
                ttyConnector.close();
            } catch (Exception e) {
                log.warn("Error closing ttyConnector", e);
            }
        }
        if (jediTermWidget != null) {
            jediTermWidget.close();
        }
    }

    /**
     * 获取底层 JediTerm JediTermWidget
     */
    public JediTermWidget getTerminalWidget() {
        return jediTermWidget;
    }

    /**
     * 获取底层 JediTerm TerminalPanel
     */
    public com.jediterm.terminal.ui.TerminalPanel getTerminalPanel() {
        return jediTermWidget != null ? jediTermWidget.getTerminalPanel() : null;
    }

    /**
     * 获取会话配置
     */
    public SessionConfig getSessionConfig() {
        return config;
    }

    /**
     * 获取 SSH 服务
     */
    public SshService getSshService() {
        return sshService;
    }

    /**
     * 请求焦点
     */
    public void requestFocusInTerminal() {
        SwingUtilities.invokeLater(() -> {
            if (jediTermWidget != null) {
                jediTermWidget.requestFocus();
            }
        });
    }

    /**
     * 重新连接（用于 SSH 断线重连）
     */
    public void reconnect(TtyConnector newConnector) {
        this.ttyConnector = newConnector;
        SwingUtilities.invokeLater(() -> {
            if (jediTermWidget != null) {
                jediTermWidget.setTtyConnector(newConnector);
                jediTermWidget.start();
            }
        });
    }
}
