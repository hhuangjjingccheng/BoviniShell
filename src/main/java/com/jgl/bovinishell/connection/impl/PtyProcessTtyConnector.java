package com.jgl.bovinishell.connection.impl;

import com.jediterm.core.util.TermSize;
import com.jediterm.terminal.TtyConnector;
import com.pty4j.PtyProcess;
import com.pty4j.WinSize;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.CommandExecutedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Dimension;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 原生 PTY 终端连接器实现。
 * <p>
 * 深度桥接 JetBrains Pty4J 原生伪终端进程 (Unix /dev/ptmx, Windows ConPTY)
 * 与 JediTerm 终端模拟器，支持毫秒级终端尺寸动态变更 (SIGWINCH)、全屏 TUI 程序 (vim, top)、
 * 语法高亮与 Tab 自动补全。
 */
public class PtyProcessTtyConnector implements TtyConnector {
    private static final Logger log = LoggerFactory.getLogger(PtyProcessTtyConnector.class);

    private final PtyProcess ptyProcess;
    private final String name;
    private final InputStream rawInputStream;
    private final InputStreamReader reader;
    private final OutputStream writer;
    private static final int MAX_COMMAND_BUF_LENGTH = 8192;
    private final StringBuilder commandBuf = new StringBuilder();
    private final AtomicBoolean disconnectNotified = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private volatile boolean isConnected;
    private volatile Runnable onDisconnectCallback;

    public PtyProcessTtyConnector(String name, PtyProcess ptyProcess) {
        this.name = name != null ? name : "Local Terminal";
        this.ptyProcess = Objects.requireNonNull(ptyProcess, "ptyProcess must not be null");
        this.rawInputStream = ptyProcess.getInputStream();
        this.reader = new InputStreamReader(this.rawInputStream, StandardCharsets.UTF_8);
        this.writer = ptyProcess.getOutputStream();
        this.isConnected = true;
    }

    public void setOnDisconnectCallback(Runnable callback) {
        this.onDisconnectCallback = callback;
    }

    public void markDisconnected() {
        this.isConnected = false;
        if (disconnectNotified.compareAndSet(false, true)) {
            Runnable callback = this.onDisconnectCallback;
            if (callback != null) {
                try {
                    callback.run();
                } catch (Exception e) {
                    log.debug("Error in PTY disconnect callback: {}", e.getMessage());
                }
            }
        }
    }

    @Override
    public int read(char[] chars, int offset, int length) throws IOException {
        if (reader == null || !isConnected) {
            return -1;
        }
        try {
            // 允许在进程退出瞬间继续排空内核 PTY 缓冲区残留输出（如 logout 提示），直至真实 EOF (-1) 或 EIO
            int n = reader.read(chars, offset, length);
            if (n < 0) {
                markDisconnected();
            }
            return n;
        } catch (IOException e) {
            markDisconnected();
            throw e;
        }
    }

    @Override
    public void write(byte[] bytes) throws IOException {
        if (!isConnected() || writer == null) return;
        try {
            writer.write(bytes);
            writer.flush();
            interceptCommand(new String(bytes, StandardCharsets.UTF_8));
        } catch (IOException e) {
            log.warn("Failed to write to local PTY: {}", e.getMessage());
            markDisconnected();
        }
    }

    @Override
    public void write(String s) throws IOException {
        if (s != null) {
            write(s.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Override
    public boolean isConnected() {
        return isConnected && ptyProcess != null && ptyProcess.isAlive();
    }

    @Override
    public int waitFor() throws InterruptedException {
        if (ptyProcess != null) {
            return ptyProcess.waitFor();
        }
        return 0;
    }

    @Override
    public boolean ready() throws IOException {
        return reader != null && reader.ready();
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public void resize(TermSize termSize) {
        if (ptyProcess != null && termSize != null && isConnected()) {
            try {
                ptyProcess.setWinSize(new WinSize(termSize.getColumns(), termSize.getRows()));
            } catch (Exception e) {
                log.debug("Failed to setWinSize on local PTY: {}", e.getMessage());
            }
        }
    }

    @Override
    public void resize(Dimension termSize, Dimension pixelSize) {
        if (ptyProcess != null && termSize != null && isConnected()) {
            try {
                ptyProcess.setWinSize(new WinSize(termSize.width, termSize.height));
            } catch (Exception e) {
                log.debug("Failed to setWinSize on local PTY: {}", e.getMessage());
            }
        }
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        log.info("PtyProcessTtyConnector.close() called for {}", name);
        markDisconnected();

        // 必须先终止子进程并关闭底层 rawInputStream 解除 reader.read() 阻塞，再异步关闭 InputStreamReader，
        // 避免在 EDT 上调用 reader.close() 时与阻塞读线程争夺 StreamDecoder.lock 导致界面永久卡死。
        Runnable closeTask = () -> {
            if (ptyProcess != null && ptyProcess.isAlive()) {
                try {
                    // 优雅递归终止子进程树，防止后台命令成为僵尸孤儿进程
                    ptyProcess.descendants().forEach(ProcessHandle::destroy);
                    ptyProcess.destroy();
                } catch (Exception e) {
                    log.debug("Failed to destroy child processes gracefully, forcing: {}", e.getMessage());
                    try {
                        ptyProcess.destroyForcibly();
                    } catch (Exception ex) {
                        log.trace("强制销毁 PTY 进程异常: {}", ex.getMessage());
                    }
                }
            }
            try {
                if (rawInputStream != null) {
                    rawInputStream.close();
                }
            } catch (Exception e) {
                log.trace("关闭 PTY rawInputStream 异常: {}", e.getMessage());
            }
            try {
                if (writer != null) {
                    writer.close();
                }
            } catch (Exception e) {
                log.trace("关闭 PTY writer 异常: {}", e.getMessage());
            }
            try {
                if (reader != null) {
                    reader.close();
                }
            } catch (Exception e) {
                log.trace("关闭 PTY reader 异常: {}", e.getMessage());
            }
        };

        if (AppExecutors.isShuttingDown()) {
            closeTask.run();
        } else {
            try {
                AppExecutors.virtualExecutor().execute(closeTask);
            } catch (RuntimeException ignored) {
                closeTask.run();
            }
        }
    }

    public PtyProcess getPtyProcess() {
        return ptyProcess;
    }

    /**
     * 捕获用户键入的回车命令，发布命令执行事件以支持全局审计和快捷命令追踪
     */
    private void interceptCommand(String str) {
        if (str == null || str.isEmpty()) return;
        if (str.contains("\u001B")) {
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
            } else if (c == '\b' || c == '\u007F') {
                if (commandBuf.length() > 0) {
                    commandBuf.setLength(commandBuf.length() - 1);
                }
            } else if (c == '\u0003' || c == '\u0015') {
                commandBuf.setLength(0);
            } else if (c == '\u0017') {
                int lastSpace = commandBuf.lastIndexOf(" ");
                if (lastSpace >= 0) {
                    commandBuf.setLength(lastSpace);
                } else {
                    commandBuf.setLength(0);
                }
            } else if (c >= 32) {
                if (commandBuf.length() < MAX_COMMAND_BUF_LENGTH) {
                    commandBuf.append(c);
                }
            }
        }
    }
}
