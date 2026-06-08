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
        // 设置黑底白字和等宽字体，模拟真实终端外观
        this.getStyleClass().add("terminal-area");
        // 禁止用户直接编辑 TextArea 文本，所有的输入都应该通过拦截按键并发送给服务器来实现
        this.setEditable(false);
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
                        // 阻塞式读取：一旦服务器有数据发来，就会返回读取长度
                        while ((read = reader.read(buffer)) != -1) {
                            final String text = new String(buffer, 0, read);
                            // 这是一个简陋的 ANSI 转移字符清理器 (MVP)。
                            // 实际的终端需要解析这些 \u001B 开头的颜色控制符并改变字体颜色，我们这里直接去除了它们以防乱码。
                            final String cleanText = text.replaceAll("\u001B\\[[;\\d]*m", "").replaceAll("\u001B\\[[;\\d]*[a-zA-Z]", "");
                            
                            // UI 更新必须在 JavaFX 的主线程 (Platform.runLater) 中执行
                            Platform.runLater(() -> this.appendText(cleanText));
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
                    // 将字符直接通过网络流发送给 Linux 服务器
                    writerStream.write(event.getCharacter().getBytes("UTF-8"));
                    writerStream.flush();
                } catch (IOException ignored) {}
                // 阻止事件继续传递（即不让 TextArea 默认把字符打在屏幕上，我们要等服务器回显）
                event.consume();
            }
        });
        
        // 拦截控制键（如回车键和退格键）
        this.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (writerStream != null) {
                try {
                    switch(event.getCode()) {
                        case ENTER:
                            // 发送回车符 (CR)
                            writerStream.write("\r".getBytes());
                            writerStream.flush();
                            event.consume();
                            break;
                        case BACK_SPACE:
                            // Linux PTY 终端常使用 ASCII 控制字符 127 代表退格删除
                            writerStream.write(new byte[]{127}); 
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
}
