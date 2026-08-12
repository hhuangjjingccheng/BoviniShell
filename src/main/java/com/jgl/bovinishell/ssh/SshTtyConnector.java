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
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.ai.TerminalContextAnalyzer;
import java.util.regex.Pattern;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.event.CommandExecutedEvent;
import com.jgl.bovinishell.config.AppConstants;

@SuppressWarnings("deprecation")
/**
 * TTY 连接器实现，负责桥接 JediTerm 终端模拟器和 JSch 的 SSH Shell 通道。
 */
public class SshTtyConnector implements TtyConnector {
    private static final Logger log = LoggerFactory.getLogger(SshTtyConnector.class);


    /**
     * SSH 服务对象引用，提供会话管理和通道创建能力。
     */
    private final SshService sshService;
    /**
     * SSH Shell 通道。
     */
    private ChannelShell channel;
    /**
     * 字符输入读取器，用于从 Shell 接收数据。
     */
    private InputStreamReader reader;
    /**
     * 字节输出流，用于向 Shell 发送数据。
     */
    private OutputStream writer;
    /**
     * 标记当前通道是否处于连接状态。
     */
    private boolean isConnected = false;
    /**
     * 连接名称，通常为目标主机名或 IP。
     */
    private final String name;
    /**
     * 待处理的终端大小配置。
     */
    private Dimension pendingTermSize;

    /**
     * 构造一个新的 SshTtyConnector 实例。
     *
     * @param config 会话配置信息
     * @param sshService SSH 服务实例
     */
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
                throw new ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED, "Failed to open shell channel", e);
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
            int len = reader.read(chars, offset, length);
            if (len > 0 && name != null) {
                String chunk = new String(chars, offset, len);
                TerminalContextAnalyzer.getInstance().onDataReceived(name, chunk);
            }
            return len;
        }
        return -1;
    }

    private final StringBuilder commandBuf = new StringBuilder();

    @Override
    public void write(byte[] bytes) throws IOException {
        if (writer != null) {
            writer.write(bytes);
            writer.flush();
            interceptCommand(new String(bytes, StandardCharsets.UTF_8));
        }
    }

    private static final Pattern ANSI_ESCAPE_PATTERN = Pattern.compile("\u001b\\[[0-9;?]*[a-zA-Z~]|\u001bO[P-S]|\u001b");

    private void interceptCommand(String str) {
        if (str == null || str.isEmpty()) return;

        // 如果用户按了 方向上/方向下 键 (\u001b[A / \u001b[B)，说明在终端翻阅了历史命令，清空本地缓冲
        if (str.contains("\u001b[A") || str.contains("\u001b[B")) {
            commandBuf.setLength(0);
            return;
        }

        // 过滤掉 Focus \u001b[I、括号粘贴 \u001b[200~ 等 ANSI 控制序列
        String cleanStr = ANSI_ESCAPE_PATTERN.matcher(str).replaceAll("");
        if (cleanStr.isEmpty()) return;

        for (int i = 0; i < cleanStr.length(); i++) {
            char c = cleanStr.charAt(i);
            if (c == '\r' || c == '\n') {
                String cmd = commandBuf.toString().trim();
                if (!cmd.isEmpty()) {
                    EventBusManager.post(new CommandExecutedEvent(cmd));
                }
                commandBuf.setLength(0);
            } else if (c == '\b' || c == '\u007F') { // 退格或删除键
                if (commandBuf.length() > 0) {
                    commandBuf.setLength(commandBuf.length() - 1);
                }
            } else if (c == '\u0003' || c == '\u0015') { // 快捷键 Ctrl+C 或 Ctrl+U
                commandBuf.setLength(0);
            } else if (c == '\u0017') { // 快捷键 Ctrl+W
                int lastSpace = commandBuf.lastIndexOf(" ");
                if (lastSpace >= 0) {
                    commandBuf.setLength(lastSpace);
                } else {
                    commandBuf.setLength(0);
                }
            } else if (c >= 32) { // 允许所有可打印字符，包括双引号、单引号、中文等 (c >= 32)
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
            Thread.sleep(AppConstants.SSH_TTY_CONNECT_DELAY_MS);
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
