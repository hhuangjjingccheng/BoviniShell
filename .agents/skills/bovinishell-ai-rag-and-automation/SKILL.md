---
name: bovinishell-ai-rag-and-automation
description: >-
  Complete AI root-cause diagnostics, low-memory off-heap Local Hybrid RAG knowledge base, and multi-host Playbook
  automation architecture for BoviniShell covering TerminalErrorInterceptor (12 SRE fault rules, 8s cooldown),
  AiDiagnosticService (Rules + Local RAG + JDK HttpClient OpenAI/DeepSeek/Ollama), HybridRagQueryEngine (SreBm25InvertedIndex
  + MmapQuantizedVectorStore SQ8 512-dim RRF fusion, runbooks/ vs rag/ sync boundary), and PlaybookExecutionEngine
  (bounded virtual threads, ${VAR} interpolation, DangerousCommandFilter, regex assertions).
  Use this skill whenever modifying, debugging, or extending terminal AI error interception, LLM diagnostics, local RAG
  indexing/search/runbooks, KnowledgeBaseSidePanel, or multi-host SRE playbooks
  (AI诊断、错误拦截、知识库、Local RAG、Runbook、BM25、向量检索、自动化剧本、Playbook).
---

# BoviniShell AI 三擎诊断、本地混合 RAG 与自动化剧本规范

BoviniShell 在零重型框架、`-Xmx512m` 桌面低内存护栏下，内建了 **终端故障实时感知与三擎诊断 (`ai/**`) + 堆外混合检索知识库 (`rag/**` & `ui/rag/**`) + 有界虚拟线程多主机剧本编排 (`playbook/**`)** 闭环。

查阅 12 类离线故障规则、SQ8 量化向量文件二进制头部格式、RRF 融合公式与剧本单步校验流，按需阅读：
- [AI 故障规则清单、堆外混合 RAG 二进制结构与剧本状态流手册](./references/ai-rag-and-playbook-internals.md)

---

## 1. 终端错误流实时感知与三擎根因诊断 (`ai/**`)

1. **流式异常拦截 (`TerminalErrorInterceptor`)**：
   - 先剥离 ANSI 控制转义序列，基于滑窗匹配 **12 类典型 SRE 故障**（`JAVA_OOM`、`PORT_IN_USE`、`PERMISSION_DENIED`、`COMMAND_NOT_FOUND` 等）并通过 `FixCommandGenerator` 动态提取端口号/进程名生成排查命令。
   - **分类防抖节流**：按故障分类实施 **`8,000ms`**（`DEFAULT_AI_DIAGNOSTIC_COOLDOWN_MS`）冷却期，防止海量刷屏报错轰炸 UI；命中后在终端浮层弹出 `TerminalAiDiagnosticBadge`。
2. **三擎协同诊断 (`AiDiagnosticService`)**：
   - **引擎 1（离线专家规则）**：0ms 确定性生成根因说明与快捷修复命令；
   - **引擎 2（本地私有 RAG）**：自动以 `category + title + matchedSnippet` 召回 Top-3 本地 Runbook 与脚本案例；
   - **引擎 3（在线 LLM）**：基于 JDK 21 `HttpClient`（HTTP/2 + 虚拟线程）请求兼容 OpenAI / DeepSeek / Ollama 的 `/chat/completions` 接口；**外发终端上下文前必须经过 `McpSecretRedactor` 脱敏**。

---

## 2. 低内存堆外混合检索知识库 (`rag/**` + `ui/rag/**`)

### 2.1 RRF 词法 + 量化语义混合架构 (`HybridRagQueryEngine`)
- **双路融合**：使用倒数排序融合 **Reciprocal Rank Fusion (`RRF_K = 60.0`)** 合并 `SreBm25InvertedIndex`（精确命令/报错码词法命中）与 `MmapQuantizedVectorStore`（语义相似召回，默认 Top-K `5`），叠加主机标签亲和度加权。
- **双模 Embedding (`rag/embedding/**`)**：配置了远端 Embedding API 时走 `HttpApiEmbeddingProvider`，离线或未配置时无缝回退至确定性 `OfflineFeatureHashEmbeddingProvider`（`512` 维）；单测通过 `setEmbeddingProviderForTesting(...)` 注入确定性向量。

### 2.2 堆外 SQ8 标量量化存储与反映射红线 (`MmapQuantizedVectorStore`)
- 面向 `-Xmx512m` 护栏设计：每条 `512` 维浮点向量经 SQ8 压缩为 **`12B Header (activeFlag + min + scale) + 512B int8 = 524B`**（文件头 16B，魔数 `"BVRG"` `0x42565247`），全量驻留 OS 页缓存 `MappedByteBuffer`，JVM OldGen 堆占用趋近于零。
- **确定性释放红线**：索引文件两倍扩容（`ensureCapacityUnderWriteLock`）重新 `channel.map` 前，以及 `HybridRagQueryEngine.close()`（由 `AppContext.shutdown()` 自动触发）时，**必须调用 `DirectBufferCleaner.clean(mappedBuffer)`**，杜绝 Windows 下 `@TempDir` 或重建索引时文件句柄锁死。

### 2.3 源文档与派生缓存的云同步边界铁律
- **`APP_DATA_DIR/runbooks/*.md`（源文档，纳入云同步）**：单篇上限 `512 KB`，经 `MarkdownRunbookChunker` 按标题层级切片（首次启动由 `DefaultRunbookSeeder` 播种）；UI 侧 `KnowledgeBaseSidePanel` 提取代码块并通过 `CommandPlaceholderResolver` 解析 `<placeholder>` 安全填入终端草稿。
- **`APP_DATA_DIR/rag/`（本机派生索引，严禁同步）**：存放堆外向量与索引缓存，必须保留在 `GitEnvironmentService.ensureGitIgnore` 排除列表中，异机拉取 `runbooks/` 后在本机自动增量重建。

---

## 3. 多主机自动化运维剧本引擎 (`playbook/**`)

1. **有界虚拟线程舱壁 (`PlaybookExecutionEngine`)**：
   - 使用 `AppExecutors.newBoundedVirtualExecutor("bovini-vt-playbook", 8)`（`DEFAULT_PLAYBOOK_MAX_CONCURRENCY = 8`，单步默认超时 `30s`），防止大规模主机并发打满远端 SSH 连接数。
2. **安全护栏与单步断言闭环**：
   - 执行前解析 `${VAR}` 动态占位符，并**强制通过 `DangerousCommandFilter` 校验**（命中高危指令直接阻断并回调 `onPlaybookAbort`）；
   - 支持单步前置探测命令（Pre-check）、执行输出正则断言校验（Regex Assertion）、步骤级 `ignoreFailure`、剧本级失败策略（`ABORT` / `CONTINUE`，可在设置中心「编辑器与脚本」配置）以及运行期主动取消（`activeCancellations`）。

---

## 4. 验证命令

```bash
# 运行终端错误拦截与 AI 诊断、混合 RAG 引擎与同步边界、Runbook 占位符解析及 Playbook 编排安全单测
./mvnw test -Dtest=TerminalErrorInterceptorAndAiServiceTest,HybridRagEngineAndSyncBoundaryTest,SreRunbooksAndPlaceholderDraftTest,KnowledgeBaseSidePanelLayoutTest,PlaybookEngineAndRepositoryTest,PlaybookExecutionSafetyAndRoutingTest
```
