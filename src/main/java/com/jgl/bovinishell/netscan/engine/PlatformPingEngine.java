package com.jgl.bovinishell.netscan.engine;

import com.google.inject.Singleton;
import com.jgl.bovinishell.utils.WindowsWindowUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.locks.ReentrantLock;

/**
 * 跨平台自适应 Ping 引擎门面 (PlatformPingEngine)。
 * <p>
 * 探测优先级：
 * <ol>
 *   <li>Windows：{@link WindowsIcmpJnaBridge}（{@code IPHLPAPI.DLL}，免提权内核级精确 RTT）；</li>
 *   <li>macOS / Linux：{@link PosixIcmpJnaBridge}（{@code SOCK_DGRAM + IPPROTO_ICMP}，免 root 零进程开销）；</li>
 *   <li>兜底降级：{@link ProcessPingFallbackEngine}（受限容器或关闭 ping_group_range 时自动启用）。</li>
 * </ol>
 */
@Singleton
public class PlatformPingEngine implements PingEngine {
    private static final Logger log = LoggerFactory.getLogger(PlatformPingEngine.class);

    private final ReentrantLock resolveLock = new ReentrantLock();
    private volatile PingEngine activeDelegate;

    private PingEngine resolveDelegate() {
        PingEngine current = activeDelegate;
        if (current != null) {
            return current;
        }
        resolveLock.lock();
        try {
            if (activeDelegate != null) {
                return activeDelegate;
            }
            PingEngine primary = WindowsWindowUtils.isWindows()
                    ? new WindowsIcmpJnaBridge()
                    : new PosixIcmpJnaBridge();
            if (primary.isAvailable()) {
                activeDelegate = primary;
                log.info("QuickPing 已启用原生高精度引擎: {}", primary.getName());
            } else {
                activeDelegate = new ProcessPingFallbackEngine();
                log.info("QuickPing 原生 ICMP 不可用，已降级至系统兜底引擎: {}", activeDelegate.getName());
            }
            return activeDelegate;
        } finally {
            resolveLock.unlock();
        }
    }

    @Override
    public String getName() {
        return resolveDelegate().getName();
    }

    @Override
    public boolean isAvailable() {
        return resolveDelegate().isAvailable();
    }

    @Override
    public PingWorkerHandle openWorkerHandle() {
        PingEngine delegate = resolveDelegate();
        try {
            return delegate.openWorkerHandle();
        } catch (RuntimeException ex) {
            if (!(delegate instanceof ProcessPingFallbackEngine)) {
                log.warn("打开原生 Ping 句柄失败 ({})，本次自动降级至系统 ping 兜底", ex.getMessage());
                return new ProcessPingFallbackEngine().openWorkerHandle();
            }
            throw ex;
        }
    }
}
