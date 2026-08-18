package com.jgl.bovinishell.ui;

import com.jediterm.terminal.ProcessTtyConnector;
import com.jediterm.terminal.TtyConnector;
import com.jediterm.terminal.ui.JediTermWidget;
import com.jediterm.terminal.ui.settings.DefaultSettingsProvider;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.io.IOException;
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
        // 检测当前主题
        isDarkTheme = ThemeUtils.getEffectiveTheme() != null &&
                ThemeUtils.getEffectiveTheme().toLowerCase().contains("dark");
        // 创建 JediTerm JediTermWidget
        jediTermWidget = createTerminalWidget();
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
            public java.awt.Font getTerminalFont() {
                String os = System.getProperty("os.name").toLowerCase();
                String fontName = os.contains("win") ? java.awt.Font.MONOSPACED :
                        (os.contains("mac") ? "Menlo" : java.awt.Font.MONOSPACED);
                return new java.awt.Font(fontName, java.awt.Font.PLAIN, (int) getTerminalFontSize());
            }

            @Override
            public float getTerminalFontSize() {
                return 14f;
            }

            @Override
            public com.jediterm.terminal.TextStyle getDefaultStyle() {
                Color panelBg = UIManager.getColor("Panel.background");
                if (panelBg == null) {
                    panelBg = isDarkTheme ? new Color(0x1E, 0x1F, 0x22) : new Color(0xFF, 0xFF, 0xFF);
                }
                com.jediterm.core.Color bgColor = new com.jediterm.core.Color(panelBg.getRed(), panelBg.getGreen(), panelBg.getBlue());
                if (isDarkTheme) {
                    return new com.jediterm.terminal.TextStyle(
                            new com.jediterm.terminal.TerminalColor(new com.jediterm.core.Color(223, 225, 229)),
                            new com.jediterm.terminal.TerminalColor(bgColor)
                    );
                }
                return new com.jediterm.terminal.TextStyle(
                        new com.jediterm.terminal.TerminalColor(new com.jediterm.core.Color(30, 30, 30)),
                        new com.jediterm.terminal.TerminalColor(bgColor)
                );
            }
        };
        return new JediTermWidget(settingsProvider) {
            @Override
            protected com.jediterm.terminal.ui.TerminalPanel createTerminalPanel(
                    com.jediterm.terminal.ui.settings.SettingsProvider settingsProvider,
                    com.jediterm.terminal.model.StyleState styleState,
                    com.jediterm.terminal.model.TerminalTextBuffer textBuffer) {
                com.jediterm.terminal.ui.TerminalPanel panel = new com.jediterm.terminal.ui.TerminalPanel(settingsProvider, textBuffer, styleState) {
                    @Override
                    public java.awt.im.InputMethodRequests getInputMethodRequests() {
                        return null;
                    }
                };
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
        ttyConnector = new ProcessTtyConnector(process, java.nio.charset.StandardCharsets.UTF_8) {
            @Override
            public String getName() {
                return "Local Shell";
            }
        };
        jediTermWidget.setTtyConnector(ttyConnector);
        jediTermWidget.start();
    }

    private List<String> getShellCommand() {
        String os = System.getProperty("os.name").toLowerCase();
        if (os.contains("win")) {
            return List.of("cmd.exe");
        } else {
            return List.of("/bin/bash");
        }
    }

    /**
     * 应用当前主题
     */
    public void applyTheme() {
        isDarkTheme = ThemeUtils.getEffectiveTheme() != null &&
                ThemeUtils.getEffectiveTheme().toLowerCase().contains("dark");
        SwingUtilities.invokeLater(() -> {
            java.awt.Color bg = isDarkTheme ? new java.awt.Color(43, 45, 48) : java.awt.Color.WHITE;
            java.awt.Color fg = isDarkTheme ? new java.awt.Color(223, 225, 229) : new java.awt.Color(30, 30, 30);
            setBackground(bg);
            jediTermWidget.getComponent().setBackground(bg);
            // 更新终端内部样式
            com.jediterm.terminal.TextStyle newStyle = new com.jediterm.terminal.TextStyle(
                    new com.jediterm.terminal.TerminalColor(new com.jediterm.core.Color(fg.getRed(), fg.getGreen(), fg.getBlue())),
                    new com.jediterm.terminal.TerminalColor(new com.jediterm.core.Color(bg.getRed(), bg.getGreen(), bg.getBlue()))
            );
            // 通过 TerminalPanel 更新样式
            com.jediterm.terminal.ui.TerminalPanel terminalPanel = jediTermWidget.getTerminalPanel();
            if (terminalPanel != null) {
                terminalPanel.setBackground(bg);
                terminalPanel.repaint();
            }
            revalidate();
            repaint();
        });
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
