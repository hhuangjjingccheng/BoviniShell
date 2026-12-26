package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.keymanager.KeyManagerService;
import com.jgl.bovinishell.repository.ConfigRepository;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;
import org.apache.sshd.client.keyverifier.AcceptAllServerKeyVerifier;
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
import java.time.Duration;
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
    public static final String KEEPALIVE_REQUEST_NAME = "keepalive@openssh.com";
    public static final int DEFAULT_HEARTBEAT_NO_REPLY_MAX = 3;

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
        // 幂等守卫：确保在异步预热尚未完成前触发首次 SSH 连接时，Ed25519 / BouncyCastleProvider 已就绪
        KeyManagerService.ensureEdDSASupport();
        log.info("正在初始化全局共享 SshClient 实例 (NIO2 poller={}, Resume=Java25 VirtualThreads)...", DEFAULT_NIO_WORKERS);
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
        // 在 SshClient 启动与会话创建前预先注入心跳保活与客户端空闲超时策略，
        // 避免 Apache MINA SSHD 的 ClientConnectionService 构造函数将心跳冻结为 0 或沿用默认 10 分钟空闲强踢。
        applyConnectionProperties(client, loadAppConfigSafe());
        client.start();
        return client;
    }

    /**
     * 将最新的 {@link AppConfig} 中的 SSH 心跳与客户端空闲超时策略实时同步到全局 {@link SshClient}。
     * 若全局客户端尚未初始化则静默跳过（待首次初始化时自动加载）。
     */
    public static void syncConnectionProperties(AppConfig appConfig) {
        SshClient client = sharedClient;
        if (client == null || client.isClosed()) {
            return;
        }
        applyConnectionProperties(client, appConfig != null ? appConfig : loadAppConfigSafe());
    }

    /**
     * 将 {@link AppConfig} 中的心跳与空闲超时策略应用到指定 {@link SshClient} 实例。
     */
    public static void applyConnectionProperties(SshClient client, AppConfig appConfig) {
        if (client == null) {
            return;
        }
        AppConfig cfg = appConfig != null ? appConfig : new AppConfig();
        Duration keepAlive = Duration.ofSeconds(Math.max(5, cfg.getSshKeepAliveInterval()));
        int idleMinutes = cfg.getSshIdleTimeoutMinutes();
        Duration idleTimeout = idleMinutes > 0 ? Duration.ofMinutes(idleMinutes) : Duration.ZERO;
        applyConnectionProperties(client, keepAlive, idleTimeout);
    }

    /**
     * 在建立连接之前，将心跳与空闲超时属性写入 {@link SshClient}。
     * <ul>
     *   <li>当 {@code idleTimeout <= 0}（默认禁用客户端空闲强踢）：启用 {@code keepalive@openssh.com}
     *       双向保活心跳（连续 3 次无响应即判定链路断开），同时将 {@code IDLE_TIMEOUT} 设为 {@link Duration#ZERO}；</li>
     *   <li>当 {@code idleTimeout > 0}（用户启用自定义客户端空闲断开）：将 {@code IDLE_TIMEOUT} 设为目标分钟数，
     *       并将双向全局请求心跳设为 {@link Duration#ZERO}，防止服务端回包不断重置 SSHD 的 {@code idleStart} 计时器
     *       （由会话级 {@code SSH_MSG_IGNORE} 单向保活维持 NAT/防火墙连接活性）。</li>
     * </ul>
     */
    public static void applyConnectionProperties(SshClient client, Duration keepAlive, Duration idleTimeout) {
        if (client == null) {
            return;
        }
        Duration effectiveKeepAlive = (keepAlive != null && !keepAlive.isNegative() && !keepAlive.isZero())
                ? keepAlive : Duration.ofSeconds(30);
        Duration effectiveIdleTimeout = (idleTimeout != null && !idleTimeout.isNegative())
                ? idleTimeout : Duration.ZERO;

        CoreModuleProperties.IDLE_TIMEOUT.set(client, effectiveIdleTimeout);
        CoreModuleProperties.NIO2_READ_TIMEOUT.set(client, Duration.ZERO);
        CoreModuleProperties.SOCKET_KEEPALIVE.set(client, true);
        CoreModuleProperties.HEARTBEAT_REQUEST.set(client, KEEPALIVE_REQUEST_NAME);
        CoreModuleProperties.HEARTBEAT_NO_REPLY_MAX.set(client, DEFAULT_HEARTBEAT_NO_REPLY_MAX);
        if (effectiveIdleTimeout.isZero()) {
            CoreModuleProperties.HEARTBEAT_INTERVAL.set(client, effectiveKeepAlive);
        } else {
            CoreModuleProperties.HEARTBEAT_INTERVAL.set(client, Duration.ZERO);
        }
    }

    private static AppConfig loadAppConfigSafe() {
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            if (repo != null) {
                AppConfig cfg = repo.loadConfig();
                if (cfg != null) {
                    return cfg;
                }
            }
        } catch (Throwable t) {
            log.trace("读取 AppConfig 用于初始化 SshClient 失败，使用默认配置: {}", t.getMessage());
        }
        return new AppConfig();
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
