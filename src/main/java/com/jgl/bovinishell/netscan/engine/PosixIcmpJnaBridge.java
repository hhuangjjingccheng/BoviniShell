package com.jgl.bovinishell.netscan.engine;

import com.jgl.bovinishell.netscan.LanScanConfigValidator;
import com.jgl.bovinishell.netscan.model.PingResult;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.WindowsWindowUtils;
import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * macOS / Linux POSIX {@code libc} 非特权 {@code SOCK_DGRAM + IPPROTO_ICMP} 唯一 JNA 隔离门面。
 * <p>
 * 在 macOS（普通用户默认允许）及开启 {@code net.ipv4.ping_group_range} 的现代 Linux 上，
 * 可在不提权、不派生子进程的前提下达到毫秒级内核 ICMP 扫描吞吐；若宿主机内核拒绝创建 DGRAM ICMP 套接字，
 * {@link #isAvailable()} 将返回 {@code false} 并由上层自动降级至 {@link ProcessPingFallbackEngine}。
 */
public final class PosixIcmpJnaBridge implements PingEngine {
    private static final Logger log = LoggerFactory.getLogger(PosixIcmpJnaBridge.class);

    public static final String ENGINE_NAME = "posix-dgram-icmp-jna";
    private static final int AF_INET = 2;
    private static final int SOCK_DGRAM = 2;
    private static final int IPPROTO_ICMP = 1;
    private static final short POLLIN = 0x0001;
    private static final int ICMP_ECHO_REQUEST = 8;
    private static final int ICMP_ECHO_REPLY = 0;
    private static final int ICMP_HEADER_SIZE = 8;
    private static final int PAYLOAD_SIZE = 32;
    private static final int PACKET_SIZE = ICMP_HEADER_SIZE + PAYLOAD_SIZE;
    private static final int RECV_BUFFER_SIZE = 512;
    private static final int SOCKADDR_IN_SIZE = 16;

    private static final AtomicInteger SEQUENCE_GEN = new AtomicInteger(1);
    private static final ReentrantLock LOAD_LOCK = new ReentrantLock();

    private interface LibC extends Library {
        int socket(int domain, int type, int protocol);

        int close(int fd);

        long sendto(int sockfd, Pointer buf, long len, int flags, Pointer destAddr, int addrLen);

        long recvfrom(int sockfd, Pointer buf, long len, int flags, Pointer srcAddr, Pointer addrLen);

        int poll(Pointer fds, long nfds, int timeoutMs);
    }

    private static volatile LibC cachedLibC;
    private static volatile boolean initAttempted;

    private static LibC getLibC() {
        if (WindowsWindowUtils.isWindows()) {
            return null;
        }
        if (!initAttempted) {
            loadLibC();
        }
        return cachedLibC;
    }

    private static void loadLibC() {
        LOAD_LOCK.lock();
        try {
            if (initAttempted) {
                return;
            }
            try {
                cachedLibC = Native.load("c", LibC.class);
            } catch (Throwable t) {
                log.debug("加载 POSIX libc 失败: {}", t.getMessage());
                cachedLibC = null;
            } finally {
                initAttempted = true;
            }
        } finally {
            LOAD_LOCK.unlock();
        }
    }

    @Override
    public String getName() {
        return ENGINE_NAME;
    }

    @Override
    public boolean isAvailable() {
        LibC libc = getLibC();
        if (libc == null) {
            return false;
        }
        int fd = -1;
        try {
            fd = libc.socket(AF_INET, SOCK_DGRAM, IPPROTO_ICMP);
            return fd >= 0;
        } catch (Throwable t) {
            log.debug("探测 POSIX DGRAM ICMP 不可用: {}", t.getMessage());
            return false;
        } finally {
            if (fd >= 0) {
                try {
                    libc.close(fd);
                } catch (Throwable t) {
                    log.trace("探测阶段关闭 POSIX ICMP 套接字异常: {}", t.getMessage());
                }
            }
        }
    }

    @Override
    public PingWorkerHandle openWorkerHandle() {
        LibC libc = getLibC();
        if (libc == null) {
            throw new IllegalStateException("POSIX libc is unavailable");
        }
        int fd = libc.socket(AF_INET, SOCK_DGRAM, IPPROTO_ICMP);
        if (fd < 0) {
            throw new IllegalStateException("Unable to open SOCK_DGRAM IPPROTO_ICMP socket");
        }
        return new PosixWorkerHandle(libc, fd, MacWindowUtils.isMac());
    }

    /**
     * 计算 RFC 792 标准 16 位一补码 ICMP 校验和。
     */
    static int computeIcmpChecksum(byte[] packet, int length) {
        int sum = 0;
        int i = 0;
        while (i + 1 < length) {
            int word = ((packet[i] & 0xFF) << 8) | (packet[i + 1] & 0xFF);
            sum += word;
            i += 2;
        }
        if (i < length) {
            sum += (packet[i] & 0xFF) << 8;
        }
        while ((sum >>> 16) != 0) {
            sum = (sum & 0xFFFF) + (sum >>> 16);
        }
        return (~sum) & 0xFFFF;
    }

    /**
     * 构造 40 字节标准 ICMP Echo Request 报文（8 字节头 + 32 字节 'Q' 载荷，末尾 4 字节嵌入唯一序列签名）。
     */
    static byte[] buildEchoRequestPacket(int identifier, int sequence) {
        byte[] packet = new byte[PACKET_SIZE];
        packet[0] = (byte) ICMP_ECHO_REQUEST;
        packet[1] = 0; // code = 0
        packet[2] = 0; // checksum high
        packet[3] = 0; // checksum low
        packet[4] = (byte) ((identifier >>> 8) & 0xFF);
        packet[5] = (byte) (identifier & 0xFF);
        packet[6] = (byte) ((sequence >>> 8) & 0xFF);
        packet[7] = (byte) (sequence & 0xFF);
        Arrays.fill(packet, ICMP_HEADER_SIZE, PACKET_SIZE, (byte) 'Q');
        // 在载荷头部嵌入 4 字节 magic + seq，辅助跨平台严格匹配响应（防止内核重写 id）
        packet[8] = 'B';
        packet[9] = 'P';
        packet[10] = (byte) ((sequence >>> 8) & 0xFF);
        packet[11] = (byte) (sequence & 0xFF);
        int checksum = computeIcmpChecksum(packet, PACKET_SIZE);
        packet[2] = (byte) ((checksum >>> 8) & 0xFF);
        packet[3] = (byte) (checksum & 0xFF);
        return packet;
    }

    /**
     * 校验收到的字节缓冲区是否为目标序列号对应的 ICMP Echo Reply。
     * 兼容 macOS（含 20B+ IPv4 头）与 Linux（内核剥离 IPv4 头直接返回 ICMP 头）两种行为。
     */
    static boolean isMatchingEchoReply(byte[] recv, int recvLen, int expectedSeq) {
        if (recv == null || recvLen < ICMP_HEADER_SIZE) {
            return false;
        }
        int offset = 0;
        if ((recv[0] & 0xF0) == 0x40 && recvLen >= 20 + ICMP_HEADER_SIZE) {
            int ihl = (recv[0] & 0x0F) * 4;
            if (ihl >= 20 && ihl + ICMP_HEADER_SIZE <= recvLen) {
                offset = ihl;
            }
        }
        int type = recv[offset] & 0xFF;
        int code = recv[offset + 1] & 0xFF;
        if (type != ICMP_ECHO_REPLY || code != 0) {
            return false;
        }
        int replySeq = ((recv[offset + 6] & 0xFF) << 8) | (recv[offset + 7] & 0xFF);
        if (replySeq != (expectedSeq & 0xFFFF)) {
            return false;
        }
        if (recvLen >= offset + 12) {
            return recv[offset + 8] == 'B' && recv[offset + 9] == 'P';
        }
        return true;
    }

    private static final class PosixWorkerHandle implements PingWorkerHandle {
        private final LibC libc;
        private final int fd;
        private final boolean bsdLayout;
        private final int workerId;
        private final Memory sendBuf;
        private final Memory recvBuf;
        private final Memory sockAddr;
        private final Memory pollFd;
        private volatile boolean closed;

        PosixWorkerHandle(LibC libc, int fd, boolean bsdLayout) {
            this.libc = libc;
            this.fd = fd;
            this.bsdLayout = bsdLayout;
            this.workerId = (int) (Thread.currentThread().threadId() & 0xFFFF);
            this.sendBuf = new Memory(PACKET_SIZE);
            this.recvBuf = new Memory(RECV_BUFFER_SIZE);
            this.sockAddr = new Memory(SOCKADDR_IN_SIZE);
            this.pollFd = new Memory(8);
        }

        @Override
        public PingResult ping(String ipv4, int timeoutMs) {
            if (closed) {
                return PingResult.offline(ENGINE_NAME);
            }
            byte[] ipBytes = LanScanConfigValidator.parseIpv4Bytes(ipv4);
            if (ipBytes == null) {
                return PingResult.offline(ENGINE_NAME);
            }
            int safeTimeout = Math.clamp(timeoutMs, 20, 9999);
            int seq = SEQUENCE_GEN.getAndIncrement() & 0xFFFF;
            byte[] packet = buildEchoRequestPacket(workerId, seq);
            sendBuf.write(0, packet, 0, packet.length);

            sockAddr.clear();
            if (bsdLayout) {
                // BSD / macOS sockaddr_in: uint8 sin_len, uint8 sin_family, uint16 sin_port, uint32 sin_addr
                sockAddr.setByte(0, (byte) SOCKADDR_IN_SIZE);
                sockAddr.setByte(1, (byte) AF_INET);
            } else {
                // Linux sockaddr_in: uint16 sin_family (little-endian), uint16 sin_port, uint32 sin_addr
                sockAddr.setShort(0, (short) AF_INET);
            }
            sockAddr.write(4, ipBytes, 0, 4);

            long startNs = System.nanoTime();
            long sent = libc.sendto(fd, sendBuf, PACKET_SIZE, 0, sockAddr, SOCKADDR_IN_SIZE);
            if (sent < 0) {
                return PingResult.offline(ENGINE_NAME);
            }

            long deadlineNs = startNs + safeTimeout * 1_000_000L;
            byte[] recvCopy = new byte[RECV_BUFFER_SIZE];
            while (!closed) {
                long remainMs = (deadlineNs - System.nanoTime()) / 1_000_000L;
                if (remainMs <= 0) {
                    break;
                }
                pollFd.setInt(0, fd);
                pollFd.setShort(4, POLLIN);
                pollFd.setShort(6, (short) 0);

                int ready = libc.poll(pollFd, 1L, (int) Math.min(remainMs, safeTimeout));
                if (ready <= 0) {
                    break;
                }
                short revents = pollFd.getShort(6);
                if ((revents & POLLIN) == 0) {
                    break;
                }
                long received = libc.recvfrom(fd, recvBuf, RECV_BUFFER_SIZE, 0, null, null);
                if (received <= 0) {
                    break;
                }
                int len = (int) Math.min(received, RECV_BUFFER_SIZE);
                recvBuf.read(0, recvCopy, 0, len);
                if (isMatchingEchoReply(recvCopy, len, seq)) {
                    int rttMs = (int) Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
                    return PingResult.online(rttMs, ENGINE_NAME);
                }
            }
            return PingResult.offline(ENGINE_NAME);
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            try {
                libc.close(fd);
            } catch (Throwable t) {
                log.debug("关闭 POSIX ICMP 套接字异常: {}", t.getMessage());
            }
        }
    }
}
