package com.jgl.bovinishell.connection.impl;

import com.jediterm.core.util.TermSize;
import com.jediterm.terminal.TtyConnector;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.CommandExecutedEvent;
import com.jgl.bovinishell.serial.SerialHexTapBuffer;
import com.jgl.bovinishell.serial.SerialLineConfig;
import com.jgl.bovinishell.serial.SerialPortChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 串口 JediTerm 终端桥接连接器 (SerialTtyConnector)。
 * <p>
 * 核心能力：
 * <ol>
 *   <li>增量流式 UTF-8 解码器（防止跨帧多字节中文被截断乱码）；</li>
 *   <li>面向华为/思科网络交换机的字符间/行间防硬件 FIFO 溢出节流写入（支持 Ctrl+C 立即取消排队）；</li>
 *   <li>可配置换行符（CR / CRLF / LF）与半双工本地回显（Local Echo）；</li>
 *   <li>双向原始帧实时抄送至 {@link SerialHexTapBuffer} 供十六进制报文监视。</li>
 * </ol>
 */
public class SerialTtyConnector implements TtyConnector {
    private static final Logger log = LoggerFactory.getLogger(SerialTtyConnector.class);
    private static final int READ_CHUNK_BYTES = 1024;
    private static final int MAX_COMMAND_BUF_LENGTH = 8192;

    private final String name;
    private final SerialPortChannel channel;
    private volatile SerialLineConfig lineConfig;
    private final SerialHexTapBuffer hexTapBuffer;

    private final CharsetDecoder utf8Decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE);
    private final ByteBuffer pendingReadBytes = ByteBuffer.allocate(READ_CHUNK_BYTES * 2);
    private final LinkedBlockingQueue<Character> localEchoQueue = new LinkedBlockingQueue<>(4096);
    private final ReentrantLock writeLock = new ReentrantLock();
    private final StringBuilder commandBuf = new StringBuilder();
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicBoolean disconnectNotified = new AtomicBoolean(false);
    private final AtomicBoolean cancelPacedWriteFlag = new AtomicBoolean(false);
    private final CountDownLatch closeLatch = new CountDownLatch(1);
    private volatile Runnable onDisconnectCallback;

    public SerialTtyConnector(String name,
                              SerialPortChannel channel,
                              SerialLineConfig lineConfig,
                              SerialHexTapBuffer hexTapBuffer) {
        this.name = (name != null && !name.isBlank()) ? name : "Serial Console";
        this.channel = Objects.requireNonNull(channel, "SerialPortChannel must not be null");
        this.lineConfig = lineConfig != null ? lineConfig : SerialLineConfig.embeddedLinuxPreset(channel.getPortPath());
        this.hexTapBuffer = hexTapBuffer != null ? hexTapBuffer : new SerialHexTapBuffer();
        this.pendingReadBytes.flip();
        this.channel.setOnPortDisconnected(this::markDisconnected);
    }

    public void setOnDisconnectCallback(Runnable callback) {
        this.onDisconnectCallback = callback;
    }

    public void updateLineConfig(SerialLineConfig updated) {
        if (updated != null) {
            this.lineConfig = updated;
        }
    }

    public void cancelPendingPacedWrite() {
        cancelPacedWriteFlag.set(true);
    }

    public void markDisconnected() {
        if (disconnectNotified.compareAndSet(false, true)) {
            closeLatch.countDown();
            Runnable cb = onDisconnectCallback;
            if (cb != null) {
                try {
                    cb.run();
                } catch (Exception e) {
                    log.debug("Serial disconnect callback error: {}", e.getMessage());
                }
            }
        }
    }

    @Override
    public int read(char[] chars, int offset, int length) throws IOException {
        if (length <= 0) {
            return 0;
        }
        byte[] rawBuf = new byte[READ_CHUNK_BYTES];
        while (!closed.get() && channel.isOpen()) {
            // 1. 优先消费本地回显字符队列
            int echoed = drainLocalEcho(chars, offset, length);
            if (echoed > 0) {
                return echoed;
            }

            // 2. 读取物理串口字节并增量解码 UTF-8
            int n = channel.read(rawBuf, 0, rawBuf.length);
            if (n < 0) {
                markDisconnected();
                return -1;
            }
            if (n == 0) {
                continue;
            }
            hexTapBuffer.record(SerialHexTapBuffer.Direction.RX, rawBuf, 0, n);

            pendingReadBytes.compact();
            int writable = Math.min(n, pendingReadBytes.remaining());
            pendingReadBytes.put(rawBuf, 0, writable);
            pendingReadBytes.flip();

            CharBuffer outBuf = CharBuffer.wrap(chars, offset, length);
            utf8Decoder.decode(pendingReadBytes, outBuf, false);
            int produced = outBuf.position() - offset;
            if (produced > 0) {
                return produced;
            }
        }
        markDisconnected();
        return -1;
    }

    private int drainLocalEcho(char[] chars, int offset, int length) {
        Character first = localEchoQueue.poll();
        if (first == null) {
            return 0;
        }
        int count = 0;
        chars[offset + count++] = first;
        while (count < length) {
            Character next = localEchoQueue.poll();
            if (next == null) {
                break;
            }
            chars[offset + count++] = next;
        }
        return count;
    }

    @Override
    public void write(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length == 0 || !isConnected()) {
            return;
        }
        // Ctrl+C (0x03) 立即中止正在排队的大段交换机粘贴节流
        if (bytes.length == 1 && bytes[0] == 0x03) {
            cancelPacedWriteFlag.set(true);
        }

        SerialLineConfig cfg = this.lineConfig;
        byte[] normalized = normalizeLineEndings(bytes, cfg.lineEndingBytes());

        writeLock.lock();
        try {
            cancelPacedWriteFlag.set(false);
            int charDelay = cfg.interCharDelayMs();
            int lineDelay = cfg.interLineDelayMs();

            if ((charDelay <= 0 && lineDelay <= 0) || normalized.length <= 1) {
                channel.write(normalized, 0, normalized.length);
                hexTapBuffer.record(SerialHexTapBuffer.Direction.TX, normalized, 0, normalized.length);
            } else {
                writeWithSwitchPacing(normalized, charDelay, lineDelay);
            }

            if (cfg.localEcho()) {
                String echoText = new String(normalized, StandardCharsets.UTF_8);
                for (int i = 0; i < echoText.length(); i++) {
                    localEchoQueue.offer(echoText.charAt(i));
                }
            }
            interceptCommand(new String(bytes, StandardCharsets.UTF_8));
        } catch (IOException e) {
            log.warn("Serial port write error on {}: {}", name, e.getMessage());
            markDisconnected();
            throw e;
        } finally {
            writeLock.unlock();
        }
    }

    private void writeWithSwitchPacing(byte[] data, int charDelayMs, int lineDelayMs) throws IOException {
        int lineStart = 0;
        for (int i = 0; i < data.length; i++) {
            if (cancelPacedWriteFlag.get() || closed.get() || !channel.isOpen()) {
                break;
            }
            byte b = data[i];
            if (charDelayMs > 0) {
                channel.write(data, i, 1);
                hexTapBuffer.record(SerialHexTapBuffer.Direction.TX, data, i, 1);
                boolean isLineEnd = (b == '\n') || (b == '\r' && (i + 1 >= data.length || data[i + 1] != '\n'));
                sleepQuietly(isLineEnd && lineDelayMs > 0 ? lineDelayMs : charDelayMs);
            } else {
                boolean isLineEnd = (b == '\n') || (b == '\r' && (i + 1 >= data.length || data[i + 1] != '\n'));
                if (isLineEnd || i == data.length - 1) {
                    int len = i - lineStart + 1;
                    channel.write(data, lineStart, len);
                    hexTapBuffer.record(SerialHexTapBuffer.Direction.TX, data, lineStart, len);
                    lineStart = i + 1;
                    if (isLineEnd && lineDelayMs > 0 && i < data.length - 1) {
                        sleepQuietly(lineDelayMs);
                    }
                }
            }
        }
    }

    static byte[] normalizeLineEndings(byte[] raw, byte[] targetEnding) {
        if (raw == null || raw.length == 0 || targetEnding == null) {
            return raw;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(raw.length + 4);
        for (int i = 0; i < raw.length; i++) {
            byte b = raw[i];
            if (b == '\r') {
                if (i + 1 < raw.length && raw[i + 1] == '\n') {
                    i++;
                }
                out.writeBytes(targetEnding);
            } else if (b == '\n') {
                out.writeBytes(targetEnding);
            } else {
                out.write(b);
            }
        }
        return out.toByteArray();
    }

    private static void sleepQuietly(int millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void interceptCommand(String text) {
        for (char c : text.toCharArray()) {
            if (c == '\r' || c == '\n') {
                String cmd = commandBuf.toString().strip();
                if (!cmd.isEmpty()) {
                    EventBusManager.post(new CommandExecutedEvent(cmd));
                }
                commandBuf.setLength(0);
            } else if (c == '\b' || c == 127) {
                if (!commandBuf.isEmpty()) {
                    commandBuf.deleteCharAt(commandBuf.length() - 1);
                }
            } else if (c >= 32 && commandBuf.length() < MAX_COMMAND_BUF_LENGTH) {
                commandBuf.append(c);
            }
        }
    }

    @Override
    public void write(String s) throws IOException {
        if (s != null && !s.isEmpty()) {
            write(s.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Override
    public boolean isConnected() {
        return !closed.get() && channel.isOpen();
    }

    @Override
    public int waitFor() throws InterruptedException {
        closeLatch.await();
        return 0;
    }

    @Override
    public boolean ready() {
        return !localEchoQueue.isEmpty() || isConnected();
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public void resize(TermSize termSize) {
        // 物理 UART 串口无带内 SIGWINCH 窗口协商帧，保持静默兼容
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            cancelPacedWriteFlag.set(true);
            channel.close();
            markDisconnected();
        }
    }
}
