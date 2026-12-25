package com.jgl.bovinishell.rag;

import com.jgl.bovinishell.ai.AiDiagnosticService;
import com.jgl.bovinishell.ai.TerminalErrorMatch;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.playbook.JsonPlaybookRepository;
import com.jgl.bovinishell.playbook.Playbook;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.rag.index.HybridRagQueryEngine;
import com.jgl.bovinishell.rag.index.MmapQuantizedVectorStore;
import com.jgl.bovinishell.rag.model.RagSearchHit;
import com.jgl.bovinishell.rag.model.RagSourceType;
import com.jgl.bovinishell.repository.impl.JsonCommandRepository;
import com.jgl.bovinishell.repository.impl.JsonHistoryRepository;
import com.jgl.bovinishell.repository.impl.JsonKeyRepository;
import com.jgl.bovinishell.repository.impl.JsonProjectRepository;
import com.jgl.bovinishell.repository.impl.JsonSessionRepository;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportStrategy;
import com.jgl.bovinishell.service.impl.ConfigImportExportServiceImpl;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.model.SyncPlainSnapshot;
import com.jgl.bovinishell.sync.snapshot.SyncSnapshotAssembler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Sprint 2：堆外混合检索 Local RAG 运维知识库、强制脱敏与云同步边界全链路测试")
class HybridRagEngineAndSyncBoundaryTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("1. 验证 MmapQuantizedVectorStore 动态扩容 (>256 槽)、SQ8 余弦相似度精度与 DirectBufferCleaner 即时反映射删除")
    void testMmapQuantizedVectorStoreDynamicGrowthAndCleanUnmap() throws Exception {
        Path mmapFile = tempDir.resolve("rag/vectors.mmap");
        try (MmapQuantizedVectorStore store = new MmapQuantizedVectorStore(mmapFile, 512)) {
            float[] targetVec = new float[512];
            targetVec[0] = 0.8f;
            targetVec[1] = 0.6f; // L2 norm = 1.0

            float[] orthoVec = new float[512];
            orthoVec[10] = 1.0f;

            assertEquals(0, store.appendVector(targetVec));
            assertEquals(1, store.appendVector(orthoVec));

            // 连续写入超过初始 256 槽触发堆外重映射扩容
            for (int i = 2; i < 300; i++) {
                float[] v = new float[512];
                v[i % 512] = 1.0f;
                store.appendVector(v);
            }
            assertEquals(300, store.size());

            float[] scores = store.scoreAllCosine(targetVec);
            assertEquals(300, scores.length);
            assertTrue(scores[0] > 0.99f, "SQ8 量化自相似余弦分应接近 1.0，实际=" + scores[0]);
            assertTrue(Math.abs(scores[1]) < 0.05f, "正交向量余弦分应接近 0，实际=" + scores[1]);
        }

        // close() 后必须已通过 DirectBufferCleaner 解除 OS 文件映射，允许在 Windows/macOS/Linux 立即删除
        assertTrue(Files.deleteIfExists(mmapFile), "DirectBufferCleaner 解除映射后应可立即删除 vectors.mmap");
    }

    @Test
    @DisplayName("2. 验证自然语言与精确报错码 RRF 混合检索、敏感凭据入库前 100% 脱敏及三擎 AI 诊断增强")
    void testHybridRrfSearchSecretRedactionAndTriEngineDiagnosis() throws Exception {
        Path wsDir = tempDir.resolve("workspace");
        try (HybridRagQueryEngine engine = new HybridRagQueryEngine(wsDir)) {
            int seededChunks = engine.rebuildIndex();
            assertTrue(seededChunks >= 6, "首次初始化应自动释放并索引内置生产排障 Runbook 切片");

            // 写入包含敏感数据库连接密码与 API Key 的私有 Redis 排障手册，验证强制脱敏与代码块完整保护
            Path saved = engine.saveRunbook(
                    "生产 Redis 连接池打满与 maxclients 调优手册",
                    """
                    ## 故障现象
                    应用报 `ERR max number of clients reached`，排查时注意旧配置：
                    redis_url = redis://:MySuperSecretRedisPass999@10.20.30.40:6379/0
                    OPENAI_API_KEY=sk-proj-1234567890abcdefghijklmnopqrstuvwxyzABCD

                    ## 标准应急处置步骤
                    ```bash
                    redis-cli info clients && redis-cli config get maxclients
                    ```
                    """,
                    List.of("redis", "prod", "cache")
            );
            assertTrue(Files.exists(saved));

            // 1) 验证落盘与内存索引中绝无明文密码或 API Key 残留
            String savedDiskText = Files.readString(saved, StandardCharsets.UTF_8);
            assertFalse(savedDiskText.contains("MySuperSecretRedisPass999"), "明文 Redis 密码必须被脱敏");
            assertFalse(savedDiskText.contains("sk-proj-1234567890"), "明文 API Key 必须被脱敏");
            assertTrue(savedDiskText.contains("[REDACTED_BY_BOVINISHELL]"));

            // 2) 验证中文自然语言提问 + 标签亲和召回
            List<RagSearchHit> redisHits = engine.search("上次 Redis 连接数打满怎么查 maxclients", Set.of("redis", "prod"), 3);
            assertFalse(redisHits.isEmpty());
            RagSearchHit topRedis = redisHits.get(0);
            assertTrue(topRedis.chunk().title().contains("Redis"));
            assertEquals("redis-cli info clients && redis-cli config get maxclients", topRedis.chunk().suggestedCommand());
            assertTrue(topRedis.chunk().startLine() >= 1 && topRedis.chunk().endLine() >= topRedis.chunk().startLine());

            // 3) 验证精确内核参数/状态码检索 (TIME_WAIT)
            List<RagSearchHit> tcpHits = engine.search("TIME_WAIT Cannot assign requested address", 3);
            assertFalse(tcpHits.isEmpty());
            assertTrue(tcpHits.get(0).chunk().content().contains("tcp_tw_reuse"));

            // 4) 验证历史排障自动归档与 AiDiagnosticService 三擎输出融合
            TerminalErrorMatch oomMatch = new TerminalErrorMatch(
                    "JAVA_OOM",
                    "Java 虚拟机内存溢出 (OutOfMemoryError)",
                    "java.lang.OutOfMemoryError: Java heap space",
                    "JVM 堆内存耗尽",
                    "JVM heap exhausted",
                    "jcmd 1 GC.heap_info"
            );
            Path incidentPath = engine.archiveResolvedIncident(oomMatch, "扩容 -Xmx4g 并修复缓存未设 TTL 问题");
            assertNotNull(incidentPath);
            assertTrue(Files.exists(incidentPath));

            AiDiagnosticService aiService = new AiDiagnosticService(null, engine);
            String triReport = aiService.formatOfflineDiagnosis(oomMatch);
            assertTrue(triReport.contains("本地私有知识库 (Local RAG) 相似命中"), "诊断报告应融合本地私有知识库命中卡片");
        }
    }

    @Test
    @DisplayName("3. 验证架构决策 #2 云同步边界：Markdown Runbooks 跨端同步落盘、阻断路径穿越，且忽略本机 rag/vectors.mmap 索引")
    void testCloudSyncRunbooksIncludedWhileMmapIndexExcluded() throws Exception {
        Path deviceADir = tempDir.resolve("device-a");
        Path deviceBDir = tempDir.resolve("device-b");
        Files.createDirectories(deviceADir);
        Files.createDirectories(deviceBDir);

        // 1) 验证 Git 仓库 .gitignore 严格排除 rag/ 与 *.mmap，但不排除 runbooks/
        GitEnvironmentService gitSvc = new GitEnvironmentService();
        Files.writeString(deviceADir.resolve("app_config.json"), "{}", StandardCharsets.UTF_8);
        gitSvc.ensureGitIgnore(deviceADir.toFile());
        String gitignore = Files.readString(deviceADir.resolve(".gitignore"), StandardCharsets.UTF_8);
        assertTrue(gitignore.contains("rag/"), ".gitignore 必须排除本机派生索引目录 rag/");
        assertTrue(gitignore.contains("*.mmap"), ".gitignore 必须排除堆外映射文件 *.mmap");
        assertFalse(gitignore.contains("runbooks/"), ".gitignore 不得排除需要跨端协同的 runbooks/ 源文档目录");

        // 2) 在设备 A 构建知识库（同时生成 runbooks/*.md 与 rag/vectors.mmap）并组装云同步快照
        try (HybridRagQueryEngine engineA = new HybridRagQueryEngine(deviceADir)) {
            engineA.rebuildIndex();
            engineA.saveRunbook("团队网关 Nginx 504 排障规范", "## 检查上游耗时\n```bash\ntail -n 50 /var/log/nginx/error.log\n```", List.of("nginx"));
            assertTrue(Files.exists(deviceADir.resolve("rag/vectors.mmap")));
        }

        SyncSnapshotAssembler assemblerA = createAssembler(deviceADir);
        SessionConfig s = new SessionConfig();
        s.setName("gw-01");
        s.setHost("10.0.0.1");
        new JsonSessionRepository(new JsonFileDataStorageService(deviceADir.toString()), deviceADir.toString()).save(s);

        SyncPlainSnapshot snapshot = assemblerA.buildLocalSnapshot(new CloudSyncConfig());
        assertFalse(snapshot.getRunbookFiles().isEmpty(), "云同步快照应包含 Markdown Runbooks 源文档");
        assertTrue(snapshot.getRunbookFiles().keySet().stream().anyMatch(k -> k.contains("nginx-504")),
                "云同步快照应打包新建的团队 Runbook");
        assertFalse(snapshot.getConfigFiles().containsKey("vectors.mmap"), "vectors.mmap 绝不能打入云同步快照");

        // 注入恶意路径穿越条目验证恢复端安全拦截
        snapshot.getRunbookFiles().put("../../escape-evil.md", "# Evil");

        // 3) 在全新设备 B 恢复云同步快照，验证 Runbooks 完整还原且路径穿越被拦截
        SyncSnapshotAssembler assemblerB = createAssembler(deviceBDir);
        assertTrue(assemblerB.applyRemoteSnapshot(snapshot, ImportStrategy.OVERWRITE, false).isSuccess());
        assertFalse(Files.exists(tempDir.resolve("escape-evil.md")), "路径穿越条目必须被安全拦截");

        try (HybridRagQueryEngine engineB = new HybridRagQueryEngine(deviceBDir)) {
            engineB.rebuildIndex();
            List<RagSearchHit> hitsOnB = engineB.search("Nginx 504 上游耗时", 3);
            assertFalse(hitsOnB.isEmpty(), "设备 B 基于同步后的 Markdown 源文档自动重建本地索引后应立即命中团队规范");
            assertTrue(hitsOnB.get(0).chunk().title().contains("Nginx 504"));
        }
    }

    @Test
    @DisplayName("4. 验证运维知识库 (RAG) 统一索引自动化运维剧本 (PLAYBOOK) 且保持 playbooks.json 持久化边界独立")
    void testRagUnifiesPlaybookIndexingAndPreservesStorageBoundary() {
        Path unifiedDir = tempDir.resolve("rag-playbook-unified");
        JsonPlaybookRepository playbookRepo = new JsonPlaybookRepository(unifiedDir.toString());
        Playbook customPlaybook = new Playbook("UNIQUE_PLAYBOOK_CANARY_9981", "统一工作台自动化剧本索引验证");
        customPlaybook.getSteps().add(new PlaybookStep("巡检步骤", "echo PLAYBOOK_ONLY_TOKEN_7741", "", ""));
        playbookRepo.save(customPlaybook);
        assertTrue(playbookRepo.getAll().size() >= 4, "Playbook 仓储应独立正常保存内置与自定义剧本");

        try (HybridRagQueryEngine engine = new HybridRagQueryEngine(unifiedDir, playbookRepo)) {
            int chunks = engine.rebuildIndex();
            assertTrue(chunks > 0, "运维知识库应正常索引内置 SRE Runbook 与自动化剧本");

            List<RagSearchHit> canaryHits = engine.search(
                    "UNIQUE_PLAYBOOK_CANARY_9981 PLAYBOOK_ONLY_TOKEN_7741",
                    Set.of(),
                    Set.of(RagSourceType.PLAYBOOK),
                    10
            );
            assertFalse(canaryHits.isEmpty(), "统一检索应能命中自定义自动化运维剧本");
            RagSearchHit hit = canaryHits.get(0);
            assertEquals(RagSourceType.PLAYBOOK, hit.chunk().sourceType());
            assertEquals("playbook:" + customPlaybook.getId(), hit.chunk().docId());
            assertEquals(customPlaybook.getId(), hit.chunk().sourcePath());

            // 按 RUNBOOK 类型过滤时不应混入 PLAYBOOK 条目
            List<RagSearchHit> runbookOnly = engine.search(
                    "UNIQUE_PLAYBOOK_CANARY_9981 PLAYBOOK_ONLY_TOKEN_7741",
                    Set.of(),
                    Set.of(RagSourceType.RUNBOOK),
                    10
            );
            assertTrue(runbookOnly.stream().noneMatch(h -> h.chunk().sourceType() == RagSourceType.PLAYBOOK),
                    "按 RUNBOOK 过滤时不应返回 PLAYBOOK 类型命中");
        }

        // 验证 RAG 重建索引绝不篡改 playbooks.json 源数据
        assertTrue(playbookRepo.getAll().stream().anyMatch(pb -> "UNIQUE_PLAYBOOK_CANARY_9981".equals(pb.getName())),
                "运维知识库重建索引不得破坏自动化运维剧本持久化数据");
    }

    private static SyncSnapshotAssembler createAssembler(Path dir) {
        String base = dir.toAbsolutePath().toString();
        JsonFileDataStorageService storage = new JsonFileDataStorageService(base);
        JsonCommandRepository cmdRepo = new JsonCommandRepository(storage, base);
        JsonHistoryRepository histRepo = new JsonHistoryRepository(storage, base);
        JsonKeyRepository keyRepo = new JsonKeyRepository(storage, base);
        JsonProjectRepository projRepo = new JsonProjectRepository(storage, base);
        JsonSessionRepository sessRepo = new JsonSessionRepository(storage, base);
        ConfigImportExportServiceImpl importExport = new ConfigImportExportServiceImpl(
                cmdRepo, histRepo, keyRepo, projRepo, sessRepo, storage, base);
        return new SyncSnapshotAssembler(cmdRepo, histRepo, keyRepo, projRepo, sessRepo, importExport, base);
    }
}
