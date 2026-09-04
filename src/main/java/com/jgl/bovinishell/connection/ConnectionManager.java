package com.jgl.bovinishell.connection;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.SessionConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 终端连接策略管理与调度中心 (Connection Manager)。
 * <p>
 * 统一管理所有已注册的 {@link ConnectionProvider} 策略实现，
 * 依据 {@link SessionConfig} 动态查找对应协议的提供者并执行异步连接。
 */
@Singleton
public class ConnectionManager {
    private static final Logger log = LoggerFactory.getLogger(ConnectionManager.class);

    private final List<ConnectionProvider> providers = new CopyOnWriteArrayList<>();

    @Inject
    public ConnectionManager(Set<ConnectionProvider> registeredProviders) {
        if (registeredProviders != null) {
            this.providers.addAll(registeredProviders);
        }
    }

    public ConnectionManager() {
    }

    public void registerProvider(ConnectionProvider provider) {
        if (provider != null && !providers.contains(provider)) {
            providers.add(provider);
            log.info("Registered connection provider: protocol [{}]", provider.getProtocol());
        }
    }

    public List<ConnectionProvider> getProviders() {
        return new ArrayList<>(providers);
    }

    /**
     * 根据配置自动匹配支持该会话的连接策略
     *
     * @param config 会话配置
     * @return 匹配的提供者
     */
    public ConnectionProvider getProvider(SessionConfig config) {
        List<ConnectionProvider> sorted = new ArrayList<>(providers);
        sorted.sort((p1, p2) -> Integer.compare(p2.getPriority(), p1.getPriority()));
        for (ConnectionProvider provider : sorted) {
            if (provider.supports(config)) {
                return provider;
            }
        }
        throw new UnsupportedOperationException("No suitable ConnectionProvider found for config: "
                + (config != null ? config.getName() : "null"));
    }

    /**
     * 统一入口：根据配置异步发起连接
     *
     * @param config 会话配置
     * @return 异步连接 Future
     */
    public CompletableFuture<TerminalConnection> connect(SessionConfig config) {
        ConnectionProvider provider = getProvider(config);
        return provider.openConnection(config);
    }
}
