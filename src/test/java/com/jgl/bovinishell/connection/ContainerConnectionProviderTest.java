package com.jgl.bovinishell.connection;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.model.domain.ValidationResult;
import com.jgl.bovinishell.connection.impl.ContainerConnectionProvider;
import com.jgl.bovinishell.container.ContainerDiscoveryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Docker 容器与 Kubernetes Pod 直连终端提供者单元测试
 */
@DisplayName("演进九：Docker 与 Kubernetes 容器直连终端测试")
class ContainerConnectionProviderTest {

    @Test
    @DisplayName("测试协议匹配与支持策略")
    void testSupportsProtocol() {
        ContainerConnectionProvider provider = new ContainerConnectionProvider();

        SessionConfig dockerConfig = new SessionConfig();
        dockerConfig.setProtocol(SessionConfig.PROTOCOL_DOCKER);
        assertTrue(provider.supports(dockerConfig));

        SessionConfig k8sConfig = new SessionConfig();
        k8sConfig.setProtocol(SessionConfig.PROTOCOL_K8S);
        assertTrue(provider.supports(k8sConfig));

        SessionConfig sshConfig = new SessionConfig();
        sshConfig.setProtocol(SessionConfig.PROTOCOL_SSH);
        assertFalse(provider.supports(sshConfig));

        SessionConfig localConfig = new SessionConfig();
        localConfig.setProtocol(SessionConfig.PROTOCOL_LOCAL);
        assertFalse(provider.supports(localConfig));
    }

    @Test
    @DisplayName("测试 Docker CLI 命令行参数安全组装")
    void testBuildDockerExecCommand() {
        SessionConfig config = new SessionConfig();
        config.setProtocol(SessionConfig.PROTOCOL_DOCKER);
        config.setContainerId("redis_cache_01");
        config.setUsername("redis");
        config.setContainerShell("/bin/sh");

        String[] cmd = ContainerConnectionProvider.buildDockerExecCommand(config);
        assertNotNull(cmd);
        List<String> cmdList = List.of(cmd);

        assertEquals("docker", cmdList.get(0));
        assertEquals("exec", cmdList.get(1));
        assertEquals("-it", cmdList.get(2));
        assertTrue(cmdList.contains("-u"));
        assertTrue(cmdList.contains("redis"));
        assertTrue(cmdList.contains("redis_cache_01"));
        assertTrue(cmdList.contains("/bin/sh"));
    }

    @Test
    @DisplayName("测试 Kubernetes Kubectl 命令行参数组装")
    void testBuildK8sExecCommand() {
        SessionConfig config = new SessionConfig();
        config.setProtocol(SessionConfig.PROTOCOL_K8S);
        config.setK8sPodName("order-service-7f8849-xyz");
        config.setK8sNamespace("production");
        config.setContainerId("order-app");
        config.setContainerShell("/bin/bash");

        String[] cmd = ContainerConnectionProvider.buildK8sExecCommand(config);
        assertNotNull(cmd);
        List<String> cmdList = List.of(cmd);

        assertEquals("kubectl", cmdList.get(0));
        assertEquals("exec", cmdList.get(1));
        assertEquals("-it", cmdList.get(2));
        assertTrue(cmdList.contains("order-service-7f8849-xyz"));
        assertTrue(cmdList.contains("-n"));
        assertTrue(cmdList.contains("production"));
        assertTrue(cmdList.contains("-c"));
        assertTrue(cmdList.contains("order-app"));
        assertTrue(cmdList.contains("--"));
        assertTrue(cmdList.contains("/bin/bash"));
    }

    @Test
    @DisplayName("测试容器直连领域配置自检校验 (ValidationResult)")
    void testSessionConfigValidation() {
        // 1. Docker 缺省 containerId 应当报错
        SessionConfig invalidDocker = new SessionConfig();
        invalidDocker.setProtocol(SessionConfig.PROTOCOL_DOCKER);
        invalidDocker.setContainerId("");
        ValidationResult res1 = invalidDocker.validate();
        assertFalse(res1.isValid());
        assertTrue(res1.getErrors().stream().anyMatch(e -> e.contains("Container ID")));

        // 2. Docker 补齐 containerId 校验通过
        invalidDocker.setContainerId("nginx-proxy");
        assertTrue(invalidDocker.validate().isValid());

        // 3. K8s 缺省 podName 应当报错
        SessionConfig invalidK8s = new SessionConfig();
        invalidK8s.setProtocol(SessionConfig.PROTOCOL_K8S);
        invalidK8s.setK8sPodName("");
        ValidationResult res2 = invalidK8s.validate();
        assertFalse(res2.isValid());
        assertTrue(res2.getErrors().stream().anyMatch(e -> e.contains("Pod Name")));

        // 4. K8s 补齐 podName 校验通过
        invalidK8s.setK8sPodName("gateway-pod-1");
        assertTrue(invalidK8s.validate().isValid());
    }

    @Test
    @DisplayName("测试容器扩展字段深拷贝与克隆保留")
    void testConfigCopyAndClone() {
        SessionConfig original = new SessionConfig();
        original.setName("K8s 生产测试 Pod");
        original.setProtocol(SessionConfig.PROTOCOL_K8S);
        original.setK8sPodName("auth-pod");
        original.setK8sNamespace("staging");
        original.setContainerId("auth-container");
        original.setContainerShell("/bin/zsh");

        SessionConfig copy = original.copy();
        assertEquals(original.getId(), copy.getId());
        assertEquals("K8s 生产测试 Pod", copy.getName());
        assertEquals(SessionConfig.PROTOCOL_K8S, copy.getProtocol());
        assertEquals("auth-pod", copy.getK8sPodName());
        assertEquals("staging", copy.getK8sNamespace());
        assertEquals("auth-container", copy.getContainerId());
        assertEquals("/bin/zsh", copy.getContainerShell());
        assertTrue(copy.isK8s());
        assertTrue(copy.isContainer());

        SessionConfig clone = original.cloneWithNewName("K8s 生产测试 Pod (副本)");
        assertNotEquals(original.getId(), clone.getId());
        assertEquals("K8s 生产测试 Pod (副本)", clone.getName());
        assertEquals("auth-pod", clone.getK8sPodName());
    }

    @Test
    @DisplayName("测试容器发现服务沙箱安全调用")
    void testContainerDiscoveryServiceSafeRun() throws Exception {
        ContainerDiscoveryService discoveryService = new ContainerDiscoveryService();

        // 即使本地宿主机没有运行 docker 或 kubectl（或 CI 预装了无集群的 CLI），服务应优雅返回空列表而非异常崩溃
        List<ContainerDiscoveryService.DockerContainerInfo> containers =
                discoveryService.discoverDockerContainersAsync().get(12, TimeUnit.SECONDS);
        assertNotNull(containers);

        List<ContainerDiscoveryService.K8sPodInfo> pods =
                discoveryService.discoverKubernetesPodsAsync("default").get(12, TimeUnit.SECONDS);
        assertNotNull(pods);
    }
}
