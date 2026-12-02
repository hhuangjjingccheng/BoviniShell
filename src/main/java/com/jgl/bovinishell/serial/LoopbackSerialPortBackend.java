package com.jgl.bovinishell.serial;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 纯内存确定性回环串口后端 (LoopbackSerialPortBackend)。
 * <p>
 * 用于无物理串口硬件的 CI 环境与自动化测试，支持验证波特率切换、交换机防丢包延时、Break 信号计数、权限拒绝与 USB 热拔插重连。
 */
public class LoopbackSerialPortBackend implements SerialPortBackend {

    private final List<SerialPortDescriptor> mockPorts = new ArrayList<>();
    private final Map<String, LoopbackChannel> activeChannels = new ConcurrentHashMap<>();
    private final Map<String, Boolean> permissionDeniedPorts = new ConcurrentHashMap<>();
    private volatile boolean autoEchoLines = false;

    public void registerMockPort(SerialPortDescriptor descriptor) {
        if (descriptor != null) {
            mockPorts.add(descriptor);
        }
    }

    public void setPermissionDenied(String portPath, boolean denied) {
        if (portPath != null) {
            permissionDeniedPorts.put(portPath, denied);
        }
    }

    public void setAutoEchoLines(boolean autoEchoLines) {
        this.autoEchoLines = autoEchoLines;
    }

    public LoopbackChannel getChannel(String portPath) {
        return activeChannels.get(portPath);
    }

    @Override
    public List<SerialPortDescriptor> listPorts() {
        return new ArrayList<>(mockPorts);
    }

    @Override
    public SerialPortChannel openPort(SerialLineConfig config) throws IOException {
        if (config == null || config.portName().isBlank()) {
            throw new IOException("Port name cannot be empty");
        }
        String path = config.portName();
        if (Boolean.TRUE.equals(permissionDeniedPorts.get(path))) {
            throw new SecurityException("Permission denied opening " + path);
        }
        LoopbackChannel existing = activeChannels.get(path);
        if (existing != null && existing.isOpen()) {
            throw new IOException("Serial port busy: " + path);
        }
        LoopbackChannel channel = new LoopbackChannel(path, config, autoEchoLines);
        activeChannels.put(path, channel);
        return channel;
    }

    public static final class LoopbackChannel implements SerialPortChannel {
        private final String portPath;
        private final LinkedBlockingQueue<Byte> rxQueue = new LinkedBlockingQueue<>();
        private final ByteArrayOutputStream txRecorded = new ByteArrayOutputStream();
        private final List<Long> txWriteTimestampsNanos = new ArrayList<>();
        private final ReentrantLock txLock = new ReentrantLock();
        private final AtomicBoolean open = new AtomicBoolean(true);
        private final AtomicInteger breakSignalsSent = new AtomicInteger(0);
        private volatile int baudRate;
        private volatile boolean dtr;
        private volatile boolean rts;
        private volatile boolean cts = true;
        private volatile boolean dsr = true;
        private volatile boolean dcd = true;
        private final boolean autoEcho;
        private volatile Runnable disconnectCallback;

        LoopbackChannel(String portPath, SerialLineConfig initialConfig, boolean autoEcho) {
            this.portPath = portPath;
            this.baudRate = initialConfig.baudRate();
            this.dtr = initialConfig.dtr();
            this.rts = initialConfig.rts();
            this.autoEcho = autoEcho;
        }

        public void simulateIncomingText(String text) {
            if (text == null) {
                return;
            }
            simulateIncomingBytes(text.getBytes(StandardCharsets.UTF_8));
        }

        public void simulateIncomingBytes(byte[] bytes) {
            if (bytes == null || !open.get()) {
                return;
            }
            for (byte b : bytes) {
                rxQueue.offer(b);
            }
        }

        public void simulateUsbUnplug() {
            if (open.compareAndSet(true, false)) {
                Runnable cb = disconnectCallback;
                if (cb != null) {
                    cb.run();
                }
            }
        }

        public byte[] getRecordedTxBytes() {
            txLock.lock();
            try {
                return txRecorded.toByteArray();
            } finally {
                txLock.unlock();
            }
        }

        public List<Long> getTxWriteTimestampsNanos() {
            txLock.lock();
            try {
                return new ArrayList<>(txWriteTimestampsNanos);
            } finally {
                txLock.unlock();
            }
        }

        public int getBreakSignalsSent() {
            return breakSignalsSent.get();
        }

        public int getCurrentBaudRate() {
            return baudRate;
        }

        @Override
        public String getPortPath() {
            return portPath;
        }

        @Override
        public boolean isOpen() {
            return open.get();
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (!open.get()) {
                return -1;
            }
            if (length <= 0) {
                return 0;
            }
            try {
                Byte first = rxQueue.poll(80, TimeUnit.MILLISECONDS);
                if (first == null) {
                    return open.get() ? 0 : -1;
                }
                int count = 0;
                buffer[offset + count++] = first;
                while (count < length) {
                    Byte next = rxQueue.poll();
                    if (next == null) {
                        break;
                    }
                    buffer[offset + count++] = next;
                }
                return count;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return 0;
            }
        }

        @Override
        public int write(byte[] buffer, int offset, int length) throws IOException {
            if (!open.get()) {
                throw new IOException("Loopback serial port closed: " + portPath);
            }
            txLock.lock();
            try {
                txRecorded.write(buffer, offset, length);
                txWriteTimestampsNanos.add(System.nanoTime());
            } finally {
                txLock.unlock();
            }
            if (autoEcho && length > 0) {
                for (int i = 0; i < length; i++) {
                    rxQueue.offer(buffer[offset + i]);
                }
            }
            return length;
        }

        @Override
        public boolean updateBaudRate(int baudRate) {
            if (!open.get() || baudRate <= 0) {
                return false;
            }
            this.baudRate = baudRate;
            return true;
        }

        @Override
        public boolean setDtr(boolean enabled) {
            if (!open.get()) {
                return false;
            }
            this.dtr = enabled;
            return true;
        }

        @Override
        public boolean setRts(boolean enabled) {
            if (!open.get()) {
                return false;
            }
            this.rts = enabled;
            return true;
        }

        @Override
        public boolean sendBreak(int durationMs) {
            if (!open.get()) {
                return false;
            }
            breakSignalsSent.incrementAndGet();
            return true;
        }

        @Override
        public SerialPinState readPinState() {
            if (!open.get()) {
                return SerialPinState.inactive();
            }
            return new SerialPinState(cts, dsr, dcd, false, dtr, rts);
        }

        @Override
        public void setOnPortDisconnected(Runnable callback) {
            this.disconnectCallback = callback;
        }

        @Override
        public void close() {
            open.set(false);
        }
    }
}
