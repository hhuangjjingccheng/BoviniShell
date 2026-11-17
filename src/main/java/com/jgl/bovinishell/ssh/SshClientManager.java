package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.core.AppExecutors;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;
import org.apache.sshd.client.keyverifier.AcceptAllServerKeyVerifier;
import org.apache.sshd.client.keyverifier.DefaultKnownHostsServerKeyVerifier;
import org.apache.sshd.common.FactoryManager;
import org.apache.sshd.common.io.AbstractIoServiceFactoryFactory;
import org.apache.sshd.common.io.IoServiceFactory;
import org.apache.sshd.common.io.nio2.Nio2ServiceFactory;
import org.apache.sshd.common.keyprovider.KeyIdentityProvider;
import org.apache.sshd.common.util.threads.NoCloseExecutor;
import org.apache.sshd.core.CoreModuleProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 全局 SSH 客户端单例管理器 (SshClientManager)。
 * <p>
 * 架构级性能优化：
 * <ul>
 *   <li>全局单例复用：多会话并发共享同一个 {@link SshClient} 实例与底层 {@code AsynchronousChannelGroup}；</li>
 *   <li>内核轮询收敛：限制底层 NIO2 内核选择器工作线程数为 2，避免在多核机器上常驻十余个空闲平台线程；</li>
 *   <li>Project Loom 虚拟线程渗透：定制 {@link VirtualThreadNio2ServiceFactoryFactory}，将所有通道读取恢复（Resume Tasks）
 *       与上层异步回调全部卸载至 {@link AppExecutors#sshVirtualExecutor()} 轻量虚拟线程，并复用全局定时调度器。</li>
 * </ul>
 */
public final class SshClientManager {
    private static final Logger log = LoggerFactory.getLogger(SshClientManager.class);
    private static final int DEFAULT_NIO_WORKERS = 2;

    private static volatile SshClient sharedClient;
    private static final ReentrantLock CLIENT_LOCK = new ReentrantLock();

    private SshClientManager() {
    }

    /**
     * 获取或懒初始化全局共享的 {@link SshClient} 实例。
     *
     * @return 已启动的全局共享 SshClient
     */
    public static SshClient getClient() {
        if (sharedClient == null || sharedClient.isClosed()) {
            CLIENT_LOCK.lock();
            try {
                if (sharedClient == null || sharedClient.isClosed()) {
                    sharedClient = createAndStartClient();
                }
            } finally {
                CLIENT_LOCK.unlock();
            }
        }
        return sharedClient;
    }

    /**
     * 判断当前全局 {@link SshClient} 是否已注入虚拟线程增强型 NIO2 传输工厂。
     *
     * @return 若已启用虚拟线程传输工厂返回 true
     */
    public static boolean isVirtualThreadResumeEnabled() {
        SshClient client = getClient();
        return client.getIoServiceFactoryFactory() instanceof VirtualThreadNio2ServiceFactoryFactory;
    }

    private static SshClient createAndStartClient() {
        log.info("正在初始化全局共享 SshClient 实例 (NIO2 poller={}, Resume=Java21 VirtualThreads)...", DEFAULT_NIO_WORKERS);
        SshClient client = SshClient.setUpDefaultClient();
        CoreModuleProperties.NIO_WORKERS.set(client, DEFAULT_NIO_WORKERS);
        // 复用全局单线程定时调度器，消除独立 SessionTimeout 守护线程开销
        if (!AppExecutors.isShuttingDown()) {
            client.setScheduledExecutorService(AppExecutors.scheduler(), false);
        }
        // 定制 NIO2 工厂：保留 2 个平台线程服务内核 kqueue/epoll/IOCP 轮询（避免 JNI Pinning），将上层通道恢复任务全面穿透至虚拟线程
        client.setIoServiceFactoryFactory(new VirtualThreadNio2ServiceFactoryFactory());
        try {
            // [P0-NET-01] 采用具备交互式公钥冲突确认与多级安全策略的 BoviniServerKeyVerifier，自动维护 ~/.ssh/known_hosts
            client.setServerKeyVerifier(new BoviniServerKeyVerifier());
        } catch (Throwable t) {
            log.warn("初始化 BoviniServerKeyVerifier 失败，降级为宽容信任模式: {}", t.getMessage());
            client.setServerKeyVerifier(AcceptAllServerKeyVerifier.INSTANCE);
        }
        client.setKeyIdentityProvider(KeyIdentityProvider.EMPTY_KEYS_PROVIDER);
        client.setHostConfigEntryResolver(HostConfigEntryResolver.EMPTY);
        client.start();
        return client;
    }

    /**
     * 应用退出时安全关闭全局 SshClient（采用 {@code close(true)} 立即异步中断所有活动通道）。
     */
    public static void shutdown() {
        CLIENT_LOCK.lock();
        try {
            if (sharedClient != null && !sharedClient.isClosed()) {
                log.info("正在关闭全局共享 SshClient...");
                try {
                    sharedClient.close(true).await(500, TimeUnit.MILLISECONDS);
                } catch (IOException e) {
                    log.error("关闭全局共享 SshClient 异常: {}", e.getMessage(), e);
                } finally {
                    sharedClient = null;
                }
            }
        } finally {
            CLIENT_LOCK.unlock();
        }
    }

    /**
     * 结合 Java 21 虚拟线程的定制 NIO2 服务工厂生成器。
     */
    static final class VirtualThreadNio2ServiceFactoryFactory extends AbstractIoServiceFactoryFactory {
        VirtualThreadNio2ServiceFactoryFactory() {
            super(null);
        }

        @Override
        public IoServiceFactory create(FactoryManager manager) {
            NoCloseExecutor virtualResumeExecutor = new NoCloseExecutor(AppExecutors.sshVirtualExecutor());
            Nio2ServiceFactory factory = new Nio2ServiceFactory(manager, newExecutor(), virtualResumeExecutor);
            factory.setIoServiceEventListener(manager.getIoServiceEventListener());
            return factory;
        }
    }
}
