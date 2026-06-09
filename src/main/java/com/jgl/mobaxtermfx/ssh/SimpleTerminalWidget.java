package com.jgl.mobaxtermfx.ssh;

import com.jgl.mobaxtermfx.config.SessionConfig;
import javafx.application.Platform;
import javafx.scene.control.TextArea;
import javafx.scene.input.KeyEvent;
import org.apache.sshd.client.channel.ChannelShell;

import java.io.*;

/**
 * 简易终端 UI 组件。
 * 
 * 继承自 TextArea，通过底层 SSH Shell 通道（ChannelShell）的双向 IO 流
 * 实现了极其基础的 PTY（伪终端）文字收发功能。
 * 这是一个为了不依赖复杂的第三方控件而手写的 MVP 版本终端组件。
 */
public class SimpleTerminalWidget extends TextArea {
    /** 持有底层连接信息的 SSH 服务实例 */
    private final SshService sshService;
    /** 负责 PTY 伪终端输入输出双向数据传输的通道 */
    private ChannelShell channel;
    /** 向目标服务器发送键盘输入的输出流写入器 */
    private OutputStream writerStream;

    /**
     * 构造函数，创建终端并启动底层通信线程。
     * 
     * @param config 会话配置信息
     * @param sshService 已经连接好的 SSH 服务实例
     */
    public SimpleTerminalWidget(SessionConfig config, SshService sshService) {
        // 设置白底黑字和等宽字体，模拟真实终端外观
        this.getStyleClass().add("terminal-area");
        // 为了显示输入光标(Caret)，我们必须保持它为可编辑状态
        // 但我们会通过事件拦截所有的直接文本修改，将其变为纯正的终端行为
        this.setEditable(true);
        // 允许长文本自动换行
        this.setWrapText(true);

        this.sshService = sshService;
        
        // 确保 SSH 会话已经就绪
        if (sshService.getSession() != null) {
            try {
                // 打开一个 Shell 终端通道
                channel = sshService.getSession().createShellChannel();
                // 模拟为 xterm 终端
                channel.setPtyType("xterm");
                channel.setPtyColumns(120);
                channel.setPtyLines(40);
                
                // 将 Shell 服务器的输出流管道对接到我们的输入管道（用于读取服务器传回的数据）
                PipedInputStream in = new PipedInputStream();
                PipedOutputStream out = new PipedOutputStream(in);
                channel.setOut(out);
                channel.setErr(out);
                
                // 将我们本地的写出流管道对接到 Shell 服务器的输入管道（用于向服务器发送按键数据）
                PipedOutputStream inWrite = new PipedOutputStream();
                PipedInputStream inRead = new PipedInputStream(inWrite);
                channel.setIn(inRead);
                
                // 保存写出流对象，以便我们在按键事件中向服务器写数据
                writerStream = inWrite;
                
                // 启动通道！开始收发数据
                channel.open();

                // 启动一个后台常驻线程，负责循环读取从 SSH 服务器发回的字节流数据
                new Thread(() -> {
                    try (InputStreamReader reader = new InputStreamReader(in, "UTF-8")) {
                        char[] buffer = new char[1024];
                        int read;
                        while ((read = reader.read(buffer)) != -1) {
                            final String text = new String(buffer, 0, read);
                            
                            // 检测彻底清除滚动缓冲区控制符：ESC [ 3 J
                            boolean shouldClearScrollback = text.contains("\u001B[3J");
                            
                            // 检测普通的清屏控制符：ESC [ 2 J, ESC c, ESC [ J, 或者换页符 \f
                            boolean shouldPushUp = text.contains("\u001B[2J") 
                                    || text.contains("\u001Bc") || text.contains("\u001B[J") || text.contains("\f");

                            // 这是一个简陋的 ANSI 转移字符清理器 (MVP)。
                            String cleanText = text;
                            
                            // 移除 OSC 序列，比如改变窗口标题：ESC ] 0 ; title BEL (\u0007)
                            cleanText = cleanText.replaceAll("\u001B\\][^\u0007]*\u0007", "");
                            
                            // 移除 CSI 序列，比如颜色、光标移动、模式设置（带?的如 [?2004h）：ESC [ ... [a-zA-Z]
                            cleanText = cleanText.replaceAll("\u001B\\[[\\d;\\?]*[a-zA-Z]", "");
                            
                            // 移除其他简单的两字节 ESC 序列，如 ESC c, ESC =, ESC >
                            cleanText = cleanText.replaceAll("\u001B[c=>]", "");
                            
                            final String finalText = cleanText;

                            // UI 更新必须在 JavaFX 的主线程 (Platform.runLater) 中执行
                            Platform.runLater(() -> {
                                if (shouldClearScrollback) {
                                    this.clear();
                                } else if (shouldPushUp) {
                                    // 模拟清屏但不丢失历史：追加足够的空行，将旧内容推到视口上方
                                    StringBuilder sb = new StringBuilder();
                                    for (int i = 0; i < 50; i++) {
                                        sb.append("\n");
                                    }
                                    this.appendText(sb.toString());
                                }
                                this.appendText(finalText);
                            });
                        }
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                }).start();

            } catch (Exception e) {
                e.printStackTrace();
                this.setText("Failed to open shell channel: " + e.getMessage());
            }
        } else {
            this.setText("Failed to connect to " + config.getHost() + "\nPlease check your credentials and network.");
        }

        // 拦截可见字符的键盘输入（例如字母、数字）
        this.addEventFilter(KeyEvent.KEY_TYPED, event -> {
            if (writerStream != null && !event.getCharacter().isEmpty()) {
                try {
                    // 用户一敲击键盘，强制将光标移到最后，保持终端视觉习惯
                    this.positionCaret(this.getLength());
                    // 将字符直接通过网络流发送给 Linux 服务器
                    writerStream.write(event.getCharacter().getBytes("UTF-8"));
                    writerStream.flush();
                } catch (IOException ignored) {}
                // 阻止事件继续传递（即不让 TextArea 默认把字符打在屏幕上，我们要等服务器回显）
                event.consume();
            }
        });
        
        // 拦截控制键（如回车键和退格键、方向键、粘贴等）
        this.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (writerStream != null) {
                try {
                    // 拦截粘贴快捷键 (Ctrl+V 或是 Cmd+V)
                    if (event.isShortcutDown() && event.getCode() == javafx.scene.input.KeyCode.V) {
                        String clipboardText = javafx.scene.input.Clipboard.getSystemClipboard().getString();
                        if (clipboardText != null) {
                            writerStream.write(clipboardText.getBytes("UTF-8"));
                            writerStream.flush();
                            this.positionCaret(this.getLength());
                        }
                        event.consume();
                        return;
                    }
                    
                    // 拦截 Ctrl+C: 如果没有选中文本，发送 SIGINT 中断信号给服务器
                    if (event.isShortcutDown() && event.getCode() == javafx.scene.input.KeyCode.C) {
                        if (this.getSelectedText().isEmpty()) {
                            writerStream.write(new byte[]{3}); // Ctrl+C 的 ASCII 码是 3
                            writerStream.flush();
                            this.positionCaret(this.getLength());
                            event.consume();
                        }
                        return;
                    }

                    switch(event.getCode()) {
                        case ENTER:
                            writerStream.write("\r".getBytes());
                            writerStream.flush();
                            this.positionCaret(this.getLength());
                            event.consume();
                            break;
                        case BACK_SPACE:
                            writerStream.write(new byte[]{127}); 
                            writerStream.flush();
                            this.positionCaret(this.getLength());
                            event.consume();
                            break;
                        case TAB:
                            writerStream.write(new byte[]{9}); 
                            writerStream.flush();
                            this.positionCaret(this.getLength());
                            event.consume();
                            break;
                        case UP:
                            writerStream.write(new byte[]{27, 91, 65}); // ESC [ A
                            writerStream.flush();
                            event.consume();
                            break;
                        case DOWN:
                            writerStream.write(new byte[]{27, 91, 66}); // ESC [ B
                            writerStream.flush();
                            event.consume();
                            break;
                        case RIGHT:
                            writerStream.write(new byte[]{27, 91, 67}); // ESC [ C
                            writerStream.flush();
                            event.consume();
                            break;
                        case LEFT:
                            writerStream.write(new byte[]{27, 91, 68}); // ESC [ D
                            writerStream.flush();
                            event.consume();
                            break;
                    }
                } catch (IOException ignored) {}
            }
        });
    }

    /**
     * 关闭并清理终端组件占用的网络和线程资源。
     */
    public void close() {
        if (channel != null) {
            try { channel.close(); } catch (Exception ignored) {}
        }
        if (sshService != null) {
            sshService.disconnect();
        }
    }

    /**
     * 向终端发送一段命令字符串
     * @param command 要发送的命令内容
     */
    public void sendCommand(String command) {
        if (writerStream != null && command != null) {
            try {
                writerStream.write(command.getBytes("UTF-8"));
                writerStream.flush();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }
}
