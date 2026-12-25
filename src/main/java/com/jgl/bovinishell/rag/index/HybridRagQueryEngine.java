package com.jgl.bovinishell.rag.index;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.google.inject.name.Named;
import com.jgl.bovinishell.ai.TerminalErrorMatch;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.RagConfig;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.mcp.security.McpSecretRedactor;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.model.ScriptItem;
import com.jgl.bovinishell.playbook.JsonPlaybookRepository;
import com.jgl.bovinishell.playbook.Playbook;
import com.jgl.bovinishell.playbook.PlaybookRepository;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.rag.embedding.EmbeddingProvider;
import com.jgl.bovinishell.rag.embedding.HttpApiEmbeddingProvider;
import com.jgl.bovinishell.rag.ingest.DefaultRunbookSeeder;
import com.jgl.bovinishell.rag.ingest.MarkdownRunbookChunker;
import com.jgl.bovinishell.rag.model.KnowledgeChunk;
import com.jgl.bovinishell.rag.model.RagSearchHit;
import com.jgl.bovinishell.rag.model.RagSourceType;
import com.jgl.bovinishell.repository.CommandRepository;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.ScriptRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.stream.Stream;

/**
 * 本地轻量堆外混合检索核心引擎 (HybridRagQueryEngine)。
 * <p>
 * 融合 {@link SreBm25InvertedIndex} 词法精确检索与 {@link MmapQuantizedVectorStore} 堆外 Int8 量化语义向量检索，
 * 基于倒数排序融合 (Reciprocal Rank Fusion, RRF) 与主机标签亲和度加权，在 {@code -Xmx512m} 低内存护栏下实现毫秒级私有运维知识召回。
 */
@Singleton
public class HybridRagQueryEngine implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(HybridRagQueryEngine.class);
    private static final double RRF_K = 60.0;
    private static final long MAX_SINGLE_RUNBOOK_BYTES = 512 * 1024L;
    private static final DateTimeFormatter INCIDENT_TS_FMT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final Path baseDirPath;
    private final Path runbooksDir;
    private final Path ragIndexDir;
    private final ConfigRepository configRepository;
    private final ScriptRepository scriptRepository;
    private final CommandRepository commandRepository;
    private final PlaybookRepository playbookRepository;

    private final ReentrantReadWriteLock indexLock = new ReentrantReadWriteLock();
    private final SreBm25InvertedIndex bm25Index = new SreBm25InvertedIndex();
    private final List<KnowledgeChunk> chunkRegistry = new ArrayList<>();
    private final AtomicBoolean initialized = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);

    private volatile EmbeddingProvider embeddingProvider;
    private MmapQuantizedVectorStore vectorStore;
    private volatile int indexedDocCount = 0;

    @Inject
    public HybridRagQueryEngine(
            @Named("app.data.dir") String baseDir,
            ConfigRepository configRepository,
            ScriptRepository scriptRepository,
            CommandRepository commandRepository,
            PlaybookRepository playbookRepository
    ) {
        String effectiveBase = (baseDir != null && !baseDir.isBlank()) ? baseDir : AppConstants.APP_DATA_DIR;
        this.baseDirPath = Path.of(effectiveBase).toAbsolutePath().normalize();
        this.runbooksDir = this.baseDirPath.resolve("runbooks");
        this.ragIndexDir = this.baseDirPath.resolve("rag");
        this.configRepository = configRepository;
        this.scriptRepository = scriptRepository;
        this.commandRepository = commandRepository;
        this.playbookRepository = playbookRepository;
        this.embeddingProvider = new HttpApiEmbeddingProvider(this::resolveRagConfig);
    }

    public HybridRagQueryEngine(Path customBaseDir) {
        this(customBaseDir != null ? customBaseDir.toString() : AppConstants.APP_DATA_DIR,
                null, null, null, null);
    }

    public HybridRagQueryEngine(Path customBaseDir, PlaybookRepository playbookRepository) {
        this(customBaseDir != null ? customBaseDir.toString() : AppConstants.APP_DATA_DIR,
                null, null, null, playbookRepository);
    }

    public void setEmbeddingProviderForTesting(EmbeddingProvider customProvider) {
        if (customProvider != null) {
            this.embeddingProvider = customProvider;
        }
    }

    public Path getRunbooksDir() {
        return runbooksDir;
    }

    public Path getRagIndexDir() {
        return ragIndexDir;
    }

    private RagConfig resolveRagConfig() {
        if (configRepository != null) {
            try {
                AppConfig cfg = configRepository.loadConfig();
                if (cfg != null && cfg.getRag() != null) {
                    return cfg.getRag();
                }
            } catch (Exception e) {
                log.trace("Failed to load RagConfig: {}", e.getMessage());
            }
        }
        return new RagConfig();
    }

    /**
     * 惰性初始化并全量构建混合索引（线程安全且仅在首次查询或显式刷新时触发）。
     */
    public void ensureInitialized() {
        if (closed.get() || initialized.get()) {
            return;
        }
        if (initialized.compareAndSet(false, true)) {
            rebuildIndex();
        }
    }

    /**
     * 在后台虚拟线程异步重建索引。
     */
    public CompletableFuture<Integer> rebuildIndexAsync() {
        return CompletableFuture.supplyAsync(this::rebuildIndex, AppExecutors.virtualIo());
    }

    /**
     * 同步执行全量多源运维知识摄取、凭据脱敏与堆外 MMAP 混合索引构建。
     *
     * @return 构建完成的知识切片总数
     */
    public int rebuildIndex() {
        if (closed.get()) {
            return 0;
        }
        indexLock.writeLock().lock();
        try {
            initialized.set(true);
            DefaultRunbookSeeder.seedIfEmpty(runbooksDir);
            Files.createDirectories(ragIndexDir);

            if (vectorStore == null) {
                vectorStore = new MmapQuantizedVectorStore(
                        ragIndexDir.resolve("vectors.mmap"),
                        embeddingProvider.dimensions()
                );
            } else {
                vectorStore.reset();
            }
            bm25Index.clear();
            chunkRegistry.clear();

            int docCounter = 0;

            // 1. 摄取 runbooks/ 目录（含子目录 incidents/）下的 .md 与 .txt 知识手册
            if (Files.isDirectory(runbooksDir)) {
                List<Path> mdFiles;
                try (Stream<Path> walk = Files.walk(runbooksDir, 3)) {
                    mdFiles = walk.filter(Files::isRegularFile)
                            .filter(p -> {
                                String fn = p.getFileName().toString().toLowerCase(Locale.ROOT);
                                return !fn.startsWith(".") && (fn.endsWith(".md") || fn.endsWith(".txt"));
                            })
                            .sorted()
                            .toList();
                }
                for (Path file : mdFiles) {
                    try {
                        long size = Files.size(file);
                        if (size <= 0 || size > MAX_SINGLE_RUNBOOK_BYTES) {
                            continue;
                        }
                        String raw = Files.readString(file, StandardCharsets.UTF_8);
                        boolean isIncident = file.toAbsolutePath().normalize().toString()
                                .replace('\\', '/').contains("/incidents/");
                        RagSourceType srcType = isIncident ? RagSourceType.INCIDENT_LOG : RagSourceType.RUNBOOK;
                        String relDocId = "runbook:" + runbooksDir.relativize(file).toString().replace('\\', '/');
                        List<KnowledgeChunk> chunks = MarkdownRunbookChunker.chunkMarkdown(
                                relDocId,
                                srcType,
                                stripExtension(file.getFileName().toString()),
                                raw,
                                file.toAbsolutePath().toString(),
                                Files.getLastModifiedTime(file).toMillis()
                        );
                        if (!chunks.isEmpty()) {
                            docCounter++;
                            indexChunksInternal(chunks);
                        }
                    } catch (Exception ex) {
                        log.warn("Skipped runbook file [{}]: {}", file, ex.getMessage());
                    }
                }
            }

            // 2. 摄取运维脚本库与快捷命令库
            docCounter += ingestSavedScriptsAndCommands();

            // 3. 摄取自动化运维剧本 (Playbook)，打通「查知识 -> 跑剧本」统一检索与 AI 诊断推荐闭环
            docCounter += ingestPlaybooks();

            this.indexedDocCount = docCounter;
            log.info("Hybrid Local RAG index ready: {} chunks across {} sources (off-heap vectors.mmap={}KB)",
                    chunkRegistry.size(), docCounter,
                    vectorStore.getBackingFile().exists() ? (vectorStore.getBackingFile().length() / 1024) : 0);
            return chunkRegistry.size();
        } catch (Exception e) {
            log.warn("Failed to rebuild Local RAG index: {}", e.getMessage());
            return chunkRegistry.size();
        } finally {
            indexLock.writeLock().unlock();
        }
    }

    private int ingestSavedScriptsAndCommands() {
        int count = 0;
        if (scriptRepository != null) {
            try {
                List<ScriptItem> scripts = scriptRepository.findAll();
                if (scripts != null) {
                    for (ScriptItem item : scripts) {
                        if (item == null || item.getContent() == null || item.getContent().isBlank()) continue;
                        String md = "# " + item.getName() + "\nTags: script, shell\n```bash\n" + item.getContent() + "\n```";
                        List<KnowledgeChunk> chunks = MarkdownRunbookChunker.chunkMarkdown(
                                "script:" + item.getName(), RagSourceType.SAVED_SCRIPT,
                                item.getName(), md, "", System.currentTimeMillis());
                        if (!chunks.isEmpty()) {
                            count++;
                            indexChunksInternal(chunks);
                        }
                    }
                }
            } catch (Exception e) {
                log.trace("Skipped indexing ScriptRepository: {}", e.getMessage());
            }
        }
        if (commandRepository != null) {
            try {
                List<CommandCategory> cats = commandRepository.findAll();
                if (cats != null) {
                    for (CommandCategory cat : cats) {
                        if (cat == null || cat.getCommands() == null || cat.getCommands().isEmpty()) continue;
                        StringBuilder sb = new StringBuilder("# 快捷命令分类: ").append(cat.getName()).append("\n");
                        for (CommandItem ci : cat.getCommands()) {
                            if (ci == null || ci.getCommandText() == null) continue;
                            sb.append("## ").append(ci.getName()).append("\n```bash\n")
                              .append(ci.getCommandText()).append("\n```\n");
                        }
                        List<KnowledgeChunk> chunks = MarkdownRunbookChunker.chunkMarkdown(
                                "cmdcat:" + cat.getName(), RagSourceType.SAVED_COMMAND,
                                cat.getName(), sb.toString(), "", System.currentTimeMillis());
                        if (!chunks.isEmpty()) {
                            count++;
                            indexChunksInternal(chunks);
                        }
                    }
                }
            } catch (Exception e) {
                log.trace("Skipped indexing CommandRepository: {}", e.getMessage());
            }
        }
        return count;
    }

    private int ingestPlaybooks() {
        int count = 0;
        PlaybookRepository repo = resolvePlaybookRepositoryForRead();
        if (repo == null) {
            return 0;
        }
        try {
            List<Playbook> playbooks = repo.getAll();
            if (playbooks == null || playbooks.isEmpty()) {
                return 0;
            }
            for (Playbook pb : playbooks) {
                if (pb == null || pb.getName().isBlank()) {
                    continue;
                }
                String safeName = McpSecretRedactor.redact(pb.getName().strip());
                String safeDesc = McpSecretRedactor.redact(pb.getDescription().strip());
                StringBuilder body = new StringBuilder();
                if (!safeDesc.isEmpty()) {
                    body.append(safeDesc).append('\n');
                }
                String firstCmd = "";
                List<PlaybookStep> steps = pb.getSteps();
                for (int i = 0; i < steps.size(); i++) {
                    PlaybookStep step = steps.get(i);
                    if (step == null) {
                        continue;
                    }
                    String stepName = McpSecretRedactor.redact(step.getName().strip());
                    String stepCmd = McpSecretRedactor.redact(step.getCommand().strip());
                    if (firstCmd.isEmpty() && !stepCmd.isEmpty()) {
                        firstCmd = stepCmd;
                    }
                    body.append(i + 1).append(". ").append(stepName);
                    if (!stepCmd.isEmpty()) {
                        body.append(": `").append(stepCmd.replace('\n', ' ')).append('`');
                    }
                    body.append('\n');
                }
                if (!pb.getVariables().isEmpty()) {
                    body.append("Variables: ").append(String.join(", ", pb.getVariables().keySet())).append('\n');
                }

                String content = body.toString().strip();
                if (content.isEmpty()) {
                    content = safeName;
                }
                String docId = "playbook:" + pb.getId();
                String headingPath = safeName + " (" + steps.size() + " steps)";
                KnowledgeChunk chunk = new KnowledgeChunk(
                        docId + "#0",
                        docId,
                        RagSourceType.PLAYBOOK,
                        safeName,
                        headingPath,
                        content,
                        firstCmd,
                        pb.getId(),
                        1,
                        Math.max(1, steps.size()),
                        List.of("playbook", "automation"),
                        pb.getUpdatedAt() > 0 ? pb.getUpdatedAt() : System.currentTimeMillis()
                );
                indexChunksInternal(List.of(chunk));
                count++;
            }
        } catch (Exception e) {
            log.trace("Skipped indexing PlaybookRepository: {}", e.getMessage());
        }
        return count;
    }

    private PlaybookRepository resolvePlaybookRepositoryForRead() {
        if (playbookRepository != null) {
            return playbookRepository;
        }
        Path playbooksFile = baseDirPath.resolve(AppConstants.PLAYBOOKS_FILENAME);
        if (Files.isRegularFile(playbooksFile)) {
            return new JsonPlaybookRepository(baseDirPath.toString());
        }
        return null;
    }

    private void indexChunksInternal(List<KnowledgeChunk> chunks) throws IOException {
        for (KnowledgeChunk chunk : chunks) {
            int ordinal = chunkRegistry.size();
            chunkRegistry.add(chunk);
            bm25Index.addChunk(ordinal, chunk);
            String embedInput = chunk.headingPath() + "\n" + String.join(" ", chunk.tags()) + "\n" + chunk.content();
            float[] vec = embeddingProvider.embed(embedInput);
            vectorStore.appendVector(vec);
        }
    }

    /**
     * 执行双路混合检索（BM25F + 堆外 Int8 余弦相似度 + RRF 倒数排序融合 + 主机标签亲和加权）。
     *
     * @param query       自然语言提问或原始报错行
     * @param contextTags 当前终端会话关联的环境/主机标签（可为空）
     * @param topK        最大返回命中数
     * @return 按融合得分降序排列的命中列表
     */
    public List<RagSearchHit> search(String query, Set<String> contextTags, int topK) {
        return search(query, contextTags, null, topK);
    }

    /**
     * 支持按来源类型集合（{@link RagSourceType}）过滤的双路混合检索。
     *
     * @param query        自然语言提问或原始报错行
     * @param contextTags  当前终端会话关联的环境/主机标签（可为空）
     * @param allowedTypes 允许返回的来源类型集合（为空或 null 表示全部来源）
     * @param topK         最大返回命中数
     * @return 按融合得分降序排列的命中列表
     */
    public List<RagSearchHit> search(String query, Set<String> contextTags, Set<RagSourceType> allowedTypes, int topK) {
        if (query == null || query.isBlank() || closed.get()) {
            return List.of();
        }
        ensureInitialized();
        int limit = Math.clamp(topK > 0 ? topK : AppConstants.DEFAULT_RAG_TOP_K, 1, 20);
        boolean filterByType = allowedTypes != null && !allowedTypes.isEmpty();

        indexLock.readLock().lock();
        try {
            int total = chunkRegistry.size();
            if (total == 0) {
                return List.of();
            }

            double[] bm25Scores = bm25Index.scoreAll(query);
            float[] qVec = embeddingProvider.embed(query);
            float[] vecScores = vectorStore != null ? vectorStore.scoreAllCosine(qVec) : new float[0];

            Map<Integer, Integer> bm25Rank = computeDenseRanks(bm25Scores, 0.01);
            Map<Integer, Integer> vecRank = computeFloatRanks(vecScores, 0.08f);

            List<RagSearchHit> candidates = new ArrayList<>();
            for (int i = 0; i < total; i++) {
                KnowledgeChunk chunk = chunkRegistry.get(i);
                if (filterByType && !allowedTypes.contains(chunk.sourceType())) {
                    continue;
                }
                Integer rLex = bm25Rank.get(i);
                Integer rVec = vecRank.get(i);
                if (rLex == null && rVec == null) {
                    continue;
                }
                double rrf = 0.0;
                if (rLex != null) {
                    rrf += 1.15 / (RRF_K + rLex);
                }
                if (rVec != null) {
                    rrf += 0.95 / (RRF_K + rVec);
                }

                // 包含可执行排障命令的应急处置切片在同一手册内优先于纯现象描述段落
                if (!chunk.suggestedCommand().isEmpty()) {
                    rrf += 0.0025;
                }
                // 会话主机/环境标签亲和度加权
                if (contextTags != null && !contextTags.isEmpty() && !chunk.tags().isEmpty()) {
                    for (String t : chunk.tags()) {
                        if (contextTags.contains(t.toLowerCase(Locale.ROOT))) {
                            rrf += 0.006;
                        }
                    }
                }

                double lexScore = i < bm25Scores.length ? bm25Scores[i] : 0.0;
                double vScore = i < vecScores.length ? vecScores[i] : 0.0;
                candidates.add(new RagSearchHit(chunk, rrf, lexScore, vScore, buildCompactSnippet(chunk.content())));
            }

            candidates.sort(Comparator.comparingDouble(RagSearchHit::finalScore).reversed());
            return candidates.size() <= limit ? candidates : new ArrayList<>(candidates.subList(0, limit));
        } finally {
            indexLock.readLock().unlock();
        }
    }

    /**
     * 按来源类型浏览已索引切片（用于搜索框为空时按「全部 / 知识 / 剧本 / 脚本」筛选快速展示）。
     */
    public List<RagSearchHit> listBySourceTypes(Set<RagSourceType> allowedTypes, int limit) {
        if (closed.get()) {
            return List.of();
        }
        ensureInitialized();
        int max = Math.clamp(limit > 0 ? limit : 12, 1, 50);
        boolean filterByType = allowedTypes != null && !allowedTypes.isEmpty();

        indexLock.readLock().lock();
        try {
            List<RagSearchHit> out = new ArrayList<>();
            for (KnowledgeChunk chunk : chunkRegistry) {
                if (filterByType && !allowedTypes.contains(chunk.sourceType())) {
                    continue;
                }
                out.add(new RagSearchHit(chunk, 1.0, 0.0, 0.0, buildCompactSnippet(chunk.content())));
                if (out.size() >= max) {
                    break;
                }
            }
            return out;
        } finally {
            indexLock.readLock().unlock();
        }
    }

    public List<RagSearchHit> search(String query, int topK) {
        return search(query, Set.of(), topK);
    }

    /**
     * 安全沉淀保存一篇私有 Markdown Runbook 文档（强制执行凭据脱敏、路径防穿越清洗与原子写盘）并即时刷新索引。
     * 同名 slug 会覆盖更新（适用于 MCP 幂等沉淀）。
     */
    public Path saveRunbook(String title, String markdownBody, List<String> tags) throws IOException {
        return writeRunbookInternal(title, markdownBody, tags, false);
    }

    /**
     * 新增一篇私有 Markdown Runbook 文档（自动避让同名文件绝不静默覆盖，支持空白正文自动套用排查骨架）并即时刷新索引。
     */
    public Path createRunbook(String title, String markdownBody, List<String> tags) throws IOException {
        return writeRunbookInternal(title, markdownBody, tags, true);
    }

    private Path writeRunbookInternal(String title, String markdownBody, List<String> tags, boolean ensureUniqueFile)
            throws IOException {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Runbook title cannot be blank");
        }
        String safeTitle = McpSecretRedactor.redact(title.strip());
        String safeBody = McpSecretRedactor.redact(markdownBody != null ? markdownBody.strip() : "");
        if (safeBody.isEmpty()) {
            safeBody = """
                    ## 1. 现象与排查步骤
                    记录触发条件、关键报错与排查命令：

                    ```bash
                    # 在此填写排查命令
                    ```
                    """.strip();
        }
        String slug = slugifyFileName(safeTitle);
        Files.createDirectories(runbooksDir);
        Path target = resolveTargetRunbookPath(slug, ensureUniqueFile);

        StringBuilder fullMd = new StringBuilder();
        if (!safeBody.startsWith("# ")) {
            fullMd.append("# ").append(safeTitle).append('\n');
        }
        if (tags != null && !tags.isEmpty() && !safeBody.toLowerCase(Locale.ROOT).contains("tags:")) {
            fullMd.append("Tags: ").append(String.join(", ", tags)).append("\n\n");
        } else if (!safeBody.startsWith("# ")) {
            fullMd.append('\n');
        }
        fullMd.append(safeBody).append('\n');

        writeAtomically(target, fullMd.toString());
        rebuildIndex();
        return target;
    }

    private Path resolveTargetRunbookPath(String slug, boolean ensureUniqueFile) {
        Path candidate = runbooksDir.resolve(slug + ".md").normalize();
        if (!candidate.startsWith(runbooksDir)) {
            throw new SecurityException("Illegal runbook path traversal rejected: " + slug);
        }
        if (!ensureUniqueFile || !Files.exists(candidate)) {
            return candidate;
        }
        for (int suffix = 2; suffix < 10_000; suffix++) {
            Path alt = runbooksDir.resolve(slug + "-" + suffix + ".md").normalize();
            if (!alt.startsWith(runbooksDir)) {
                throw new SecurityException("Illegal runbook path traversal rejected: " + slug);
            }
            if (!Files.exists(alt)) {
                return alt;
            }
        }
        return runbooksDir.resolve(slug + "-" + System.currentTimeMillis() + ".md").normalize();
    }

    /**
     * 将已解决的终端排障上下文自动归档至 {@code runbooks/incidents/} 并刷新索引。
     */
    public Path archiveResolvedIncident(TerminalErrorMatch match, String resolutionNotes) throws IOException {
        if (match == null) {
            return null;
        }
        Path incidentsDir = runbooksDir.resolve("incidents");
        Files.createDirectories(incidentsDir);
        String fileName = "incident-" + match.getCategory().toLowerCase(Locale.ROOT) + "-"
                + LocalDateTime.now().format(INCIDENT_TS_FMT) + ".md";
        Path target = incidentsDir.resolve(fileName).normalize();
        if (!target.startsWith(incidentsDir)) {
            throw new SecurityException("Invalid incident archive path");
        }

        String md = """
                # 历史故障归档: %s
                Tags: incident, %s

                ## 捕获异常特征
                ```text
                %s
                ```

                ## 排障归因与修复方案
                %s

                ```bash
                %s
                ```
                """.formatted(
                McpSecretRedactor.redact(match.getTitle()),
                match.getCategory().toLowerCase(Locale.ROOT),
                McpSecretRedactor.redact(match.getMatchedSnippet()),
                McpSecretRedactor.redact(resolutionNotes != null && !resolutionNotes.isBlank()
                        ? resolutionNotes : match.getRootCauseZh()),
                McpSecretRedactor.redact(match.getSuggestedCommand())
        );

        writeAtomically(target, md);
        rebuildIndex();
        return target;
    }

    public int getIndexedChunkCount() {
        ensureInitialized();
        indexLock.readLock().lock();
        try {
            return chunkRegistry.size();
        } finally {
            indexLock.readLock().unlock();
        }
    }

    public int getIndexedDocCount() {
        ensureInitialized();
        return indexedDocCount;
    }

    public List<File> listRunbookFiles() {
        ensureInitialized();
        if (!Files.isDirectory(runbooksDir)) {
            return List.of();
        }
        try (Stream<Path> walk = Files.walk(runbooksDir, 3)) {
            return walk.filter(Files::isRegularFile)
                    .filter(p -> {
                        String fn = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        return !fn.startsWith(".") && (fn.endsWith(".md") || fn.endsWith(".txt"));
                    })
                    .sorted()
                    .map(Path::toFile)
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static Map<Integer, Integer> computeDenseRanks(double[] scores, double threshold) {
        List<Integer> indices = new ArrayList<>();
        for (int i = 0; i < scores.length; i++) {
            if (scores[i] > threshold) {
                indices.add(i);
            }
        }
        indices.sort((a, b) -> Double.compare(scores[b], scores[a]));
        Map<Integer, Integer> rankMap = new HashMap<>(indices.size() * 2);
        for (int r = 0; r < indices.size(); r++) {
            rankMap.put(indices.get(r), r + 1);
        }
        return rankMap;
    }

    private static Map<Integer, Integer> computeFloatRanks(float[] scores, float threshold) {
        List<Integer> indices = new ArrayList<>();
        for (int i = 0; i < scores.length; i++) {
            if (scores[i] > threshold) {
                indices.add(i);
            }
        }
        indices.sort((a, b) -> Float.compare(scores[b], scores[a]));
        Map<Integer, Integer> rankMap = new HashMap<>(indices.size() * 2);
        for (int r = 0; r < indices.size(); r++) {
            rankMap.put(indices.get(r), r + 1);
        }
        return rankMap;
    }

    private static String buildCompactSnippet(String content) {
        if (content == null || content.isBlank()) {
            return "";
        }
        String bodyOnly = content
                .replaceAll("(?m)^#{1,4}\\s+.*$", "")
                .replaceAll("(?im)^(?:tags|标签)\\s*[:：].*$", "")
                .replaceAll("```[a-zA-Z0-9_-]*", "")
                .replace("```", "")
                .replaceAll("\\s+", " ")
                .strip();
        if (bodyOnly.isEmpty()) {
            bodyOnly = content.replaceAll("(?m)^#+\\s*", "").replaceAll("\\s+", " ").strip();
        }
        return bodyOnly.length() <= 200 ? bodyOnly : bodyOnly.substring(0, 197) + "...";
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    static String slugifyFileName(String title) {
        String cleaned = title.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\u4e00-\\u9fa5_-]+", "-")
                .replaceAll("^-+|-+$", "");
        if (cleaned.isEmpty()) {
            cleaned = "runbook-" + System.currentTimeMillis();
        }
        return cleaned.length() > 64 ? cleaned.substring(0, 64) : cleaned;
    }

    private static void writeAtomically(Path target, String text) throws IOException {
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path tmp = target.resolveSibling("." + target.getFileName() + ".tmp");
        Files.writeString(tmp, text, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            indexLock.writeLock().lock();
            try {
                if (vectorStore != null) {
                    vectorStore.close();
                    vectorStore = null;
                }
                bm25Index.clear();
                chunkRegistry.clear();
            } finally {
                indexLock.writeLock().unlock();
            }
        }
    }
}
