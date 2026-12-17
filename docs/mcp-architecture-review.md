# BoviniShell MCP 架构深度评审、优化方案与演进蓝图

> **评审基线**：`BoviniShell` 当前 `mcp/**` + `pipeline/**` 实现（Java 21 / JDK `HttpServer` / Guice 7.0 / Apache MINA SSHD / JediTerm）  
> **对标参考**：Motty MCP 实现架构（`mcp-architecture.md`）  
> **评审视角**：高级开发架构师——聚焦**安全边界、协议完备性、并发与资源有界性、单门禁解耦、多宿主扩展与运维差异化能力**。

## 确认的架构决策（ADR）

| 决策项 | 确认结论 | 影响范围 |
| :--- | :--- | :--- |
| **推进策略** | 按 Phase 1 → Phase 2 → Phase 3 → Phase 4 逐步推进，每阶段全量单测门禁验证 | 全阶段交付节奏 |
| **URL Query `?token=`** | **不保留，直接废弃**；`buildClientConfigJson` 仅生成纯 `Authorization: Bearer` 配置，服务端仅接受 Bearer 头鉴权 | `EmbeddedMcpHttpServer`、`McpSettingsPanel`、鉴权单测 |
| **Stdio 桥接模式** | **暂不需要 `--mcp-bridge` 桥接模式**，专注 GUI 内嵌 HTTP/SSE、协议现代化与高阶运维工具（无头 `--mcp-serve` 作为后续可选 Phase 4） | 裁剪 Phase 4 范围 |
| **文档归档** | 纳入项目仓库 `docs/mcp-architecture-review.md`，随各阶段演进持续同步状态 | `docs/` |

---

## 1. 执行摘要与双架构全景对比

BoviniShell 的嵌入式 MCP 服务已经具备非常扎实的企业级堡垒机雏形，尤其在 **GUI 人机协同审批（Unified Diff / 草稿模式 / 写前备份 / 会话租约 / 生产识别 / 限流熔断）**、**完整的 MCP 三原语（Tools + Resources + Prompts）** 以及 **本地混合 RAG + 双向可跳转 SRE 审计日志** 方面，已显著超越常规终端 MCP 实现。

对照“**协议层薄、门禁层厚、宿主层各司其职、全链路 Fail-Closed 与有界资源**”的工业级工程范式，结合源码逐行审计，我们在 **安全防护缺口、单门禁收口、Streamable HTTP 协议合规性、异步超时取消泄漏、长输出/后台作业能力与生态工具扩展** 六个维度梳理出 **16 项核心优化点** 与 **8 项高价值新增功能**（已根据 ADR 裁剪 `--mcp-bridge`）。

### 1.1 核心架构维度对比矩阵

| 架构维度 | BoviniShell 现状 | Motty 参考实现 | 差距评估与演进方向 |
| :--- | :--- | :--- | :--- |
| **宿主与传输形态** | GUI 进程内 `EmbeddedMcpHttpServer`（`POST /mcp` + 经典 `GET /sse` + `POST /message`） | 窗口 `AIHub` (HTTP) + `mcp-bridge` + `mcp-serve` (无头 stdio) + 临时请求级 Server | 暂不做桥接模式；优先做深做强内嵌 HTTP/SSE 引擎，后续可选补齐 `--mcp-serve` |
| **MCP 协议版本** | 写死 `2024-11-05`，`initialize` 盲目回显客户端版本，未校验 `MCP-Protocol-Version` 头 | 显式协商 `2025-06-18` / `2025-03-26` / `2024-11-05`，非法版本返回 HTTP 400 | **优化 (Phase 2)**：升级多版本协商与协议头校验，补齐 `ToolAnnotations` |
| **HTTP 会话与隔离** | 未签发 `Mcp-Session-Id`，仅读取作日志标签；`DELETE /mcp` 触发全局 `turnSealed` | `initialize` 签发随机 `Mcp-Session-Id`，128 上限 LRU（无空闲超时），404+`-32001`，按 owner 隔离输出与作业 | **优化 (Phase 2)**：建立有界 LRU 会话表与按会话归属隔离 |
| **网络与鉴权防线** | 仅绑 `127.0.0.1`；但 `Origin: null` 被放行、`Host` 缺失未拒绝且 IPv6 切片有 Bug、Query `?token=` 暴露、`MessageDigest.isEqual` 未等长哈希 | 严格 loopback `Host`/`Origin`（先于鉴权、零 CORS）、SHA-256 后常量时间比对 | **优化 (Phase 1)**：立即修复 4 处边界缺陷并彻底废弃 `?token=` |
| **安全门禁架构** | 分散在 13 个 `McpToolHandler` 自行调用 `McpSecurityGateway`；部分工具与 `ResourceProvider` 存在漏检 | 严格**单门禁**（`gate.Gate.Run`），后端不接触协议，统一走 Lookup → Mode → Refresh → Decode → Risk → Policy → Backend | **优化 (Phase 1)**：重构为 `McpExecutionGate` 单一执行总闸 + `AtomicToolCatalog` |
| **风险模型与策略** | 2 级分类（`READ_ONLY`/`MUTATING`）+ 11 类黑名单；4 级策略 + 5 维生产识别 + 租约 + 限流熔断 | 4 级风险（`Low`/`Medium`/`High`/`Critical`）+ 多工具**固定风险下限** + 超长/解析失败兜底 `High` + 策略降级即时取消在途调用与作业 | **优化 (Phase 2)**：升级 4 级风险 + 固定下限 + 降级强杀 |
| **输出截断与续读** | 超过 `maxOutputChars`（16KB）直接永久丢弃，AI 无法获取后半段 | `OutputStore`（单条 4 MiB / 总量 16 MiB / TTL 10m）+ `tool_output_read` 按 owner 分页读取 | **新增 (Phase 3)**：引入有界 `McpOutputStore` + `bovini_output_read` |
| **长耗时与后台作业** | 仅同步 `bovini_ssh_exec`，超时后远端 `ChannelExec` 仍泄漏运行至 300s，无 `exitCode`，无进度流 | `terminal_start/poll/stop` 后台作业 + `notifications/progress` 最新值合并 SSE 流 + `ctx` 取消传播 | **优化+新增 (Phase 2/3)**：修复通道强杀与 `exitCode`，新增后台作业与进度流 |
| **MCP 能力生态** | 13 个 Tools + 5 个 Resources + 2 个 Prompts + 本地混合 RAG + Git + QuickPing + 双模 Client | 终端 + SFTP + 桌面截图 + 多机 `exec_many` + rz/sz + Notes/Hosts（无 Resources/Prompts） | **优势巩固 + 新增**：发挥 Playbook/RAG/多协议优势，补齐 `exec_many`、`sftp patch/delete`、Resource Templates、桌面截图 |

### 1.2 目标架构演进蓝图

```mermaid
flowchart TD
    subgraph Clients["外部与本地调用方"]
        C1["Claude Code / Cursor / Antigravity (Streamable HTTP)"]
        C2["经典 HTTP+SSE MCP 客户端"]
        C3["CI/CD 无头自动化 Agent (Phase 4 可选)"]
    end

    subgraph Transports["传输层 (无业务状态)"]
        T1["EmbeddedMcpHttpServer (127.0.0.1:1997 /mcp & /sse, 纯Bearer)"]
        T3["McpStdioServer (--mcp-serve, Phase 4 可选)"]
    end

    subgraph Protocol["协议与目录层"]
        P1["McpSessionRegistry (128 LRU + Owner隔离)"]
        P2["McpJsonRpcDispatcher (Batch + 2025协议协商 + Cancel + Progress)"]
        P3["AtomicToolCatalog (不可变快照 + isEnabled强制拦截)"]
    end

    subgraph Gate["单门禁安全执行核 (McpExecutionGate)"]
        G1["1. 工具白名单与启用校验"]
        G2["2. 严格 Schema 参数解码与注入校验"]
        G3["3. 4级风险评估 + 工具固定下限 + 生产识别"]
        G4["4. 策略仲裁 / 租约 / 限流熔断 / 审批路由"]
        G5["5. 受管虚拟线程执行 (超时强杀 + 断连取消 + Panic隔离)"]
        G6["6. 统一脱敏 + OutputStore分页保留 + 双向审计"]
        G1 --> G2 --> G3 --> G4 --> G5 --> G6
    end

    subgraph Backends["宿主执行后端"]
        B1["GuiSessionBackend (MainWindow / PTY / SFTP / VNC / RAG / Playbook)"]
        B2["McpJobManager & McpOutputStore (有界后台作业与输出缓存)"]
        B3["HeadlessAgentBackend (独立SSHD池 / Host范围锁, Phase 4)"]
    end

    C1 --> T1
    C2 --> T1
    C3 --> T3
    T1 --> P1 --> P2
    T3 --> P2
    P2 --> P3 --> G1
    G6 --> B1
    G6 --> B2
    G6 --> B3
```

---

## 2. 现有架构深度审计：16 项核心优化点

### 2.1 安全边界与高危缺陷修补（Phase 1 / P0）

#### 优化 1：封堵 `Origin: null` 绕过、缺失 `Host` 与 IPv6 切片缺陷
- **源码定位**：`src/main/java/com/jgl/bovinishell/mcp/server/EmbeddedMcpHttpServer.java`
- **现状问题**：
  1. `isAllowedOrigin` 显式允许 `"null".equals(origin)`，恶意网页可通过 `<iframe sandbox>` 或 `data:` URL 绕过校验；
  2. `verifyAuthReason` 仅在 `host != null` 时校验，缺失 `Host` 头会直接放行；
  3. `host.split(":")[0]` 会把合法的 IPv6 回环 `Host: [::1]:1997` 误切成 `[` 导致误拒；
  4. `applyCorsHeaders` 在鉴权之前放行预检头且未校验 `OPTIONS` 下的非法 `Host`。
- **优化方案**：
  - 移除 `"null"` 放行，仅使用 `URI` 严格解析 loopback Origin（`localhost` / `127.0.0.1` / `::1`）；
  - **缺失 `Host` 头直接 Fail-Closed 拒绝**；正确解析带端口的 IPv6 `[::1]:1997`；
  - 优先执行 `Host → Origin → Bearer` 检查（最廉价拒绝优先）。

#### 优化 2：彻底废弃 URL Query `?token=` & 升级 SHA-256 等长常量时间比对
- **源码定位**：`EmbeddedMcpHttpServer.java`、`McpConfig.java`
- **现状问题**：
  1. `buildClientConfigJson` 将明文 token 拼进 URL `?token=`，且服务端鉴权接受 `?token=`；
  2. `MessageDigest.isEqual(expectedBytes, bearerBytes)` 在长度不等时短路返回，存在长度侧信道；
  3. `generateRandomToken()` 目前仅 16 字节熵（128-bit）。
- **优化方案**：
  - **直接废弃 `?token=` 鉴权**：服务端仅接受 `Authorization: Bearer <token>`，`buildClientConfigJson` 输出纯净 `http://127.0.0.1:<port>/mcp`，SSE `endpoint` 事件仅返回 `/message?sessionId=<id>`；
  - 鉴权比对前对双方均计算 `SHA-256`（固定 32 字节），再调用 `MessageDigest.isEqual`；
  - 新生成 Token 升级为 32 字节（256-bit）`Base64.getUrlEncoder().withoutPadding()`，鉴权侧校验最小令牌长度并兼容旧持久化 32 字符十六进制令牌。

#### 优化 3：修复 `GitDiffTool` 参数注入与任意目录越界探测风险
- **源码定位**：`src/main/java/com/jgl/bovinishell/mcp/tools/GitDiffTool.java`、`GitStatusTool.java`
- **现状问题**：
  1. `GitDiffTool` 直接将 `revision` 追加到 `git diff` 参数列表，传入 `--output=/tmp/x` 或 `--ext-diff` 可导致任意文件覆写或外部命令执行；
  2. `filePath` 若含异常路径或未严格放在 `--` 之后存在参数歧义。
- **优化方案**：
  - 严格校验 `revision` 禁止以 `-` 开头且仅允许合法 Git Ref 字符集 `^[A-Za-z0-9._/~^@{}]+(?:[A-Za-z0-9._/~^@{}:-]*)$`；
  - `git diff` 命令显式附带 `--no-ext-diff --no-textconv` 防外部驱动执行。

#### 优化 4：修复 `resources/read` 脱敏盲区与审计日志敏感入参防泄露
- **源码定位**：`src/main/java/com/jgl/bovinishell/mcp/resources/BoviniWorkspaceResourceProvider.java`、`McpJsonRpcDispatcher.java`、`McpOperationFileLogger.java`
- **现状问题**：
  1. `bovini://terminal/current/screen`、`bovini://library/scripts`、`bovini://library/commands` 直接返回原文，绕过了 `McpSecretRedactor` 与输出截断；
  2. `McpOperationFileLogger` 记录 `rawInput` / `fullOutput` 时未对正文中的私钥/AK/密码做脱敏。
- **优化方案**：
  - 在 `McpExecutionGate` / `McpJsonRpcDispatcher` 对所有 `resources/read` 返回文本统一执行 `McpSecurityGateway.truncateOutput`（含 `McpSecretRedactor`）；
  - `McpOperationFileLogger` 在写盘前对 `rawInput` / `fullOutput` 统一通过 `McpSecretRedactor.redact(...)` 脱敏（保留日志结构可读性，杜绝明文密钥落盘）。

#### 优化 5：重构为严格单门禁（`McpExecutionGate`）+ `AtomicToolCatalog`
- **源码定位**：`McpJsonRpcDispatcher.java`、`McpCapabilityRegistry.java`、`McpToolHandler.java`、`SessionConnectTool.java`、`OpenRemoteEditorTool.java`、`TerminalSendCommandTool.java`
- **现状问题**：
  1. `McpCapabilityRegistry.getTool()` 与 `McpJsonRpcDispatcher.handleToolsCall()` 未检查 `handler.isEnabled()`；
  2. 未知或已禁用的工具返回 `-32601` 而非 MCP 规范推荐的 `-32602`；
  3. 各工具自行调用 `McpSecurityGateway`，导致 `SessionConnectTool`、`OpenRemoteEditorTool` 在 `READ_ONLY` 模式下未被门禁拦截，`TerminalSendCommandTool` 缺少裸 PTY 交互风险下限。
- **优化方案**：
  - 新增 `McpToolKind` 枚举（`READ`、`EXEC`、`PTY_INPUT`、`FILE_WRITE`、`SESSION_MUTATE`、`LOCAL_WRITE`）并作为 `McpToolHandler.getToolKind()` 默认元信息；
  - `McpCapabilityRegistry` 提供不可变 `ToolCatalogSnapshot`（`List<McpToolSchema>` + `Map<String, McpToolHandler> allowedHandlers`），确保 `tools/list` 与 `tools/call` 视图一致；
  - 新增统一入口 **`McpExecutionGate`**（`@Singleton`）：
    1. 校验工具存在且处于启用白名单（否则抛协议错误 `-32602`）；
    2. 统一前置策略校验（`READ_ONLY` 下拒绝 `SESSION_MUTATE` / `FILE_WRITE` / `LOCAL_WRITE` 等非只读工具；为 `TerminalSendCommandTool` 的裸 PTY 输入注入固定风险下限保护）；
    3. 统一捕获非预期 `Throwable` 隔离故障并记录兜底审计；
    4. 统一接管 `resources/read` 的凭据脱敏与安全截断。

---

### 2.2 协议合规性与传输层演进（Phase 2 / P1）

#### 优化 6：支持 MCP `2025-06-18` / `2025-03-26` / `2024-11-05` 协议协商与 `ToolAnnotations`
- 支持版本集合协商与 `MCP-Protocol-Version` HTTP 头校验（未知版本返 HTTP 400）；
- `McpToolSchema` 新增 `McpToolAnnotations`（`readOnlyHint`、`destructiveHint`、`idempotentHint`、`openWorldHint`）；
- `McpToolCallResult` 扩展 `structuredContent` 与多模态 `image` 内容块。

#### 优化 7：构建有界 `Mcp-Session-Id` 会话模型与隔离域
- 引入 `McpSessionRegistry`：`initialize` 签发 24 字节随机 `Mcp-Session-Id`；上限 128 条 LRU 淘汰（不设空闲超时）；未知会话返 HTTP 404 + `-32001`；
- 将 `turnSealed`、截断输出缓存（`McpOutputStore`）、后台作业与在途取消句柄全部按 `Mcp-Session-Id` 隔离；
- 为经典 `/sse` 连接表设置容量上限（64）。

#### 优化 8：JSON-RPC 2.0 批处理（Batch）与严格帧校验
- 支持 1..16 条批处理请求，全通知批返 HTTP 202；
- 校验 `id` 类型（字符串/数字）、`Content-Type: application/json`，静默忽略客户端 response 消息。

#### 优化 9：落地 `notifications/cancelled` 与 `notifications/progress` SSE 进度流
- 维护在途调用取消注册表，收到 `notifications/cancelled` 立即触发 `CancellationToken`（中断 SSH 通道 / 关闭审批弹窗）；
- 支持 `POST /mcp` 在 `Accept: text/event-stream` 且带 `_meta.progressToken` 时返回“单槽最新值合并”SSE 进度流。

---

### 2.3 执行可靠性、并发控制与用户体验（Phase 2 / P1）

#### 优化 10：根治 `SshBackgroundExecTool` 超时通道泄漏与退出码丢失
- 在 `SshService` 扩展 `executeRemoteCommandCancellable(command, timeoutSeconds, cancellationToken)`：超时或取消立即 `channel.close(true)`，分别采集有界 `stdout`/`stderr` 与真实 `exitCode`；
- `bovini_ssh_exec` 返回结构化 `{exitCode, stdout, stderr, durationMs, truncated, outputId}`。

#### 优化 11：策略降级即时生效（自动清租约 + 强杀在途高权调用与作业）
- `McpSecurityGateway` 直接订阅 `AppConfigChangedEvent`，策略降级或关闭服务时自动清租约、取消不满足新策略的在途调用与后台作业，并刷新工具目录快照。

#### 优化 12：优雅关停与在途孤儿任务观测
- 停机时先取消在途调用、预留短暂窗口写出明确停机错误响应，再 `httpServer.stop(1)`；
- 维护在途调用计数与超时未退出告警日志。

#### 优化 13：审批弹窗置顶提醒、取消自动关闭与高危二次确认
- 通过 `McpSessionBridge.getMainWindow()` 绑定真实父窗口并置顶提醒；
- 绑定 `CancellationToken`，客户端断连或取消时自动关闭弹窗；
- 生产/高敏破坏性写入增加 `CONFIRM` 输入防误点确认。

#### 优化 14：四级风险分级模型（`LOW` / `MEDIUM` / `HIGH` / `CRITICAL`）
- 超长命令（>8 KiB）、嵌套过深、词法解析失败或提权指令兜底 `HIGH`；
- `AUTO_APPROVE` 默认仅自动放行 `LOW + MEDIUM`，`HIGH` 仍要求人工审批。

#### 优化 15：多标签解析歧义防误判与工作区分组作用域锁定
- `McpSessionBridge.resolveTab` 命中多个同名/同 IP 标签时返回明确歧义错误及候选 `tabId` 列表；
- 支持按项目分组/会话白名单约束可触达目标。

#### 优化 16：`McpClientConnection` 健壮性加固
- 消费 Stdio 子进程 `stderr` 防 64KB 管道死锁；子进程退出时批量 `completeExceptionally` 清理 `pendingStdioRequests`；HTTP 模式透传 `Mcp-Session-Id`。

---

## 3. 高价值新增功能规划

### 3.1 攻克上下文截断与长耗时运维瓶颈（Phase 3）
1. **有界输出保留缓存与分页检索 (`McpOutputStore` + `bovini_output_read`)**：单条 4 MiB / 总量 16 MiB / TTL 10m，按 `Mcp-Session-Id` 隔离，支持 `offset` / `limit` / `tailLines` / `grep` 服务端过滤。
2. **异步后台作业管理器 (`bovini_job_start` / `bovini_job_poll` / `bovini_job_stop`)**：支持长耗时构建与 `tail -f` / `kubectl logs -f` 流式作业，单会话上限 8 个，策略降级或会话关闭时自动终止。

### 3.2 释放 BoviniShell 平台底座优势的特色运维工具（Phase 3 & Phase 4）
3. **多机批量执行与 Playbook 自动化剧本 (`bovini_ssh_exec_many`、`bovini_playbook_list`、`bovini_playbook_run`)**：复用 `PlaybookExecutionEngine`，`exec_many` 固定风险下限 `MEDIUM` 且一次聚合弹窗审批。
4. **SFTP 工具全生命周期升级**：为 `bovini_sftp_operation` 增加 `patch`（局部替换 + 精简 Diff + 自动备份）、`stat`、`rename`、`delete`（固定下限 `HIGH`）以及受白名单目录约束的 `upload` / `download`（配 SSE 进度流）。
5. **MCP Resource Templates 落地**：实现 `resources/templates/list`（`bovini://sessions/{tabId}/screen`、`bovini://sessions/{tabId}/metrics`、`bovini://runbooks/{name}`、`bovini://audit/recent`）。
6. **客户端一键配置与诊断自检增强**：纯净 Bearer 配置模板 + 进程内连通性自检面板。
7. **多协议扩展工具（Phase 4）**：SSH 端口转发管理（`bovini_tunnel_*`）、VNC/RDP 桌面视觉截图（`bovini_desktop_screenshot`，返回 MCP `image` base64 块）、结构化终端按键与等待（`bovini_terminal_send_keys` / `bovini_terminal_wait`）。
8. **无头独立 MCP 服务与外部 Client 托管（Phase 4 可选）**：`--mcp-serve` 无头模式（Fail-Closed 审计强依赖 + 独立 SSHD 池）与第三方外部 MCP Server 聚合管理。

---

## 4. 分阶段实施路线图与当前进度

| 阶段 | 状态 | 核心交付物 |
| :--- | :---: | :--- |
| **Phase 1：安全止血与单门禁收口（P0）** | ✅ **已完成** | ① `Origin: null` / 缺失 `Host` / IPv6 修复<br>② 彻底废弃 `?token=` + SHA-256 常量时间比对 + 256-bit Token<br>③ `GitDiffTool` 参数注入修复<br>④ `ResourceProvider` 脱敏盲区与日志脱敏修复<br>⑤ `McpExecutionGate` 单门禁 + `AtomicToolCatalog` + `isEnabled()` 强校验 + 统一 `-32602` |
| **Phase 2：协议现代化与执行可靠性（P1）** | ✅ **已完成** | 2025 协议协商、`ToolAnnotations`、`McpSessionRegistry` (128 LRU)、Batch 请求、`SshBackgroundExecTool` 超时强杀与 `exitCode`、`notifications/cancelled`、策略降级强杀、4 级风险模型、弹窗置顶与取消关闭 |
| **Phase 3：高阶运维工具与长任务体系（P1/P2）** | ✅ **已完成** | `McpOutputStore` + `bovini_output_read`、后台作业 `bovini_job_*`、SFTP `patch/stat/rename/delete`、`bovini_ssh_exec_many` + Playbook 工具 + 4 套 Resource Templates |
| **Phase 4：多协议生态扩展与客户端加固（P2/P3）** | ✅ **已完成** | SSH 隧道工具 (`bovini_tunnel_list`/`bovini_tunnel_manage`)、结构化控制按键/等待 (`bovini_terminal_send_keys`/`bovini_terminal_wait`)、多标签歧义防护 (`resolveTabStrict`)、`notifications/progress` 单槽合并 SSE 进度流与 `McpClientConnection` 加固 |

---

## 5. 架构不变量测试矩阵

所有阶段均须通过无头单测门禁（`-Dbovinishell.test.mode=true -Djava.awt.headless=true`）与 `ArchitectureComplianceTest`：

- **Phase 1 门禁**：拒绝 `Origin: null` / 缺失 `Host` / 非 loopback `Host` / URL `?token=`；放行 `[::1]:1997`；SHA-256 常量时间比对；`GitDiffTool` 拦截 `--output` / `--ext-diff`；`resources/read` 强制脱敏私钥/AK；`isEnabled()==false` 工具在 `tools/call` 返回 `-32602`；`READ_ONLY` 下单门禁阻断 `bovini_open_session` / `bovini_open_remote_editor` / `bovini_terminal_send`（裸 PTY 安全约束）。
- **Phase 2 门禁**：多版本协议协商、128 会话 LRU 淘汰与 404/`-32001`、Batch 请求、`bovini_ssh_exec` 超时立即关闭 `ChannelExec` 并返回真实 `exitCode`、策略降级即时清租约与取消在途调用、`notifications/cancelled` 生效。
- **Phase 3 门禁**：`OutputStore` 按 `Mcp-Session-Id` 越权隔离与容量淘汰、后台作业轮询与强停、SSE 进度流最新值合并、`sftp patch` 唯一匹配与备份。
