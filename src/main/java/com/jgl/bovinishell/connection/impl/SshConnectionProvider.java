package com.jgl.bovinishell.connection.impl;

import com.google.inject.Inject;
import com.google.inject.Provider;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionProvider;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ssh.SshTtyConnector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.CompletableFuture;

/**
 * SSH 协议连接策略提供者实现。
 */
@Singleton
public class SshConnectionProvider implements ConnectionProvider {
    private static final Logger log = LoggerFactory.getLogger(SshConnectionProvider.class);
    public static final String PROTOCOL_SSH = "SSH";

    private final Provider<SshService> sshServiceProvider;

    @Inject
    public SshConnectionProvider(Provider<SshService> sshServiceProvider) {
        this.sshServiceProvider = sshServiceProvider != null ? sshServiceProvider : SshService::new;
    }

    public SshConnectionProvider() {
        this(SshService::new);
    }

    @Override
    public String getProtocol() {
        return PROTOCOL_SSH;
    }

    @Override
    public boolean supports(SessionConfig config) {
        if (config == null) return false;
        if (PROTOCOL_SSH.equalsIgnoreCase(config.getProtocol())) return true;
        return config.getProtocol() == null && config.getHost() != null && !config.getHost().trim().isEmpty();
    }

    @Override
    public CompletableFuture<TerminalConnection> openConnection(SessionConfig config) {
        CompletableFuture<TerminalConnection> future = new CompletableFuture<>();
        AppExecutors.connection().execute(() -> {
            try {
                log.info("Establishing SSH connection to {}:{}...", config.getHost(), config.getPort());
                SshService sshService = sshServiceProvider.get();
                boolean connected = sshService.connect(config);
                if (!connected) {
                    throw new ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED,
                            "SSH connection failed or authentication rejected for " + config.getHost());
                }
                SshTtyConnector connector = new SshTtyConnector(config, sshService);
                SshConnection connection = new SshConnection(config, sshService, connector);
                future.complete(connection);
            } catch (Throwable t) {
                log.error("Failed to establish SSH connection for {}", config != null ? config.getHost() : "unknown", t);
                future.completeExceptionally(t);
            }
        });
        return future;
    }
}
