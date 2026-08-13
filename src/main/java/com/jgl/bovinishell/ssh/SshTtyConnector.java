package com.jgl.bovinishell.ssh;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.jediterm.terminal.TtyConnector;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.exception.AppException;
import com.jgl.bovinishell.exception.ErrorCode;
import org.apache.sshd.client.channel.ChannelShell;

import java.awt.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

@SuppressWarnings("deprecation")
/**
 * TTY 连接器实现，负责桥接 JediTerm 终端模拟器和 JSch 的 SSH Shell 通道。
 */
public class SshTtyConnector implements TtyConnector {
    private static final Logger log = LoggerFactory.getLogger(SshTtyConnector.class);


    /**
     * 表示 sshService 的字段。
     */
    private final SshService sshService;
    /**
     * 表示 channel 的字段。
     */
    private ChannelShell channel;
    /**
     * 表示 reader 的字段。
     */
    private InputStreamReader reader;
    /**
     * 表示 writer 的字段。
     */
    private OutputStream writer;
    /**
     * 表示 isConnected 的字段。
     */
    private boolean isConnected = false;
    /**
     * 表示 name 的字段。
     */
    private final String name;
    /**
     * 表示 pendingTermSize 的字段。
     */
    private Dimension pendingTermSize;

    /**
     * 构造一个新的 SshTtyConnector 实例。*/
    public SshTtyConnector(SessionConfig config, SshService sshService) {
        this.sshService = sshService;
        this.name = config.getHost();
        
        if (sshService.getSession() != null) {
            try {
                channel = sshService.getSession().createShellChannel();
                channel.setPtyType("xterm-256color");
                channel.setPtyColumns(120);
                channel.setPtyLines(40);

                PipedInputStream in = new PipedInputStream();
                PipedOutputStream out = new PipedOutputStream(in);
                channel.setOut(out);
                channel.setErr(out);

                PipedOutputStream inWrite = new PipedOutputStream();
                PipedInputStream inRead = new PipedInputStream(inWrite);
                channel.setIn(inRead);

                reader = new InputStreamReader(in, StandardCharsets.UTF_8);
                writer = inWrite;

                channel.open();
                isConnected = true;
            } catch (Exception e) {
                throw new com.jgl.bovinishell.exception.ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED, "Failed to open shell channel", e);
            }
        }
    }

    @Override
    public void close() {
        log.info("SshTtyConnector.close() called for " + name);
        isConnected = false;
        // 只关闭 Shell 通道，不关闭 Session 和 SshClient。
        // Session/Client 的生命周期由上层（JediTerminalWidget/SshService）统一管理。
        // 如果在此处调用 sshService.disconnect()，会与 Windows IOCP 异步读取回调
        // 产生竞争条件：线程池先被 shutdown，而 ReadTask.failed() 还在尝试提交任务，
        // 导致 IllegalStateException: Executor has been shut down。
        if (channel != null) {
            try {
                channel.close();
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public int read(char[] chars, int offset, int length) throws IOException {
        if (reader != null) {
            return reader.read(chars, offset, length);
        }
        return -1;
    }

    private final StringBuilder commandBuf = new StringBuilder();

    @Override
    public void write(byte[] bytes) throws IOException {
        if (!isConnected || writer == null) return;
        try {
            writer.write(bytes);
            writer.flush();
            interceptCommand(new String(bytes, StandardCharsets.UTF_8));
        } catch (IOException e) {
            log.warn("Failed to write to TTY: {}", e.getMessage());
            isConnected = false;
        }
    }

    private void interceptCommand(String str) {
        if (str == null || str.isEmpty()) return;

        // 如果包含转义字符 (Escape, ASCII 27)，说明用户按了方向键等控制键，
        // 此时命令行可能已经发生了编辑/翻页，我们无法准确跟踪当前行状态，必须清空 buffer
        if (str.contains("\u001B") || str.contains("\033")) {
            commandBuf.setLength(0);
            return;
        }

        for (int i = 0; i < str.length(); i++) {
            char c = str.charAt(i);
            if (c == '\r' || c == '\n') {
                String cmd = commandBuf.toString().trim();
                if (!cmd.isEmpty()) {
                    com.jgl.bovinishell.core.EventBusManager.post(new com.jgl.bovinishell.event.CommandExecutedEvent(cmd));
                }
                commandBuf.setLength(0);
            } else if (c == '\b' || c == '\u007F') { // Backspace or Delete
                if (commandBuf.length() > 0) {
                    commandBuf.setLength(commandBuf.length() - 1);
                }
            } else if (c == '\u0003' || c == '\u0015') { // Ctrl+C or Ctrl+U
                commandBuf.setLength(0);
            } else if (c == '\u0017') { // Ctrl+W
                int lastSpace = commandBuf.lastIndexOf(" ");
                if (lastSpace >= 0) {
                    commandBuf.setLength(lastSpace);
                } else {
                    commandBuf.setLength(0);
                }
            } else if (c >= 32) { // 允许所有可打印字符，包括中文 (c >= 32)
                commandBuf.append(c);
            }
        }
    }

    @Override
    public boolean isConnected() {
        return isConnected;
    }

    @Override
    public void write(String s) throws IOException {
        write(s.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public int waitFor() throws InterruptedException {
        // 等待进程结束。SSH 通道我们可以直接返回 0
        while (isConnected) {
            Thread.sleep(100);
        }
        return 0;
    }
    
    @Override
    public boolean ready() throws IOException {
        return reader != null && reader.ready();
    }

    @Override
    public void resize(Dimension termSize, Dimension pixelSize) {
        pendingTermSize = termSize;
        if (channel != null && termSize != null) {
            try {
                channel.sendWindowChange(termSize.width, termSize.height);
            } catch (IOException e) {
                // 忽略窗口调整大小的错误或记录日志
                log.error("Failed to send window change: " + e.getMessage());
            }
        }
    }

}
