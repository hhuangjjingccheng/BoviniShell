package com.jgl.bovinishell.container;

import com.google.inject.Singleton;
import com.jgl.bovinishell.core.AppExecutors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * 本地环境容器与集群 Pod 自动发现服务 (ContainerDiscoveryService)。
 * <p>
 * 基于宿主机原生 CLI 工具链 (docker / kubectl)，零引入第三方重量级 SDK，
 * 以轻量异步虚拟线程扫描本地运行的 Docker 容器和 Kubernetes 集群命名空间 Pod。
 */
@Singleton
public class ContainerDiscoveryService {
    private static final Logger log = LoggerFactory.getLogger(ContainerDiscoveryService.class);
    private static final long DISCOVERY_TIMEOUT_SECONDS = 4L;
    private static final int MAX_DISCOVERY_LINES = 5000;

    /**
     * Docker 容器描述元信息
     */
    public record DockerContainerInfo(String id, String name, String image, String status) {
        @Override
        public String toString() {
            return name + " (" + id + ") - " + image;
        }
    }

    /**
     * Kubernetes Pod 描述元信息
     */
    public record K8sPodInfo(String name, String namespace, String phase, List<String> containers) {
        @Override
        public String toString() {
            return name + " [" + phase + "] (" + namespace + ")";
        }
    }

    /**
     * 异步自动检索本地运行中的 Docker 容器列表。
     *
     * @return 容器信息列表 Future
     */
    public CompletableFuture<List<DockerContainerInfo>> discoverDockerContainersAsync() {
        return CompletableFuture.supplyAsync(() -> {
            List<String> lines = execDiscoveryCommand(
                    List.of("docker", "ps", "--format", "{{.ID}}\t{{.Names}}\t{{.Image}}\t{{.Status}}"),
                    "Docker 容器"
            );
            List<DockerContainerInfo> result = new ArrayList<>();
            for (String line : lines) {
                String[] parts = line.split("\t");
                if (parts.length >= 2) {
                    String id = parts[0].trim();
                    String name = parts[1].trim();
                    String image = parts.length >= 3 ? parts[2].trim() : "";
                    String status = parts.length >= 4 ? parts[3].trim() : "";
                    result.add(new DockerContainerInfo(id, name, image, status));
                }
            }
            return result;
        }, AppExecutors.virtualExecutor());
    }

    /**
     * 异步自动检索指定命名空间中的 Kubernetes Pod 列表。
     *
     * @param namespace 命名空间（默认 default）
     * @return Pod 信息列表 Future
     */
    public CompletableFuture<List<K8sPodInfo>> discoverKubernetesPodsAsync(String namespace) {
        final String ns = (namespace != null && !namespace.isBlank()) ? namespace.trim() : "default";
        return CompletableFuture.supplyAsync(() -> {
            List<String> lines = execDiscoveryCommand(
                    List.of(
                            "kubectl", "get", "pods", "-n", ns,
                            "--request-timeout=3s",
                            "-o", "custom-columns=NAME:.metadata.name,PHASE:.status.phase,CONTAINERS:.spec.containers[*].name",
                            "--no-headers"
                    ),
                    "Kubernetes Pod"
            );
            List<K8sPodInfo> result = new ArrayList<>();
            for (String line : lines) {
                String[] parts = line.trim().split("\\s+");
                if (parts.length >= 2) {
                    String name = parts[0].trim();
                    String phase = parts[1].trim();
                    List<String> containers = Collections.emptyList();
                    if (parts.length >= 3) {
                        containers = Arrays.asList(parts[2].trim().split(","));
                    }
                    result.add(new K8sPodInfo(name, ns, phase, containers));
                }
            }
            return result;
        }, AppExecutors.virtualExecutor());
    }

    /**
     * 隔离读流与进程等待的跨平台 CLI 发现执行器：
     * 读流在独立虚拟线程中进行，主任务线程严格按 {@link #DISCOVERY_TIMEOUT_SECONDS} 执行 {@code waitFor}；
     * 超时后递归强杀子进程树（兼容 Windows Chocolatey/Scoop shim 派生子进程继承 stdout 管道的场景）并立即返回空列表，
     * 彻底杜绝管道未关闭导致调用方永久阻塞。
     */
    private static List<String> execDiscoveryCommand(List<String> command, String label) {
        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.redirectErrorStream(true);
            process = pb.start();

            final Process running = process;
            List<String> lines = Collections.synchronizedList(new ArrayList<>());
            Thread readerThread = Thread.ofVirtual().name("bovini-container-discovery-reader").start(() -> {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(running.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (lines.size() < MAX_DISCOVERY_LINES) {
                            lines.add(line);
                        }
                    }
                } catch (Exception e) {
                    log.trace("读取本地容器探测输出流结束或中断: {}", e.getMessage());
                }
            });

            boolean finished = process.waitFor(DISCOVERY_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                terminateProcessTree(process);
                log.debug("自动检测本地 {} 超时 ({}s)，已终止子进程树并返回空列表", label, DISCOVERY_TIMEOUT_SECONDS);
                return Collections.emptyList();
            }

            readerThread.join(1000);
            if (process.exitValue() != 0) {
                return Collections.emptyList();
            }
            return new ArrayList<>(lines);
        } catch (Exception e) {
            if (process != null && process.isAlive()) {
                terminateProcessTree(process);
            }
            log.debug("自动检测本地 {} 失败（可能未安装 CLI 或服务未运行）: {}", label, e.getMessage());
            return Collections.emptyList();
        }
    }

    private static void terminateProcessTree(Process process) {
        try {
            process.descendants().forEach(child -> {
                try {
                    child.destroyForcibly();
                } catch (Throwable t) {
                    log.trace("终止容器探测子进程忽略异常: {}", t.getMessage());
                }
            });
        } catch (Throwable t) {
            log.trace("遍历容器探测子进程树忽略异常: {}", t.getMessage());
        }
        try {
            process.destroyForcibly();
        } catch (Throwable t) {
            log.trace("强制终止容器探测进程忽略异常: {}", t.getMessage());
        }
        closeQuietly(process.getInputStream());
        closeQuietly(process.getErrorStream());
        closeQuietly(process.getOutputStream());
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (Exception e) {
            log.trace("关闭进程流忽略异常: {}", e.getMessage());
        }
    }
}
