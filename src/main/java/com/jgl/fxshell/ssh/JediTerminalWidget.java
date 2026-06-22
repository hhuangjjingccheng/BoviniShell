package com.jgl.fxshell.ssh;
import com.jediterm.terminal.model.JediTerminal;
import java.awt.Container;
import com.jediterm.terminal.model.TerminalTextBuffer;
import com.jediterm.terminal.TerminalDisplay;
import java.awt.Component;
import com.jediterm.terminal.model.StyleState;
import org.slf4j.Logger;
import java.awt.Dimension;
import javax.swing.JScrollBar;
import org.slf4j.LoggerFactory;


import com.jediterm.terminal.ui.JediTermWidget;
import com.jediterm.terminal.ui.settings.DefaultSettingsProvider;
import com.jgl.fxshell.config.I18nKeys;
import com.jgl.fxshell.config.SessionConfig;
import com.jgl.fxshell.exception.AppException;
import com.jgl.fxshell.exception.ErrorCode;
import com.jgl.fxshell.exception.ExceptionAlertUtils;
import com.jgl.fxshell.utils.I18nUtils;
import javafx.application.Platform;
import javafx.embed.swing.SwingNode;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.StackPane;

import javax.swing.*;

/**
 * 基于 JetBrains JediTerm 的工业级终端组件。
 * 抛弃了 pty4j，完全依靠纯 Java 实现跨平台和 SSH 连接。
 * 使用 SwingNode 将 Swing 的终端组件无缝嵌入到 JavaFX 界面中。
 */
public class JediTerminalWidget extends StackPane {
    private static final Logger log = LoggerFactory.getLogger(JediTerminalWidget.class);

    /**
     * 表示 sshService 的字段。
     */
    private final SshService sshService;
    /**
     * 表示 config 的字段。
     */
    private final SessionConfig config;
    /**
     * 表示 swingNode 的字段。
     */
    private final SwingNode swingNode;
    /**
     * 表示 jediTermWidget 的字段。
     */
    private JediTermWidget jediTermWidget;
    /**
     * 表示 ttyConnector 的字段。
     */
    private SshTtyConnector ttyConnector;

    /**
     * 构造一个新的 JediTerminalWidget 实例。*/
    public JediTerminalWidget(SessionConfig config, SshService sshService) {
        this.config = config;
        this.sshService = sshService;
        this.swingNode = new SwingNode();
        // 将 SwingNode 填满当前 StackPane
        this.getChildren().add(swingNode);

        // ==== 核心修复：允许 JavaFX 容器获取键盘焦点 ====
        // StackPane 默认是不可获取焦点的，如果不设置为 true，键盘事件永远进不来
        this.setFocusTraversable(true);
        this.swingNode.setFocusTraversable(true);

        // 核心优化：使用 EventFilter 在捕获阶段拦截鼠标点击
        // 确保即使用户点击在 Swing 组件内部（Swing 会消费该事件），我们也能强制 JavaFX 抢回焦点
        this.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            this.requestFocus();
            swingNode.requestFocus();
            requestFocusInSwing();
        });
        
        // 当组件被加入到场景中时，自动尝试获取焦点
        this.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene != null) {
                Platform.runLater(() -> {
                    this.requestFocus();
                    swingNode.requestFocus();
                    requestFocusInSwing();
                });
            }
        });

        // 初始化 Swing 组件必须在 AWT 的事件调度线程 (EDT) 中进行
        createAndSetSwingContent();
    }

    /**
     * 向 Swing 组件内部的终端面板请求输入焦点。
     * 由于终端是在 SwingNode 中渲染的，需要通过 SwingUtilities.invokeLater 异步调用。
     */
    public void requestFocusInSwing() {
        SwingUtilities.invokeLater(() -> {
            if (jediTermWidget != null) {
                jediTermWidget.requestFocusInWindow();
                jediTermWidget.revalidate();
                jediTermWidget.repaint();
            }
        });
    }

    /**
     * 执行 createAndSetSwingContent 相关的操作逻辑。*/
    private void createAndSetSwingContent() {
        SwingUtilities.invokeLater(() -> {
            // 创建 JediTerm 核心 UI 组件
            jediTermWidget = new JediTermWidget(120, 40, new DefaultSettingsProvider()) {
                @Override
                protected JediTerminal createTerminal(
                        TerminalDisplay display, 
                        TerminalTextBuffer textBuffer, 
                        StyleState styleState) {
                    return new JediTerminal(display, textBuffer, styleState) {
                        @Override
                        public void eraseInDisplay(int arg) {
                            if (arg == 2) { // \e[2J 真正的清除屏幕
                                // 在清屏前，将当前屏幕内容推入滚动区，这符合现代终端（如 iTerm2/Terminal）的优化行为
                                textBuffer.moveScreenLinesToHistory();
                            }
                            // 严格按照 Xterm Control Sequences 规范执行
                            // 包括 arg == 3 (\e[3J) 时清除滚动区 (Erase Saved Lines)
                            super.eraseInDisplay(arg);
                        }
                    };
                }
            };
            
            // 初始化我们自定义的纯 SSH 桥接器
            ttyConnector = new SshTtyConnector(config, sshService);
            
            // 将终端的后端连接器设置为我们的桥接器
            jediTermWidget.setTtyConnector(ttyConnector);
            jediTermWidget.start();

            // 将 Swing 组件挂载到 JavaFX 的 SwingNode 上
            swingNode.setContent(jediTermWidget);
            
            // 延迟请求焦点
            jediTermWidget.requestFocusInWindow();
            
            // 替换滚动条样式以匹配 JavaFX 风格
            applyModenaScrollBar(jediTermWidget);
        });
    }

    /**
     * 执行 applyModenaScrollBar 相关的操作逻辑。*/
    private void applyModenaScrollBar(Component c) {
        if (c instanceof JScrollBar) {
            JScrollBar sb = (JScrollBar) c;
            sb.setUI(new ModenaScrollBarUI());
            sb.setPreferredSize(new Dimension(16, 0));
        } else if (c instanceof Container) {
            for (Component child : ((Container) c).getComponents()) {
                applyModenaScrollBar(child);
            }
        }
    }

    /**
     * 关闭终端并释放连接
     */
    public void close() {
        if (ttyConnector != null) {
            ttyConnector.close();
        }
        if (jediTermWidget != null) {
            jediTermWidget.close();
        }
    }

    /**
     * 用于批量发送命令给当前终端
     */
    public void sendCommand(String command) {
        if (ttyConnector != null) {
            try {
                // 向远端发送命令，模拟用户敲击键盘
                ttyConnector.write(command);
            } catch (Exception e) {
                log.error("Failed to write to terminal: " + e.getMessage());
                String errorMsg = String.format(I18nUtils.getString(I18nKeys.TERMINAL_WRITE_ERROR_CONTENT), e.getMessage());
                AppException appException = new AppException(ErrorCode.SSH_CONNECTION_FAILED, errorMsg, e);
                ExceptionAlertUtils.showErrorDialog(appException);
            }
        }
    }

    /**
     * 获取与当前终端组件绑定的 SSH 服务实例。
     * @return 绑定的 SshService 对象
     */
    public SshService getSshService() {
        return sshService;
    }

    /**
     * 获取 SessionConfig 的值。*/
    public SessionConfig getSessionConfig() {
        return config;
    }
}
