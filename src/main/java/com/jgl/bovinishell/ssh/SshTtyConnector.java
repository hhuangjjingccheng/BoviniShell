package com.jgl.bovinishell.ssh;

import com.jediterm.core.util.TermSize;
import com.jediterm.terminal.TtyConnector;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.event.CommandExecutedEvent;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import org.apache.sshd.client.channel.ChannelShell;
import org.apache.sshd.common.channel.Channel;
import org.apache.sshd.common.channel.ChannelListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Dimension;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

@SuppressWarnings("deprecation")

/**
 * TTY 连接器实现，负责桥接 JediTerm 终端模拟器和 Apache MINA SSHD 的 SSH Shell 通道。
 */
public class SshTtyConnector implements TtyConnector {
    private static final Logger log = LoggerFactory.getLogger(SshTtyConnector.class);
    private static final int PIPE_BUFFER_SIZE = 64 * 1024; // 64KB 高吞吐管道缓冲区
    private static final int DEFAULT_COLUMNS = 120;
    private static final int DEFAULT_ROWS = 40;

    private final SshService sshService;
    private final String name;
    private final StringBuilder commandBuf = new StringBuilder();

    private ChannelShell channel;
    private PipedInputStream in;
    private PipedOutputStream out;
    private PipedOutputStream inWrite;
    private PipedInputStream inRead;
    private InputStreamReader reader;
    private OutputStream writer;
    private volatile boolean isConnected = false;
    private final AtomicBoolean isClosing = new AtomicBoolean(false);

    public SshTtyConnector(SessionConfig config, SshService sshService) {
        this(config, sshService, DEFAULT_COLUMNS, DEFAULT_ROWS);
    }

    public SshTtyConnector(SessionConfig config, SshService sshService, int cols, int rows) {
        this.sshService = sshService;
        this.name = config.getHost();
        if (sshService.getSession() != null) {
            try {
                channel = sshService.getSession().createShellChannel();
                channel.setPtyType("xterm-256color");
                channel.setPtyColumns(cols > 0 ? cols : DEFAULT_COLUMNS);
                channel.setPtyLines(rows > 0 ? rows : DEFAULT_ROWS);

                // 扩容管道缓冲区至 64KB，极大降低高并发/大输出下的锁竞争与上下文切换
                in = new PipedInputStream(PIPE_BUFFER_SIZE);
                out = new PipedOutputStream(in);
                channel.setOut(out);
                channel.setErr(out);

                inWrite = new PipedOutputStream();
                inRead = new PipedInputStream(inWrite, PIPE_BUFFER_SIZE);
                channel.setIn(inRead);

                reader = new InputStreamReader(in, StandardCharsets.UTF_8);
                writer = inWrite;
                channel.addChannelListener(new ChannelListener() {
                    @Override
                    public void channelClosed(Channel closedChannel, Throwable reason) {
                        close();
                    }
                });
                channel.open();
                isConnected = true;
            } catch (Exception e) {
                throw new ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED, "Failed to open shell channel", e);
            }
        }
    }

    @Override
    public void close() {
        if (!isClosing.compareAndSet(false, true)) {
            return;
        }
        log.info("SshTtyConnector.close() called for {}", name);
        isConnected = false;

        // 1. 优先关闭管道流与字符流，打破管道阻塞，唤醒正在等待输入数据的 JediTerm reader 线程
        try {
            if (writer != null) writer.close();
        } catch (Exception ignored) {}
        try {
            if (reader != null) reader.close();
        } catch (Exception ignored) {}
        try {
            if (out != null) out.close();
        } catch (Exception ignored) {}
        try {
            if (in != null) in.close();
        } catch (Exception ignored) {}
        try {
            if (inWrite != null) inWrite.close();
        } catch (Exception ignored) {}
        try {
            if (inRead != null) inRead.close();
        } catch (Exception ignored) {}

        // 2. 异步释放底层 ChannelShell，绝不阻塞当前调用线程（规避在 SSHD 回调线程中重入等待自身的死锁，及在 EDT 上造成卡死）
        ChannelShell ch = this.channel;
        this.channel = null;
        if (ch != null && !ch.isClosed()) {
            if (AppExecutors.isShuttingDown()) {
                try {
                    ch.close(true);
                } catch (Exception ignored) {
                }
            } else {
                try {
                    AppExecutors.sshVirtualExecutor().execute(() -> {
                        try {
                            ch.close(true);
                        } catch (Exception ignored) {
                        }
                    });
                } catch (RuntimeException ignored) {
                    try {
                        ch.close(true);
                    } catch (Exception ignored2) {
                    }
                }
            }
        }
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public int read(char[] chars, int offset, int length) throws IOException {
        if (reader != null && isConnected) {
            return reader.read(chars, offset, length);
        }
        return -1;
    }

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
        // 如果包含转义字符 (Escape, ASCII 27)，说明用户按了方向键等控制键，清空当前行缓存
        if (str.contains("\u001B") || str.contains("\033")) {
            commandBuf.setLength(0);
            return;
        }
        for (int i = 0; i < str.length(); i++) {
            char c = str.charAt(i);
            if (c == '\r' || c == '\n') {
                String cmd = commandBuf.toString().trim();
                if (!cmd.isEmpty()) {
                    EventBusManager.post(new CommandExecutedEvent(cmd));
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
        return isConnected && channel != null && channel.isOpen();
    }

    @Override
    public void write(String s) throws IOException {
        write(s.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public int waitFor() throws InterruptedException {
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
    public void resize(TermSize termSize) {
        if (channel != null && termSize != null && isConnected) {
            try {
                channel.sendWindowChange(termSize.getColumns(), termSize.getRows());
            } catch (IOException e) {
                log.debug("Failed to send window change: {}", e.getMessage());
            }
        }
    }

    @Override
    public void resize(Dimension termSize, Dimension pixelSize) {
        if (channel != null && termSize != null && isConnected) {
            try {
                channel.sendWindowChange(termSize.width, termSize.height);
            } catch (IOException e) {
                log.debug("Failed to send window change: {}", e.getMessage());
            }
        }
    }
}
