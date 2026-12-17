package com.jgl.bovinishell.netscan.engine;

import com.jgl.bovinishell.netscan.LanScanConfigValidator;
import com.jgl.bovinishell.netscan.model.PingResult;
import com.jgl.bovinishell.utils.WindowsWindowUtils;
import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Windows {@code IPHLPAPI.DLL} 唯一 JNA 隔离门面 (WindowsIcmpJnaBridge)。
 * <p>
 * 架构要点：
 * <ul>
 *   <li>直接复用 BoviniShell 已引入的核心 {@code net.java.dev.jna:jna}，零新增 {@code jna-platform} 依赖；</li>
 *   <li>免管理员权限（普通用户 {@code asInvoker} 即可调用 {@code IcmpCreateFile}/{@code IcmpSendEcho}）；</li>
 *   <li>规避 64 位 Windows {@code ICMP_ECHO_REPLY32} 结构体对齐差异：分配 1024 字节原生 {@link Memory}
 *       并按固定字节偏移读取 {@code Status}（offset 4）与 {@code RoundTripTime}（offset 8）；</li>
 *   <li>附带封装 {@code GetIpNetTable} 供本机 ARP 缓存 MAC 地址零依赖解析。</li>
 * </ul>
 */
public final class WindowsIcmpJnaBridge implements PingEngine {
    private static final Logger log = LoggerFactory.getLogger(WindowsIcmpJnaBridge.class);

    public static final String ENGINE_NAME = "windows-iphlpapi-jna";
    private static final int PAYLOAD_SIZE = 32;
    private static final int REPLY_BUFFER_SIZE = 1024;
    private static final int IP_SUCCESS = 0;
    private static final int ERROR_INSUFFICIENT_BUFFER = 122;
    private static final int MIB_IPNET_TYPE_INVALID = 2;
    private static final long INVALID_HANDLE_VALUE_64 = -1L;
    private static final long INVALID_HANDLE_VALUE_32 = 0xFFFFFFFFL;

    /**
     * Windows {@code IPHLPAPI.DLL} 最小化原生函数映射（仅声明本项目用到的 4 个符号）。
     */
    private interface IpHlpApi extends Library {
        Pointer IcmpCreateFile();

        boolean IcmpCloseHandle(Pointer icmpHandle);

        int IcmpSendEcho(
                Pointer icmpHandle,
                int destinationAddress,
                Pointer requestData,
                short requestSize,
                Pointer requestOptions,
                Pointer replyBuffer,
                int replySize,
                int timeout
        );

        int GetIpNetTable(
                Pointer pIpNetTable,
                IntByReference pdwSize,
                boolean bOrder
        );
    }

    private static volatile IpHlpApi cachedApi;
    private static volatile boolean initAttempted;

    private static IpHlpApi getApi() {
        if (!WindowsWindowUtils.isWindows()) {
            return null;
        }
        if (!initAttempted) {
            synchronizedLoad();
        }
        return cachedApi;
    }

    private static final ReentrantLock LOAD_LOCK = new ReentrantLock();

    private static void synchronizedLoad() {
        LOAD_LOCK.lock();
        try {
            if (initAttempted) {
                return;
            }
            try {
                cachedApi = Native.load("iphlpapi", IpHlpApi.class);
            } catch (Throwable t) {
                log.debug("加载 Windows IPHLPAPI.DLL 失败，将降级至兜底引擎: {}", t.getMessage());
                cachedApi = null;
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
        IpHlpApi api = getApi();
        if (api == null) {
            return false;
        }
        Pointer handle = null;
        try {
            handle = api.IcmpCreateFile();
            return isValidHandle(handle);
        } catch (Throwable t) {
            log.debug("探测 Windows IcmpCreateFile 不可用: {}", t.getMessage());
            return false;
        } finally {
            if (isValidHandle(handle)) {
                try {
                    api.IcmpCloseHandle(handle);
                } catch (Throwable t) {
                    log.trace("探测阶段关闭 Windows ICMP 句柄异常: {}", t.getMessage());
                }
            }
        }
    }

    @Override
    public PingWorkerHandle openWorkerHandle() {
        IpHlpApi api = getApi();
        if (api == null) {
            throw new IllegalStateException("Windows IPHLPAPI.DLL is unavailable on current platform");
        }
        Pointer handle = api.IcmpCreateFile();
        if (!isValidHandle(handle)) {
            throw new IllegalStateException("IcmpCreateFile failed to open ICMP handle");
        }
        return new WindowsWorkerHandle(api, handle);
    }

    /**
     * 通过 Windows {@code IPHLPAPI.GetIpNetTable} 零依赖读取系统 IPv4 ARP 缓存表（IP -> 标准大写冒号 MAC）。
     *
     * @return IP 到 MAC 的不可变映射；非 Windows 或读取失败返回空映射
     */
    public static Map<String, String> readArpTable() {
        IpHlpApi api = getApi();
        if (api == null) {
            return Collections.emptyMap();
        }
        try {
            IntByReference sizeRef = new IntByReference(0);
            int rc = api.GetIpNetTable(null, sizeRef, false);
            int needed = sizeRef.getValue();
            if ((rc != ERROR_INSUFFICIENT_BUFFER && rc != 0) || needed <= 4 || needed > 4 * 1024 * 1024) {
                return Collections.emptyMap();
            }
            Memory buffer = new Memory(needed);
            rc = api.GetIpNetTable(buffer, sizeRef, false);
            if (rc != 0) {
                return Collections.emptyMap();
            }
            int numEntries = buffer.getInt(0);
            if (numEntries <= 0) {
                return Collections.emptyMap();
            }
            // MIB_IPNETROW 固定 24 字节：
            // 0: dwIndex (4), 4: dwPhysAddrLen (4), 8..15: bPhysAddr[8], 16: dwAddr (4), 20: dwType (4)
            int maxRows = (int) ((buffer.size() - 4) / 24);
            int rows = Math.min(numEntries, maxRows);
            Map<String, String> result = new LinkedHashMap<>();
            for (int i = 0; i < rows; i++) {
                long base = 4L + i * 24L;
                int physLen = buffer.getInt(base + 4);
                int type = buffer.getInt(base + 20);
                if (physLen != 6 || type == MIB_IPNET_TYPE_INVALID) {
                    continue;
                }
                byte[] macBytes = buffer.getByteArray(base + 8, 6);
                if (isAllZeroOrBroadcastMac(macBytes)) {
                    continue;
                }
                int ipRaw = buffer.getInt(base + 16);
                String ip = (ipRaw & 0xFF) + "."
                        + ((ipRaw >>> 8) & 0xFF) + "."
                        + ((ipRaw >>> 16) & 0xFF) + "."
                        + ((ipRaw >>> 24) & 0xFF);
                result.put(ip, formatMac(macBytes));
            }
            return Collections.unmodifiableMap(result);
        } catch (Throwable t) {
            log.debug("读取 Windows ARP 缓存表失败: {}", t.getMessage());
            return Collections.emptyMap();
        }
    }

    private static boolean isValidHandle(Pointer handle) {
        if (handle == null) {
            return false;
        }
        long peer = Pointer.nativeValue(handle);
        return peer != 0L && peer != INVALID_HANDLE_VALUE_64 && peer != INVALID_HANDLE_VALUE_32;
    }

    /**
     * 将 IPv4 4 字节转换为 Windows {@code IPAddr}（网络字节序对应的 32 位小端内存表示）。
     */
    static int ipv4BytesToWinIpAddr(byte[] bytes) {
        return (bytes[0] & 0xFF)
                | ((bytes[1] & 0xFF) << 8)
                | ((bytes[2] & 0xFF) << 16)
                | ((bytes[3] & 0xFF) << 24);
    }

    private static boolean isAllZeroOrBroadcastMac(byte[] mac) {
        boolean allZero = true;
        boolean allFF = true;
        for (byte b : mac) {
            if (b != 0) {
                allZero = false;
            }
            if ((b & 0xFF) != 0xFF) {
                allFF = false;
            }
        }
        return allZero || allFF;
    }

    private static String formatMac(byte[] mac) {
        return String.format("%02X:%02X:%02X:%02X:%02X:%02X",
                mac[0] & 0xFF, mac[1] & 0xFF, mac[2] & 0xFF,
                mac[3] & 0xFF, mac[4] & 0xFF, mac[5] & 0xFF);
    }

    private static final class WindowsWorkerHandle implements PingWorkerHandle {
        private final IpHlpApi api;
        private final Pointer icmpHandle;
        private final Memory requestBuf;
        private final Memory replyBuf;
        private volatile boolean closed;

        WindowsWorkerHandle(IpHlpApi api, Pointer icmpHandle) {
            this.api = api;
            this.icmpHandle = icmpHandle;
            this.requestBuf = new Memory(PAYLOAD_SIZE);
            byte[] payload = new byte[PAYLOAD_SIZE];
            Arrays.fill(payload, (byte) 'Q'); // 对齐原版 QuickPing 32 字节 'Q' (0x51) 载荷
            this.requestBuf.write(0, payload, 0, payload.length);
            this.replyBuf = new Memory(REPLY_BUFFER_SIZE);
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
            int destAddr = ipv4BytesToWinIpAddr(ipBytes);
            int safeTimeout = Math.clamp(timeoutMs, 20, 9999);
            replyBuf.clear();
            int replyCount = api.IcmpSendEcho(
                    icmpHandle,
                    destAddr,
                    requestBuf,
                    (short) PAYLOAD_SIZE,
                    null,
                    replyBuf,
                    REPLY_BUFFER_SIZE,
                    safeTimeout
            );
            if (replyCount <= 0) {
                return PingResult.offline(ENGINE_NAME);
            }
            // ICMP_ECHO_REPLY / ICMP_ECHO_REPLY32 头部固定偏移：
            // offset 0: Address (uint32)
            // offset 4: Status  (uint32, 0 == IP_SUCCESS)
            // offset 8: RoundTripTime (uint32, ms)
            int status = replyBuf.getInt(4);
            if (status != IP_SUCCESS) {
                return PingResult.offline(ENGINE_NAME);
            }
            int rttMs = Math.max(0, replyBuf.getInt(8));
            return PingResult.online(rttMs, ENGINE_NAME);
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            if (isValidHandle(icmpHandle)) {
                try {
                    api.IcmpCloseHandle(icmpHandle);
                } catch (Throwable t) {
                    log.debug("关闭 Windows ICMP 句柄异常: {}", t.getMessage());
                }
            }
        }
    }
}
