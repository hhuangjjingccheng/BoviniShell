package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.jediterm.core.util.TermSize;
import com.jediterm.terminal.TtyConnector;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.impl.PtyProcessTtyConnector;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ssh.SshTtyConnector;
import com.pty4j.PtyProcess;
import com.pty4j.WinSize;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 终端重连闪电图标点击防 EDT 卡死 / StreamDecoder 死锁回归测试。
 */
class TerminalReconnectDeadlockTest {

    @BeforeAll
    static void setUpAll() {
        System.setProperty("java.awt.headless", "true");
        try {
            FlatDarkLaf.setup();
        } catch (Throwable ignored) {
        }
    }

    @Test
    @Timeout(value = 5, unit = TimeUnit.SECONDS)
    @DisplayName("验证 SshTtyConnector 在读线程阻塞持有 StreamDecoder.lock 时调用 close() 不发生永久死锁")
    void testSshTtyConnectorCloseDoesNotDeadlockWhileReaderIsBlocked() throws Exception {
        SessionConfig cfg = new SessionConfig();
        cfg.setHost("192.0.2.99");
        SshService dummyService = new SshService();
        SshTtyConnector connector = new SshTtyConnector(cfg, dummyService);

        PipedInputStream pipeIn = new PipedInputStream(4096);
        PipedOutputStream pipeOut = new PipedOutputStream(pipeIn);
        PipedOutputStream inWrite = new PipedOutputStream();
        PipedInputStream inRead = new PipedInputStream(inWrite, 4096);
        InputStreamReader reader = new InputStreamReader(pipeIn, StandardCharsets.UTF_8);

        setField(connector, "in", pipeIn);
        setField(connector, "out", pipeOut);
        setField(connector, "inWrite", inWrite);
        setField(connector, "inRead", inRead);
        setField(connector, "reader", reader);
        setField(connector, "writer", inWrite);
        setField(connector, "isConnected", true);

        CountDownLatch readerEntered = new CountDownLatch(1);
        CountDownLatch readerExited = new CountDownLatch(1);
        AtomicInteger readResult = new AtomicInteger(999);

        Thread readerThread = new Thread(() -> {
            readerEntered.countDown();
            try {
                char[] buf = new char[256];
                readResult.set(connector.read(buf, 0, buf.length));
            } catch (IOException ignored) {
                readResult.set(-1);
            } finally {
                readerExited.countDown();
            }
        }, "test-ssh-reader");
        readerThread.setDaemon(true);
        readerThread.start();

        assertTrue(readerEntered.await(1, TimeUnit.SECONDS));
        // 等待读线程真正阻塞进 PipedInputStream.read() 并持有 InputStreamReader.StreamDecoder.lock
        long waitDeadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(500);
        while (readerThread.getState() != Thread.State.TIMED_WAITING
                && readerThread.getState() != Thread.State.WAITING
                && System.nanoTime() < waitDeadline) {
            Thread.yield();
        }

        long startNs = System.nanoTime();
        connector.close();
        long closeElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);

        assertTrue(closeElapsedMs < 500, "SshTtyConnector.close() 必须毫秒级返回且不得与读线程互锁 (actual=" + closeElapsedMs + "ms)");
        assertTrue(readerExited.await(2, TimeUnit.SECONDS), "关闭底层管道后，阻塞中的读线程应立即被唤醒并安全退出");
        assertEquals(-1, readResult.get());
    }

    @Test
    @Timeout(value = 5, unit = TimeUnit.SECONDS)
    @DisplayName("验证 PtyProcessTtyConnector 在读线程阻塞持有 StreamDecoder.lock 时调用 close() 不发生永久死锁")
    void testPtyProcessTtyConnectorCloseDoesNotDeadlockWhileReaderIsBlocked() throws Exception {
        BlockingMockPtyProcess mockProcess = new BlockingMockPtyProcess();
        PtyProcessTtyConnector connector = new PtyProcessTtyConnector("Local Test", mockProcess);

        CountDownLatch readerEntered = new CountDownLatch(1);
        CountDownLatch readerExited = new CountDownLatch(1);

        Thread readerThread = new Thread(() -> {
            readerEntered.countDown();
            try {
                char[] buf = new char[256];
                connector.read(buf, 0, buf.length);
            } catch (IOException ignored) {
                // 正常因进程销毁与流关闭退出
            } finally {
                readerExited.countDown();
            }
        }, "test-pty-reader");
        readerThread.setDaemon(true);
        readerThread.start();

        assertTrue(readerEntered.await(1, TimeUnit.SECONDS));
        assertTrue(mockProcess.readStartedLatch.await(1, TimeUnit.SECONDS), "读线程应已进入底层 InputStream.read()");

        long startNs = System.nanoTime();
        connector.close();
        long closeElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);

        assertTrue(closeElapsedMs < 500, "PtyProcessTtyConnector.close() 必须非阻塞返回 (actual=" + closeElapsedMs + "ms)");
        assertTrue(readerExited.await(2, TimeUnit.SECONDS), "销毁进程后，阻塞中的 PTY 读线程应迅速退出");
        assertTrue(mockProcess.destroyed.get(), "关闭时应异步销毁底层 PTY 进程");
    }

    @Test
    @Timeout(value = 5, unit = TimeUnit.SECONDS)
    @DisplayName("验证 SwingTerminalPanel.prepareForReconnect() 将慢关闭连接器卸载至异步线程，绝不阻塞调用线程")
    void testPrepareForReconnectDoesNotBlockCallerOnSlowConnectorClose() throws Exception {
        SwingTerminalPanel panel = new SwingTerminalPanel();
        CountDownLatch closeInvoked = new CountDownLatch(1);
        CountDownLatch allowCloseToFinish = new CountDownLatch(1);

        TtyConnector slowConnector = new TtyConnector() {
            @Override
            public void close() {
                closeInvoked.countDown();
                try {
                    allowCloseToFinish.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            @Override
            public String getName() {
                return "SlowConnector";
            }

            @Override
            public int read(char[] buf, int offset, int length) {
                return -1;
            }

            @Override
            public void write(byte[] bytes) {
            }

            @Override
            public boolean isConnected() {
                return true;
            }

            @Override
            public void write(String string) {
            }

            @Override
            public int waitFor() {
                return 0;
            }

            @Override
            public boolean ready() {
                return false;
            }

            @Override
            public void resize(TermSize termSize) {
            }
        };

        setField(panel, "ttyConnector", slowConnector);

        long startNs = System.nanoTime();
        panel.prepareForReconnect();
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);

        try {
            assertTrue(panel.isReconnecting(), "prepareForReconnect 后应进入重连中状态");
            assertTrue(elapsedMs < 300, "prepareForReconnect 必须在 EDT 上立即返回，不能同步等待旧连接关闭 (actual=" + elapsedMs + "ms)");
            assertTrue(closeInvoked.await(1, TimeUnit.SECONDS), "旧连接器的 close() 应在后台虚拟线程中被异步调用");
        } finally {
            allowCloseToFinish.countDown();
        }
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(fieldName);
        f.setAccessible(true);
        f.set(target, value);
    }

    private static final class BlockingMockPtyProcess extends PtyProcess {
        final CountDownLatch readStartedLatch = new CountDownLatch(1);
        final CountDownLatch unblockReadLatch = new CountDownLatch(1);
        final AtomicBoolean destroyed = new AtomicBoolean(false);
        private final InputStream blockingIn = new InputStream() {
            @Override
            public int read() throws IOException {
                readStartedLatch.countDown();
                try {
                    unblockReadLatch.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return -1;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                readStartedLatch.countDown();
                try {
                    unblockReadLatch.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return -1;
            }

            @Override
            public void close() {
                unblockReadLatch.countDown();
            }
        };
        private final OutputStream out = new ByteArrayOutputStream();

        @Override
        public void setWinSize(WinSize winSize) {
        }

        @Override
        public WinSize getWinSize() {
            return new WinSize(80, 24);
        }

        @Override
        public OutputStream getOutputStream() {
            return out;
        }

        @Override
        public InputStream getInputStream() {
            return blockingIn;
        }

        @Override
        public InputStream getErrorStream() {
            return InputStream.nullInputStream();
        }

        @Override
        public int waitFor() throws InterruptedException {
            unblockReadLatch.await();
            return 0;
        }

        @Override
        public int exitValue() {
            return 0;
        }

        @Override
        public boolean isAlive() {
            return !destroyed.get();
        }

        @Override
        public void destroy() {
            destroyed.set(true);
            unblockReadLatch.countDown();
        }
    }
}
