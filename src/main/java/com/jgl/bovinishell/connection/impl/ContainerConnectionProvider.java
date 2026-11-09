package com.jgl.bovinishell.connection.impl;

import com.google.inject.Singleton;
import com.pty4j.PtyProcess;
import com.pty4j.PtyProcessBuilder;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionProvider;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.core.AppExecutors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Docker 容器与 Kubernetes Pod 直连终端提供者实现 (ContainerConnectionProvider)。
 * <p>
 * 基于宿主机原生 CLI 工具与 Pty4J 伪终端桥接技术，完全免引入任何庞大的三方 Docker / Kubernetes Java SDK，
 * 将 {@code docker exec -it} 与 {@code kubectl exec -it} 挂载为原生全功能交互式 TTY 会话。
 */
@Singleton
public class ContainerConnectionProvider implements ConnectionProvider {
    private static final Logger log = LoggerFactory.getLogger(ContainerConnectionProvider.class);

    @Override
    public String getProtocol() {
        return "CONTAINER";
    }

    @Override
    public int getPriority() {
        return 50; // 优先级高于本地 Shell (-100)
    }

    @Override
    public boolean supports(SessionConfig config) {
        if (config == null) {
            return false;
        }
        return config.isDocker() || config.isK8s()
                || SessionConfig.PROTOCOL_DOCKER.equalsIgnoreCase(config.getProtocol())
                || SessionConfig.PROTOCOL_K8S.equalsIgnoreCase(config.getProtocol());
    }

    @Override
    public CompletableFuture<TerminalConnection> openConnection(SessionConfig config) {
        CompletableFuture<TerminalConnection> future = new CompletableFuture<>();
        AppExecutors.connection().execute(() -> {
            try {
                String[] command = resolveContainerCommand(config);
                File workingDir = new File(System.getProperty("user.home", "/"));
                Map<String, String> env = LocalConnectionProvider.prepareEnvironment(workingDir);

                log.info("挂载容器/Pod 交互式终端进程: {}", String.join(" ", command));

                PtyProcessBuilder builder = new PtyProcessBuilder(command)
                        .setEnvironment(env)
                        .setDirectory(workingDir.getAbsolutePath())
                        .setConsole(false)
                        .setInitialColumns(120)
                        .setInitialRows(40);

                PtyProcess ptyProcess = builder.start();
                LocalProcessConnection connection = new LocalProcessConnection(config, ptyProcess);
                log.info("容器/Pod 终端挂载成功 (pid={}): {}", ptyProcess.pid(), config.getMaskedSummary());
                future.complete(connection);
            } catch (Throwable t) {
                log.error("挂载容器/Pod 终端异常: {}", t.getMessage(), t);
                future.completeExceptionally(t);
            }
        });
        return future;
    }

    /**
     * 根据会话配置组装底层的 Docker 或 Kubernetes CLI 命令行参数数组。
     *
     * @param config 会话配置
     * @return 命令行参数数组
     */
    public static String[] resolveContainerCommand(SessionConfig config) {
        if (config == null) {
            return new String[]{"/bin/sh"};
        }

        if (config.isK8s() || SessionConfig.PROTOCOL_K8S.equalsIgnoreCase(config.getProtocol())) {
            return buildK8sExecCommand(config);
        } else {
            return buildDockerExecCommand(config);
        }
    }

    /**
     * 组装 Docker Exec 参数列表。
     */
    public static String[] buildDockerExecCommand(SessionConfig config) {
        List<String> cmd = new ArrayList<>();
        cmd.add("docker");
        cmd.add("exec");
        cmd.add("-it");
        if (config.getUsername() != null && !config.getUsername().isBlank()) {
            cmd.add("-u");
            cmd.add(config.getUsername().trim());
        }
        String targetContainer = (config.getContainerId() != null && !config.getContainerId().isBlank())
                ? config.getContainerId().trim()
                : (config.getHost() != null && !config.getHost().isBlank() ? config.getHost().trim() : "");
        cmd.add(targetContainer);

        String shell = (config.getContainerShell() != null && !config.getContainerShell().isBlank())
                ? config.getContainerShell().trim()
                : "/bin/sh";
        cmd.add(shell);
        return cmd.toArray(new String[0]);
    }

    /**
     * 组装 Kubernetes Exec 参数列表。
     */
    public static String[] buildK8sExecCommand(SessionConfig config) {
        List<String> cmd = new ArrayList<>();
        cmd.add("kubectl");
        cmd.add("exec");
        cmd.add("-it");

        String podName = (config.getK8sPodName() != null && !config.getK8sPodName().isBlank())
                ? config.getK8sPodName().trim()
                : (config.getHost() != null && !config.getHost().isBlank() ? config.getHost().trim() : "");
        cmd.add(podName);

        String ns = (config.getK8sNamespace() != null && !config.getK8sNamespace().isBlank())
                ? config.getK8sNamespace().trim()
                : "default";
        cmd.add("-n");
        cmd.add(ns);

        if (config.getContainerId() != null && !config.getContainerId().isBlank()) {
            cmd.add("-c");
            cmd.add(config.getContainerId().trim());
        }

        cmd.add("--");
        String shell = (config.getContainerShell() != null && !config.getContainerShell().isBlank())
                ? config.getContainerShell().trim()
                : "/bin/sh";
        cmd.add(shell);
        return cmd.toArray(new String[0]);
    }
}
