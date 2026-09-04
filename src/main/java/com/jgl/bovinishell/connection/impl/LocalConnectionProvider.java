package com.jgl.bovinishell.connection.impl;

import com.google.inject.Singleton;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionProvider;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.core.AppExecutors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 本地 Shell 进程终端策略提供者实现。
 */
@Singleton
public class LocalConnectionProvider implements ConnectionProvider {
    private static final Logger log = LoggerFactory.getLogger(LocalConnectionProvider.class);
    public static final String PROTOCOL_LOCAL = "LOCAL";

    @Override
    public String getProtocol() {
        return PROTOCOL_LOCAL;
    }

    @Override
    public int getPriority() {
        return -100;
    }

    @Override
    public boolean supports(SessionConfig config) {
        if (config == null) return true;
        if (PROTOCOL_LOCAL.equalsIgnoreCase(config.getProtocol())) return true;
        return config.getProtocol() == null && (config.getHost() == null || config.getHost().trim().isEmpty());
    }

    @Override
    public CompletableFuture<TerminalConnection> openConnection(SessionConfig config) {
        CompletableFuture<TerminalConnection> future = new CompletableFuture<>();
        AppExecutors.io().execute(() -> {
            try {
                log.info("Launching local shell process...");
                ProcessBuilder pb = new ProcessBuilder(resolveShellCommand());
                pb.directory(new File(System.getProperty("user.home")));
                Process process = pb.start();
                LocalProcessConnection connection = new LocalProcessConnection(config, process);
                future.complete(connection);
            } catch (Exception e) {
                log.error("Failed to start local shell process", e);
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    private List<String> resolveShellCommand() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            return List.of("powershell.exe");
        } else {
            String shell = System.getenv("SHELL");
            if (shell != null && !shell.isBlank() && new File(shell).canExecute()) {
                return List.of(shell, "-l");
            }
            return List.of(os.contains("mac") ? "/bin/zsh" : "/bin/bash", "-l");
        }
    }
}
