package com.jgl.bovinishell.ssh;

import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;
import org.apache.sshd.common.keyprovider.KeyIdentityProvider;
import org.apache.sshd.core.CoreModuleProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * 全局 SSH 客户端单例管理器 (SshClientManager)
 * <p>
 * 在 10~20 个会话并发场景下，共享同一个全局 SshClient 实例，
 * 避免每个连接创建独立的 NIO 选择器和线程池，大幅降低内存与 CPU 负载。
 */
public final class SshClientManager {
    private static final Logger log = LoggerFactory.getLogger(SshClientManager.class);
    private static volatile SshClient sharedClient;
    private static final Object lock = new Object();

    private SshClientManager() {
    }

    /**
     * 获取或初始化全局共享的 SshClient 实例
     */
    public static SshClient getClient() {
        if (sharedClient == null || sharedClient.isClosed()) {
            synchronized (lock) {
                if (sharedClient == null || sharedClient.isClosed()) {
                    sharedClient = createAndStartClient();
                }
            }
        }
        return sharedClient;
    }

    private static SshClient createAndStartClient() {
        log.info("Initializing global shared SshClient instance (NIO workers=2)...");
        SshClient client = SshClient.setUpDefaultClient();
        // 限制 Apache MINA SSHD 底层 NIO 工作线程数为 2（默认按 CPU 核数+1 分配，在 8~16 核 Mac 上会常驻 9~17 个线程）
        CoreModuleProperties.NIO_WORKERS.set(client, 2);
        client.setServerKeyVerifier((clientSession, remoteAddress, serverKey) -> true);
        client.setKeyIdentityProvider(KeyIdentityProvider.EMPTY_KEYS_PROVIDER);
        client.setHostConfigEntryResolver(HostConfigEntryResolver.EMPTY);
        client.start();
        return client;
    }

    /**
     * 应用退出时安全关闭全局 SshClient（采用 close(true) 立即异步中断所有活动通道与 PipedInputStream 泵线程，
     * 严禁使用阻塞式 close(false) 导致 JVM ShutdownHook 因等待终端管道 EOF 而永久死锁挂起）
     */
    public static void shutdown() {
        synchronized (lock) {
            if (sharedClient != null && !sharedClient.isClosed()) {
                log.info("Shutting down global shared SshClient...");
                try {
                    sharedClient.close(true).await(500, TimeUnit.MILLISECONDS);
                } catch (IOException e) {
                    log.error("Failed to close shared SshClient: " + e.getMessage(), e);
                } finally {
                    sharedClient = null;
                }
            }
        }
    }
}
