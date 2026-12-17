package com.jgl.bovinishell.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.core.progress.ProgressTask;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.mcp.core.McpCancellationToken;
import com.jgl.bovinishell.mcp.core.McpCapabilityRegistry;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpExecutionGate;
import com.jgl.bovinishell.mcp.core.McpJsonRpcDispatcher;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.mcp.job.McpBackgroundJobManager;
import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.resources.BoviniWorkspaceResourceProvider;
import com.jgl.bovinishell.mcp.security.McpApprovalDecision;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.security.McpSecurityPolicy;
import com.jgl.bovinishell.mcp.store.McpOutputStore;
import com.jgl.bovinishell.mcp.tools.JobPollTool;
import com.jgl.bovinishell.mcp.tools.JobStartTool;
import com.jgl.bovinishell.mcp.tools.JobStopTool;
import com.jgl.bovinishell.mcp.tools.OutputReadTool;
import com.jgl.bovinishell.mcp.tools.PlaybookListTool;
import com.jgl.bovinishell.mcp.tools.PlaybookRunTool;
import com.jgl.bovinishell.mcp.tools.SftpFileTool;
import com.jgl.bovinishell.mcp.tools.SshExecManyTool;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.pipeline.impl.DefaultCommandPipeline;
import com.jgl.bovinishell.playbook.JsonPlaybookRepository;
import com.jgl.bovinishell.playbook.Playbook;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.rag.index.HybridRagQueryEngine;
import com.jgl.bovinishell.repository.impl.JsonConfigRepository;
import com.jgl.bovinishell.ssh.BatchDeleteListener;
import com.jgl.bovinishell.ssh.BatchDeleteResult;
import com.jgl.bovinishell.ssh.SftpFileItem;
import com.jgl.bovinishell.ssh.SftpService;
import com.jgl.bovinishell.ssh.SshService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MCP Phase 3 高阶运维工具与长任务体系不变量测试。
 * <p>
 * 覆盖：
 * <ol>
 *     <li>{@link McpOutputStore} + {@link OutputReadTool}（分页/tailLines/grep、会话隔离与容量淘汰）</li>
 *     <li>{@link McpBackgroundJobManager} + {@code bovini_job_start/poll/stop}（流式输出、跨会话隔离与策略降级自动强停）</li>
 *     <li>{@link SftpFileTool} 全生命周期升级（{@code patch} 唯一匹配与备份、{@code stat}、{@code rename}、{@code delete} 核心目录阻断与 HIGH 风险下限）</li>
 *     <li>{@link SshExecManyTool} 多机并发执行（单次聚合审批）与 {@link PlaybookListTool}/{@link PlaybookRunTool}（dryRun 与正则断言）</li>
 *     <li>MCP {@code resources/templates/list} 与参数化资源 URI（含防路径穿越）</li>
 * </ol>
 */
@DisplayName("MCP Phase 3 高阶运维工具、输出分页、后台作业与资源模板测试")
class McpPhase3AdvancedOpsToolsTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("1. 验证 McpOutputStore 与 bovini_output_read 分页、tailLines、grep、会话隔离与容量淘汰")
    void testOutputStorePaginationGrepIsolationAndEviction() {
        McpOutputStore store = new McpOutputStore(2048, 3072, 60_000L);
        JsonFileDataStorageService storage = new JsonFileDataStorageService(tempDir.resolve("out-cfg").toString());
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        AppConfig cfg = configRepo.loadConfig();
        cfg.getMcp().setMaxOutputChars(1024);
        configRepo.saveConfig(cfg);
        McpSecurityGateway gateway = new McpSecurityGateway(
                new DefaultCommandPipeline(Set.of()), configRepo, null, McpOperationFileLogger.getDefaultInstance(), null, store);

        StringBuilder bigLog = new StringBuilder();
        for (int i = 1; i <= 40; i++) {
            bigLog.append("line-").append(i).append(": ")
                    .append(i == 38 ? "ERROR OutOfMemoryError in worker" : "normal log payload padding xxxxxxxx")
                    .append('\n');
        }

        // 在 session-A 域下触发截断保留
        McpSecurityGateway.RequestScope prev = McpSecurityGateway.pushRequestScope("session-A", new McpCancellationToken());
        McpSecurityGateway.TruncatedOutput retained;
        try {
            retained = gateway.truncateOutputWithRetention(bigLog.toString(), "bovini_ssh_exec", "prod-1");
        } finally {
            McpSecurityGateway.popRequestScope(prev);
        }
        assertTrue(retained.truncated());
        assertNotNull(retained.outputId());
        assertTrue(retained.text().contains("outputId=" + retained.outputId()));

        OutputReadTool readTool = new OutputReadTool(store, gateway);
        McpExecutionContext ctxA = new McpExecutionContext("client-A", "session-A", "1", cfg.getMcp(), new McpCancellationToken());
        McpExecutionContext ctxB = new McpExecutionContext("client-B", "session-B", "2", cfg.getMcp(), new McpCancellationToken());

        // (A) Session B 跨会话读取必须被拒绝
        JsonObject crossArgs = new JsonObject();
        crossArgs.addProperty("outputId", retained.outputId());
        McpToolCallResult crossRes = readTool.execute(crossArgs, ctxB);
        assertTrue(crossRes.isError());
        assertTrue(crossRes.text().contains("Access denied"));

        // (B) Session A 使用 grep 精准命中第 38 行报错
        JsonObject grepArgs = new JsonObject();
        grepArgs.addProperty("outputId", retained.outputId());
        grepArgs.addProperty("grep", "OutOfMemoryError");
        McpToolCallResult grepRes = readTool.execute(grepArgs, ctxA);
        assertFalse(grepRes.isError());
        assertTrue(grepRes.text().contains("38: line-38: ERROR OutOfMemoryError"));

        // (C) Session A 使用 tailLines 读取末尾 3 行
        JsonObject tailArgs = new JsonObject();
        tailArgs.addProperty("outputId", retained.outputId());
        tailArgs.addProperty("tailLines", 3);
        McpToolCallResult tailRes = readTool.execute(tailArgs, ctxA);
        assertFalse(tailRes.isError());
        assertTrue(tailRes.text().contains("line-40:"));

        // (D) 容量预算淘汰与按 owner 清理
        store.put("session-A", "t", "h", "A".repeat(1800));
        store.put("session-A", "t", "h", "B".repeat(1800));
        assertTrue(store.getTotalBytes() <= 3072, "总缓存体积不得超出 maxTotalBytes 上限");
        assertTrue(store.removeByOwner("session-A") >= 1);
        assertEquals(0, store.size());
    }

    @Test
    @DisplayName("2. 验证 McpBackgroundJobManager 与 job_start/poll/stop、脱敏、跨会话隔离及策略降级自动强停")
    void testBackgroundJobLifecycleIsolationAndPolicyDowngradeStop() throws Exception {
        JsonFileDataStorageService storage = new JsonFileDataStorageService(tempDir.resolve("job-cfg").toString());
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        AppConfig cfg = configRepo.loadConfig();
        cfg.getMcp().setSecurityPolicy(McpSecurityPolicy.AUTO_APPROVE.name());
        configRepo.saveConfig(cfg);

        EventBusManager localBus = new EventBusManager();
        McpSecurityGateway gateway = new McpSecurityGateway(
                new DefaultCommandPipeline(Set.of()), configRepo, null, McpOperationFileLogger.getDefaultInstance(), localBus, null);
        McpBackgroundJobManager jobManager = new McpBackgroundJobManager(gateway);

        CountDownLatch jobRunningLatch = new CountDownLatch(1);
        CountDownLatch jobCancelledLatch = new CountDownLatch(1);

        SshService streamingStub = new SshService() {
            @Override
            public boolean isConnected() {
                return true;
            }

            @Override
            public int executeRemoteCommandStreaming(String command,
                                                     Consumer<String> onOutputChunk,
                                                     BooleanSupplier isCancelled,
                                                     Consumer<Runnable> onCancelRegister) {
                onCancelRegister.accept(jobCancelledLatch::countDown);
                onOutputChunk.accept("streaming start\nAKIAIOSFODNN7EXAMPLE\n");
                jobRunningLatch.countDown();
                try {
                    jobCancelledLatch.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return isCancelled.getAsBoolean() ? -1 : 0;
            }
        };

        SessionConfig dev = new SessionConfig();
        dev.setId("job-host-1");
        dev.setName("Build-Node");
        TerminalTab tab = new TerminalTab("Build-Node", dev);
        tab.setSshService(streamingStub);

        McpSessionBridge bridge = new McpSessionBridge();
        bridge.registerTestTab(tab);

        JobStartTool startTool = new JobStartTool(bridge, gateway, jobManager);
        JobPollTool pollTool = new JobPollTool(jobManager, gateway);
        JobStopTool stopTool = new JobStopTool(jobManager, gateway);

        McpExecutionContext ctxA = new McpExecutionContext("client-A", "sess-job-A", "1", cfg.getMcp(), new McpCancellationToken());
        McpExecutionContext ctxB = new McpExecutionContext("client-B", "sess-job-B", "2", cfg.getMcp(), new McpCancellationToken());

        // 启动 tail -f 流式作业（在 bovini_job_start 中允许）
        JsonObject startArgs = new JsonObject();
        startArgs.addProperty("command", "tail -f /var/log/app.log");
        startArgs.addProperty("tabId", tab.getId());
        McpToolCallResult startRes = startTool.execute(startArgs, ctxA);
        assertFalse(startRes.isError());
        String jobId = startRes.structuredContent().get("jobId").getAsString();
        assertTrue(jobRunningLatch.await(3, TimeUnit.SECONDS));

        // 轮询输出：确认增量文本返回且 AWS AK 已被脱敏
        JsonObject pollArgs = new JsonObject();
        pollArgs.addProperty("jobId", jobId);
        pollArgs.addProperty("waitSeconds", 1);
        McpToolCallResult pollRes = pollTool.execute(pollArgs, ctxA);
        assertFalse(pollRes.isError());
        assertTrue(pollRes.text().contains("streaming start"));
        assertFalse(pollRes.text().contains("AKIAIOSFODNN7EXAMPLE"));
        assertTrue(pollRes.text().contains("[REDACTED_BY_BOVINISHELL]"));

        // 跨会话 B 轮询或停止必须被拒绝
        assertTrue(pollTool.execute(pollArgs, ctxB).isError());
        JsonObject stopArgs = new JsonObject();
        stopArgs.addProperty("jobId", jobId);
        assertTrue(stopTool.execute(stopArgs, ctxB).isError());

        // 策略降级为 READ_ONLY：自动强停所有运行中的后台作业
        cfg.getMcp().setSecurityPolicy(McpSecurityPolicy.READ_ONLY.name());
        configRepo.saveConfig(cfg);
        localBus.doPost(new AppConfigChangedEvent(cfg));

        assertTrue(jobCancelledLatch.await(3, TimeUnit.SECONDS), "策略降级必须自动终止运行中的后台作业");
        assertEquals(0, jobManager.getRunningJobCount());
    }

    @Test
    @DisplayName("3. 验证 SftpFileTool patch 唯一匹配与自动备份、stat、rename 以及 delete 核心目录阻断与 HIGH 风险下限")
    void testSftpPatchStatRenameAndHighRiskDelete() {
        JsonFileDataStorageService storage = new JsonFileDataStorageService(tempDir.resolve("sftp-cfg").toString());
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        AppConfig cfg = configRepo.loadConfig();
        cfg.getMcp().setSecurityPolicy(McpSecurityPolicy.AUTO_APPROVE.name());
        configRepo.saveConfig(cfg);
        McpSecurityGateway gateway = new McpSecurityGateway(new DefaultCommandPipeline(Set.of()), configRepo);

        Map<String, String> remoteFs = new ConcurrentHashMap<>();
        remoteFs.put("/opt/app/nginx.conf", "worker_processes 2;\nlisten 80;\n# dup\n# dup\n");

        SftpService mockSftp = new InMemorySftpService(remoteFs);
        SshService connectedSsh = new SshService() {
            @Override
            public boolean isConnected() {
                return true;
            }
        };
        SessionConfig dev = new SessionConfig();
        dev.setId("sftp-dev");
        dev.setName("Sftp-Dev");
        TerminalTab tab = new TerminalTab("Sftp-Dev", dev);
        tab.setSshService(connectedSsh);

        McpSessionBridge bridge = new McpSessionBridge();
        bridge.registerTestTab(tab);

        SftpFileTool sftpTool = new SftpFileTool(bridge, gateway) {
            @Override
            protected SftpService createSftpService(SshService sshService) {
                return mockSftp;
            }
        };
        McpExecutionContext ctx = new McpExecutionContext("test", cfg.getMcp());

        // (A) stat 探测文件元信息
        JsonObject statArgs = new JsonObject();
        statArgs.addProperty("action", "stat");
        statArgs.addProperty("remotePath", "/opt/app/nginx.conf");
        McpToolCallResult statRes = sftpTool.execute(statArgs, ctx);
        assertFalse(statRes.isError());
        assertTrue(statRes.structuredContent().get("exists").getAsBoolean());

        // (B) patch 命中多处且未传 replaceAll=true 应拒绝防误改
        JsonObject ambiguousPatch = new JsonObject();
        ambiguousPatch.addProperty("action", "patch");
        ambiguousPatch.addProperty("remotePath", "/opt/app/nginx.conf");
        ambiguousPatch.addProperty("oldText", "# dup");
        ambiguousPatch.addProperty("newText", "# updated");
        McpToolCallResult ambRes = sftpTool.execute(ambiguousPatch, ctx);
        assertTrue(ambRes.isError());
        assertTrue(ambRes.text().contains("ambiguous"));

        // (C) patch 唯一匹配成功并生成 .bovini.bak 备份
        JsonObject okPatch = new JsonObject();
        okPatch.addProperty("action", "patch");
        okPatch.addProperty("remotePath", "/opt/app/nginx.conf");
        okPatch.addProperty("oldText", "worker_processes 2;");
        okPatch.addProperty("newText", "worker_processes auto;");
        McpToolCallResult patchRes = sftpTool.execute(okPatch, ctx);
        assertFalse(patchRes.isError());
        assertTrue(remoteFs.get("/opt/app/nginx.conf").contains("worker_processes auto;"));
        assertNotNull(patchRes.structuredContent().get("backupPath"));
        assertTrue(remoteFs.containsKey(patchRes.structuredContent().get("backupPath").getAsString()));

        // (D) rename 改名
        JsonObject renameArgs = new JsonObject();
        renameArgs.addProperty("action", "rename");
        renameArgs.addProperty("remotePath", "/opt/app/nginx.conf");
        renameArgs.addProperty("targetPath", "/opt/app/nginx.conf.new");
        McpToolCallResult renRes = sftpTool.execute(renameArgs, ctx);
        assertFalse(renRes.isError());
        assertTrue(remoteFs.containsKey("/opt/app/nginx.conf.new"));

        // (E) delete 核心系统目录 /etc 无论何种策略一律硬阻断
        JsonObject rootDel = new JsonObject();
        rootDel.addProperty("action", "delete");
        rootDel.addProperty("remotePath", "/etc");
        McpToolCallResult rootDelRes = sftpTool.execute(rootDel, ctx);
        assertTrue(rootDelRes.isError());
        assertTrue(rootDelRes.text().contains("protected system directory"));

        // (F) delete 普通路径施加 HIGH 风险下限：AUTO_APPROVE 下仍强制降级触发人工审批
        AtomicInteger approvals = new AtomicInteger(0);
        gateway.setCustomApprovalCallback((s, t, d) -> {
            approvals.incrementAndGet();
            return McpApprovalDecision.REJECT;
        });
        JsonObject normalDel = new JsonObject();
        normalDel.addProperty("action", "delete");
        normalDel.addProperty("remotePath", "/opt/app/nginx.conf.new");
        McpToolCallResult delRejected = sftpTool.execute(normalDel, ctx);
        assertTrue(delRejected.isError());
        assertEquals(1, approvals.get(), "SFTP delete 在 AUTO_APPROVE 下必须降级触发人工审批");
    }

    @Test
    @DisplayName("4. 验证 SshExecManyTool 多机聚合单次审批、Playbook 工具与 MCP Resource Templates")
    void testExecManyPlaybooksAndResourceTemplates() throws Exception {
        JsonFileDataStorageService storage = new JsonFileDataStorageService(tempDir.resolve("ops-cfg").toString());
        JsonConfigRepository configRepo = new JsonConfigRepository(storage);
        AppConfig cfg = configRepo.loadConfig();
        cfg.getMcp().setSecurityPolicy(McpSecurityPolicy.GUARDED.name());
        configRepo.saveConfig(cfg);
        McpSecurityGateway gateway = new McpSecurityGateway(new DefaultCommandPipeline(Set.of()), configRepo);

        SshService ssh1 = stubExecSsh("node-1-ok");
        SshService ssh2 = stubExecSsh("node-2-ok");
        SessionConfig cfg1 = new SessionConfig();
        cfg1.setId("s1");
        cfg1.setName("web-01");
        cfg1.setHost("10.0.1.1");
        SessionConfig cfg2 = new SessionConfig();
        cfg2.setId("s2");
        cfg2.setName("web-02");
        cfg2.setHost("10.0.1.2");

        TerminalTab tab1 = new TerminalTab("web-01", cfg1);
        tab1.setSshService(ssh1);
        TerminalTab tab2 = new TerminalTab("web-02", cfg2);
        tab2.setSshService(ssh2);

        McpSessionBridge bridge = new McpSessionBridge();
        bridge.registerTestTab(tab1);
        bridge.registerTestTab(tab2);

        // (A) bovini_ssh_exec_many 在 2 台主机上只弹 1 次聚合审批框并并发返回 2 台结果
        AtomicInteger batchApprovalCount = new AtomicInteger(0);
        gateway.setCustomApprovalCallback((label, tool, detail) -> {
            batchApprovalCount.incrementAndGet();
            assertTrue(label.contains("web-01") && label.contains("web-02"), "聚合审批必须同时列明全部目标主机");
            return McpApprovalDecision.ALLOW;
        });
        SshExecManyTool execManyTool = new SshExecManyTool(bridge, gateway);
        JsonObject manyArgs = new JsonObject();
        manyArgs.addProperty("command", "uptime");
        manyArgs.addProperty("targets", "*");
        McpToolCallResult manyRes = execManyTool.execute(manyArgs, new McpExecutionContext("test", cfg.getMcp()));
        assertFalse(manyRes.isError());
        assertEquals(1, batchApprovalCount.get(), "多机批量执行必须收敛为单次聚合审批");
        assertEquals(2, manyRes.structuredContent().get("succeeded").getAsInt());

        // (B) PlaybookListTool & PlaybookRunTool (dryRun + 正则断言真实执行)
        JsonPlaybookRepository pbRepo = new JsonPlaybookRepository(tempDir.resolve("ops-cfg").toString());
        Playbook pb = new Playbook("HealthCheck", "Check service status");
        pb.setVariables(Map.of("SVC", "nginx"));
        pb.setSteps(List.of(new PlaybookStep("Check", "echo check-${SVC}", "", "node-1-ok")));
        pbRepo.save(pb);

        PlaybookListTool pbListTool = new PlaybookListTool(pbRepo, gateway);
        McpToolCallResult listRes = pbListTool.execute(new JsonObject(), new McpExecutionContext("test", cfg.getMcp()));
        assertFalse(listRes.isError());
        assertTrue(listRes.text().contains("HealthCheck"));

        PlaybookRunTool pbRunTool = new PlaybookRunTool(pbRepo, bridge, gateway);
        JsonObject dryArgs = new JsonObject();
        dryArgs.addProperty("playbook", "HealthCheck");
        dryArgs.addProperty("dryRun", true);
        JsonObject varsOverride = new JsonObject();
        varsOverride.addProperty("SVC", "redis");
        dryArgs.add("variables", varsOverride);
        McpToolCallResult dryRes = pbRunTool.execute(dryArgs, new McpExecutionContext("test", cfg.getMcp()));
        assertFalse(dryRes.isError());
        assertTrue(dryRes.text().contains("echo check-redis"));

        JsonObject runArgs = new JsonObject();
        runArgs.addProperty("playbook", "HealthCheck");
        runArgs.addProperty("tabId", tab1.getId());
        McpToolCallResult runRes = pbRunTool.execute(runArgs, new McpExecutionContext("test", cfg.getMcp()));
        assertFalse(runRes.isError());
        assertEquals(1, runRes.structuredContent().get("passedSteps").getAsInt());

        // (C) MCP resources/templates/list 与参数化资源 URI（含路径穿越拦截）
        try (HybridRagQueryEngine ragEngine = new HybridRagQueryEngine(tempDir.resolve("rag-p3"))) {
            BoviniWorkspaceResourceProvider resProvider =
                    new BoviniWorkspaceResourceProvider(bridge, null, null, ragEngine, gateway);
            McpCapabilityRegistry registry = new McpCapabilityRegistry(Set.of(), Set.of(resProvider), Set.of());
            McpExecutionGate gate = new McpExecutionGate(registry, gateway);
            McpJsonRpcDispatcher dispatcher = new McpJsonRpcDispatcher(registry, McpOperationFileLogger.getDefaultInstance(), gate);

            String tplRaw = dispatcher.handleRawJson(
                    "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"resources/templates/list\"}", "test");
            JsonArray templates = JsonRpcMessage.gson().fromJson(tplRaw, JsonObject.class)
                    .getAsJsonObject("result").getAsJsonArray("resourceTemplates");
            assertEquals(4, templates.size(), "应暴露 4 个参数化资源模板");

            // 读取内置 Runbook 正文
            String rbRaw = dispatcher.handleRawJson(
                    "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"resources/read\",\"params\":{\"uri\":\"bovini://runbooks/sre-linux-tcp-and-fd-runbook.md\"}}",
                    "test");
            String rbText = JsonRpcMessage.gson().fromJson(rbRaw, JsonObject.class)
                    .getAsJsonObject("result").getAsJsonArray("contents").get(0).getAsJsonObject().get("text").getAsString();
            assertTrue(rbText.contains("TIME_WAIT"));

            // 路径穿越尝试必须被拦截
            String travRaw = dispatcher.handleRawJson(
                    "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"resources/read\",\"params\":{\"uri\":\"bovini://runbooks/../../etc/passwd\"}}",
                    "test");
            String travText = JsonRpcMessage.gson().fromJson(travRaw, JsonObject.class)
                    .getAsJsonObject("result").getAsJsonArray("contents").get(0).getAsJsonObject().get("text").getAsString();
            assertTrue(travText.contains("path traversal forbidden"));

            // 读取近期脱敏审计摘要
            String auditRaw = dispatcher.handleRawJson(
                    "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"resources/read\",\"params\":{\"uri\":\"bovini://audit/recent?limit=5\"}}",
                    "test");
            String auditText = JsonRpcMessage.gson().fromJson(auditRaw, JsonObject.class)
                    .getAsJsonObject("result").getAsJsonArray("contents").get(0).getAsJsonObject().get("text").getAsString();
            assertTrue(auditText.contains("bovini_ssh_exec_many") || auditText.contains("bovini_playbook_run"));
        }
    }

    private static SshService stubExecSsh(String stdout) {
        return new SshService() {
            @Override
            public boolean isConnected() {
                return true;
            }

            @Override
            public CancellableExecResult executeRemoteCommandCancellable(String command,
                                                                         int timeoutSeconds,
                                                                         BooleanSupplier isCancelled,
                                                                         Consumer<Runnable> onCancelRegister) {
                return new CancellableExecResult(0, stdout, "", false, false, false);
            }
        };
    }

    private static final class InMemorySftpService implements SftpService {
        private final Map<String, String> files;

        InMemorySftpService(Map<String, String> files) {
            this.files = files;
        }

        @Override
        public CompletableFuture<String> canonicalPath(String path) {
            return CompletableFuture.completedFuture(path);
        }

        @Override
        public CompletableFuture<List<SftpFileItem>> listDir(String path) {
            List<SftpFileItem> items = new ArrayList<>();
            String prefix = path.endsWith("/") ? path : path + "/";
            for (Map.Entry<String, String> e : files.entrySet()) {
                if (e.getKey().startsWith(prefix)) {
                    String rest = e.getKey().substring(prefix.length());
                    if (!rest.contains("/")) {
                        SftpFileItem item = new SftpFileItem();
                        item.setFilename(rest);
                        item.setDirectory(false);
                        item.setSize(e.getValue().length());
                        item.setPermissions(0644);
                        item.setOwner("root");
                        items.add(item);
                    }
                }
            }
            return CompletableFuture.completedFuture(items);
        }

        @Override
        public CompletableFuture<Void> mkdir(String path) {
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> delete(String path) {
            files.remove(path);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<BatchDeleteResult> deleteBatch(List<String> paths) {
            return CompletableFuture.completedFuture(new BatchDeleteResult());
        }

        @Override
        public CompletableFuture<BatchDeleteResult> deleteBatch(List<String> paths, BatchDeleteListener listener) {
            return CompletableFuture.completedFuture(new BatchDeleteResult());
        }

        @Override
        public CompletableFuture<Void> rename(String oldPath, String newPath) {
            String val = files.remove(oldPath);
            if (val != null) {
                files.put(newPath, val);
            }
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> chmod(String path, int permissions, boolean recursive, int targetFlag) {
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> uploadFiles(List<File> localFiles, String remoteDir) {
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> uploadFiles(List<File> localFiles, String remoteDir, ProgressTask parentTask) {
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> downloadFiles(List<SftpFileItem> remoteFiles, String remoteBaseDir, File localBaseDir) {
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> downloadFiles(List<SftpFileItem> remoteFiles, String remoteBaseDir, File localBaseDir, ProgressTask parentTask) {
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<String> readTextFile(String remotePath) {
            String val = files.get(remotePath);
            if (val == null) {
                return CompletableFuture.failedFuture(new IllegalArgumentException("File not found: " + remotePath));
            }
            return CompletableFuture.completedFuture(val);
        }

        @Override
        public CompletableFuture<Void> writeTextFile(String remotePath, String content) {
            files.put(remotePath, content);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Long> calculateSize(String remotePath) {
            String val = files.get(remotePath);
            return CompletableFuture.completedFuture(val != null ? (long) val.length() : 0L);
        }

        @Override
        public void shutdown() {
            // no-op for in-memory test stub
        }
    }
}
