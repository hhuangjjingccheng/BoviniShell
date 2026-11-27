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
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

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
            List<DockerContainerInfo> result = new ArrayList<>();
            Process process = null;
            ScheduledFuture<?> watchdog = null;
            AtomicBoolean timedOut = new AtomicBoolean(false);
            try {
                ProcessBuilder pb = new ProcessBuilder(
                        "docker", "ps", "--format", "{{.ID}}\t{{.Names}}\t{{.Image}}\t{{.Status}}"
                );
                pb.redirectErrorStream(true);
                process = pb.start();
                final Process runningProcess = process;
                // 必须在读取 stdout 之前挂接硬超时看门狗，防止 CLI 挂起时 readLine() 永久阻塞而无法触达 waitFor()
                watchdog = AppExecutors.scheduler().schedule(() -> {
                    timedOut.set(true);
                    runningProcess.destroyForcibly();
                }, DISCOVERY_TIMEOUT_SECONDS, TimeUnit.SECONDS);

                try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (timedOut.get()) {
                            break;
                        }
                        String[] parts = line.split("\t");
                        if (parts.length >= 2) {
                            String id = parts[0].trim();
                            String name = parts[1].trim();
                            String image = parts.length >= 3 ? parts[2].trim() : "";
                            String status = parts.length >= 4 ? parts[3].trim() : "";
                            result.add(new DockerContainerInfo(id, name, image, status));
                        }
                    }
                }

                if (!process.waitFor(1, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
                if (timedOut.get() || process.exitValue() != 0) {
                    result.clear();
                }
            } catch (Exception e) {
                log.debug("自动检测本地 Docker 容器失败（可能未安装 Docker 或守护进程未运行）: {}", e.getMessage());
            } finally {
                if (watchdog != null) {
                    watchdog.cancel(false);
                }
                if (process != null && process.isAlive()) {
                    process.destroyForcibly();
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
            List<K8sPodInfo> result = new ArrayList<>();
            Process process = null;
            ScheduledFuture<?> watchdog = null;
            AtomicBoolean timedOut = new AtomicBoolean(false);
            try {
                ProcessBuilder pb = new ProcessBuilder(
                        "kubectl", "get", "pods", "-n", ns,
                        "--request-timeout=3s",
                        "-o", "custom-columns=NAME:.metadata.name,PHASE:.status.phase,CONTAINERS:.spec.containers[*].name",
                        "--no-headers"
                );
                pb.redirectErrorStream(true);
                process = pb.start();
                final Process runningProcess = process;
                watchdog = AppExecutors.scheduler().schedule(() -> {
                    timedOut.set(true);
                    runningProcess.destroyForcibly();
                }, DISCOVERY_TIMEOUT_SECONDS, TimeUnit.SECONDS);

                try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (timedOut.get()) {
                            break;
                        }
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
                }

                if (!process.waitFor(1, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
                if (timedOut.get() || process.exitValue() != 0) {
                    result.clear();
                }
            } catch (Exception e) {
                log.debug("自动检测 Kubernetes Pod 失败（可能未配置 kubectl 或集群不可达）: {}", e.getMessage());
            } finally {
                if (watchdog != null) {
                    watchdog.cancel(false);
                }
                if (process != null && process.isAlive()) {
                    process.destroyForcibly();
                }
            }
            return result;
        }, AppExecutors.virtualExecutor());
    }
}
