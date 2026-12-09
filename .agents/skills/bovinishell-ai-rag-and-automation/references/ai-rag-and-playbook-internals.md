# AI 故障规则清单、堆外混合 RAG 二进制结构与剧本状态流手册

本文档补充 `SKILL.md`，提供 `TerminalErrorInterceptor` 规则结构、`MmapQuantizedVectorStore` 二进制布局以及 `PlaybookExecutionEngine` 生命周期回调契约。

---

## 1. 终端实时故障拦截器 (`TerminalErrorInterceptor`) 设计要点

- **输入清洗**：先通过 `ANSI_PATTERN` 剥离 CSI/OSC 颜色与光标控制码，保证正则跨不同 Shell 主题（zsh/bash/oh-my-zsh）稳定命中。
- **典型内置规则族（12 类）**：涵盖 `JAVA_OOM`（Heap/Metaspace/Direct buffer/native thread）、`PORT_IN_USE`（动态提取被占端口号拼装 `lsof`/`ss` 命令）、`PERMISSION_DENIED`、`COMMAND_NOT_FOUND`（动态提取缺失命令名拼装 `which`/`brew`/`apt-cache`）、磁盘满 (`ENOSPC`)、连接拒绝/超时、Docker/K8s 容器崩溃 (`CrashLoopBackOff`/`OOMKilled`)、Git 冲突、SSL/证书过期、数据库连接异常、Nginx/Systemd 启动失败等。
- **并发与节流**：内部状态由 `ReentrantLock` 与 `ConcurrentHashMap<String, Long>` 记录各 `category` 上次触发时间戳，`now - lastTrigger < 8000ms` 内同类别静默抑制。

---

## 2. `MmapQuantizedVectorStore` 二进制文件格式 (`rag/*.vec`)

采用 `LITTLE_ENDIAN` 字节序，初始容量 `256` 槽位，按 2 倍动态扩容：

```text
+-----------------------------------------------------------------------+
| File Header (16 Bytes)                                                |
|   [0..3]   int32 MAGIC   = 0x42565247 ("BVRG")                        |
|   [4..7]   int32 VERSION = 1                                          |
|   [8..11]  int32 DIM     = 512 (AppConstants.DEFAULT_RAG_VECTOR_DIM)  |
|   [12..15] int32 SIZE    = 当前已写入有效向量条数                        |
+-----------------------------------------------------------------------+
| Slot 0 .. N-1 (每槽 12 + DIM = 524 Bytes)                             |
|   [0..3]   int32   activeFlag (1 = 有效, 0 = 已标记删除)                |
|   [4..7]   float32 minVal     (SQ8 反量化最小值基准)                    |
|   [8..11]  float32 scale      (SQ8 反量化步长因子)                      |
|   [12..523] int8[512]         (标量量化后的 512 维稠密向量分量)          |
+-----------------------------------------------------------------------+
```

- **检索知识源 (`RagSourceType`)**：同时索引 `runbooks/*.md` Markdown 章节切片、保存的运维命令 (`CommandRepository`) 与脚本，支持从 GUI（`KnowledgeBaseSidePanel` / `NewRunbookDialog`）与 MCP 工具（`bovini_rag_search` / `bovini_rag_save_runbook`）双向读写并实时热刷新索引。

---

## 3. `PlaybookExecutionEngine` 单步执行与回调状态流

每个 `Playbook` 持久化在 `APP_DATA_DIR/playbooks.json`（`JsonPlaybookRepository`），单次异步执行时序如下：

1. `onPlaybookStart(playbook, totalSteps)`
2. 对每个 `PlaybookStep` 循环：
   - 检查 `activeCancellations` → 若用户点击停止，触发 `onPlaybookAbort` 并立即退出；
   - `onStepStart(step, idx, total)`；
   - `${VAR}` 变量插值 → **`DangerousCommandFilter` 高危扫描**（违规立即 `onStepFail` + `onPlaybookAbort`）；
   - 可选前置条件命令 `preCheckCommand` 探测；
   - 调用注入的 `CommandRunner.run(interpolatedCmd, timeoutSec)`（生产态桥接 SSH/终端会话，单测可注入纯内存 Lambda `CommandRunner` 实现毫秒级无网络验证）；
   - 校验退出码 `exitCode == 0` 及可选输出正则断言 `expectedOutputRegex`；
   - 成功调 `onStepSuccess`；失败调 `onStepFail`，若 `!step.isIgnoreFailure()` 且策略为 `ABORT` 则调 `onPlaybookAbort` 终止后续步骤。
3. 全部走完调 `onPlaybookComplete(playbook, allPassed, totalDurationMs)`。
