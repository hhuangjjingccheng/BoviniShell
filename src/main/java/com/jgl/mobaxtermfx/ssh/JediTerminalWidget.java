package com.jgl.mobaxtermfx.ssh;

import com.jgl.mobaxtermfx.config.SessionConfig;
import javafx.embed.swing.SwingNode;
import javafx.scene.layout.StackPane;
import com.jediterm.terminal.ui.JediTermWidget;
import com.jediterm.terminal.ui.settings.DefaultSettingsProvider;

import javax.swing.SwingUtilities;

/**
 * 基于 JetBrains JediTerm 的工业级终端组件。
 * 抛弃了 pty4j，完全依靠纯 Java 实现跨平台和 SSH 连接。
 * 使用 SwingNode 将 Swing 的终端组件无缝嵌入到 JavaFX 界面中。
 */
public class JediTerminalWidget extends StackPane {
    private final SshService sshService;
    private final SessionConfig config;
    private final SwingNode swingNode;
    private JediTermWidget jediTermWidget;
    private SshTtyConnector ttyConnector;

    public JediTerminalWidget(SessionConfig config, SshService sshService) {
        this.config = config;
        this.sshService = sshService;
        this.swingNode = new SwingNode();
        // 将 SwingNode 填满当前 StackPane
        this.getChildren().add(swingNode);

        // 初始化 Swing 组件必须在 AWT 的事件调度线程 (EDT) 中进行
        createAndSetSwingContent();
    }

    private void createAndSetSwingContent() {
        SwingUtilities.invokeLater(() -> {
            // 创建 JediTerm 核心 UI 组件
            jediTermWidget = new JediTermWidget(120, 40, new DefaultSettingsProvider());
            
            // 初始化我们自定义的纯 SSH 桥接器
            ttyConnector = new SshTtyConnector(config, sshService);
            
            // 将终端的后端连接器设置为我们的桥接器
            jediTermWidget.setTtyConnector(ttyConnector);
            jediTermWidget.start();

            // 将 Swing 组件挂载到 JavaFX 的 SwingNode 上
            swingNode.setContent(jediTermWidget);
        });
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
                e.printStackTrace();
            }
        }
    }
}
