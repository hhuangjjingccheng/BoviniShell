package com.jgl.bovinishell.serial;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 有界环形串口原始字节流窥探缓冲区 (SerialHexTapBuffer)。
 * <p>
 * 面向嵌入式 MCU / Modbus RTU 二进制协议排障，严格限制最大驻留帧数（默认 512 帧，每帧截断至 256B），
 * 在 {@code -Xmx512m} 低内存护栏下保证堆占用恒定小于 200KB。
 */
public class SerialHexTapBuffer {
    private static final int DEFAULT_MAX_FRAMES = 512;
    private static final int MAX_FRAME_SLICE_BYTES = 256;
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
            .withZone(ZoneId.systemDefault());
    private static final HexFormat HEX = HexFormat.ofDelimiter(" ").withUpperCase();

    public enum Direction {
        RX,
        TX
    }

    public record Frame(long epochMillis, Direction direction, byte[] payload, int originalLength) {
    }

    private final int maxFrames;
    private final Deque<Frame> ring;
    private final ReentrantLock lock = new ReentrantLock();

    public SerialHexTapBuffer() {
        this(DEFAULT_MAX_FRAMES);
    }

    public SerialHexTapBuffer(int maxFrames) {
        this.maxFrames = Math.clamp(maxFrames, 32, 2048);
        this.ring = new ArrayDeque<>(this.maxFrames);
    }

    public void record(Direction direction, byte[] bytes, int offset, int length) {
        if (bytes == null || length <= 0 || offset < 0 || offset + length > bytes.length) {
            return;
        }
        int sliceLen = Math.min(length, MAX_FRAME_SLICE_BYTES);
        byte[] copy = Arrays.copyOfRange(bytes, offset, offset + sliceLen);
        Frame frame = new Frame(System.currentTimeMillis(), direction, copy, length);
        lock.lock();
        try {
            if (ring.size() >= maxFrames) {
                ring.pollFirst();
            }
            ring.addLast(frame);
        } finally {
            lock.unlock();
        }
    }

    public List<Frame> snapshot() {
        lock.lock();
        try {
            return new ArrayList<>(ring);
        } finally {
            lock.unlock();
        }
    }

    public void clear() {
        lock.lock();
        try {
            ring.clear();
        } finally {
            lock.unlock();
        }
    }

    public int size() {
        lock.lock();
        try {
            return ring.size();
        } finally {
            lock.unlock();
        }
    }

    /**
     * 格式化为标准双栏 HEX + ASCII 报文检视文本。
     */
    public String formatHexAsciiDump() {
        List<Frame> frames = snapshot();
        if (frames.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(frames.size() * 64);
        for (Frame f : frames) {
            sb.append('[').append(TS_FMT.format(Instant.ofEpochMilli(f.epochMillis()))).append("] ")
              .append(f.direction() == Direction.TX ? "TX >> " : "RX << ")
              .append('(').append(f.originalLength()).append("B)  ")
              .append(HEX.formatHex(f.payload()))
              .append("  |");
            for (byte b : f.payload()) {
                int c = b & 0xFF;
                sb.append((c >= 32 && c <= 126) ? (char) c : '.');
            }
            sb.append("|\n");
        }
        return sb.toString();
    }
}
