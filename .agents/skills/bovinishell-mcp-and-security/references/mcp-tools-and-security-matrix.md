# MCP 12 大内置工具目录、四级审批矩阵与抗绕过防线手册

本文档补充 `SKILL.md`，列出 `AppModule` 注册的全部 MCP 能力清单、四级策略在不同风险/环境下的精确行为矩阵与单测注入接口。

---

## 1. 内置 MCP 能力全量注册表

### 1.1 12 个内置 Tool (`McpToolHandler`)

| 工具名 (`TOOL_NAME`) | 实现类 | 风险属性 | 核心职责 |
| :--- | :--- | :--- | :--- |
| `bovini_list_sessions` | `SessionListTool` | 只读 | 列出当前已打开的终端标签页及可选的已保存会话列表 |
| `bovini_open_session` | `SessionConnectTool` | 会话建连 | 按会话名或主机地址在 GUI 中打开并连接 SSH / 本地会话标签 |
| `bovini_ssh_exec` | `SshBackgroundExecTool` | **网关动态分级** | 通过后台 SSH `exec` 通道执行非交互命令并返回脱敏截断后的 `stdout`/`stderr` |
| `bovini_terminal_send` | `TerminalSendCommandTool` | **网关动态分级** | 向可见交互式 PTY 终端发送命令（支持 `pressEnter=false` 仅填入草稿） |
| `bovini_terminal_read` | `TerminalReadScreenTool` | 只读（强制脱敏） | 在 `buffer.lock()/unlock()` 保护下读取终端可见屏幕与回滚缓冲近期行 |
| `bovini_get_metrics` | `ServerMetricsTool` | 只读 | 采集活跃 SSH 主机的 OS、负载、CPU/内存/Swap 及磁盘挂载点实时指标 |
| `bovini_sftp_operation` | `SftpFileTool` | `list`/`read` 只读（禁敏）；`write`/`mkdir` 需审批 | 在活跃 SSH 会话上执行目录列表、文本读取（脱敏）、文本写入与建目录 |
| `bovini_open_remote_editor` | `OpenRemoteEditorTool` | GUI 辅助 | 在内置 `SftpFileEditorPanel` 标签页打开远程配置文件供人工审阅编辑 |
| `bovini_git_status` | `GitStatusTool` | 只读 | 查询工作区或指定本地 Git 仓库分支、脏状态与暂存变更清单 |
| `bovini_git_diff` | `GitDiffTool` | 只读（脱敏） | 获取工作区或指定提交的 Unified Diff |
| `bovini_rag_search` | `RagSearchTool` | 只读 | 调用本地混合 RAG（BM25 + 堆外量化向量）检索私有运维 Runbook 与脚本 |
| `bovini_rag_save_runbook` | `RagSaveRunbookTool` | 本地知识库写 | 新增/更新 `APP_DATA_DIR/runbooks/*.md` 并即时刷新混合 RAG 索引 |

### 1.2 内置 Resource 与 Prompt
- **Resource (`McpResourceProvider`)**：`BoviniWorkspaceResourceProvider`（暴露当前工作区会话拓扑与环境快照）
- **Prompts (`McpPromptProvider`)**：
  1. `ServerDiagnosePromptProvider`（服务器健康巡检与瓶颈诊断结构化提示词）
  2. `TerminalErrorExplainPromptProvider`（终端报错上下文根因分析提示词）

---

## 2. 四级安全策略 × 命令风险决策矩阵

| 场景 / 操作类型 | `READ_ONLY` | `DRAFT_ONLY` | `GUARDED`（默认） | `AUTO_APPROVE` |
| :--- | :---: | :---: | :---: | :---: |
| 命中 `DangerousCommandFilter`（11 类毁灭指令） | **拒绝** | **拒绝** | **拒绝** | **拒绝** |
| 读取 `McpSensitivePathGuard` 高敏凭据文件 | **拒绝** | **拒绝** | 人工弹窗审批 | 人工弹窗审批 |
| 纯只读探测命令（`ls`/`ps`/`df`/`git status` 等） | 自动放行 | 自动放行 | 自动放行 | 自动放行 |
| 常规状态修改命令（普通测试机） | **拒绝** | **仅填终端草稿** (`DRAFT_ONLY`) | 人工弹窗审批（支持租约） | 自动放行 |
| 状态修改命令（命中 `PROD_PATTERN` 生产机） | **拒绝** | **仅填终端草稿** | 人工弹窗审批（醒目生产警告） | **强制降级人工弹窗审批** |
| 写入 `/etc/sudoers`、`~/.ssh/` 等敏感系统路径 | **拒绝** | 人工弹窗审批 | 人工弹窗审批（含 Diff） | **强制降级人工弹窗审批** |

---

## 3. 单元测试无头可测性钩子

测试 `McpSecurityGateway` 与 `EmbeddedMcpHttpServer` 时：
- 通过 `gateway.setCustomApprovalCallback((session, tool, detail) -> McpApprovalDecision.ALLOW / REJECT / DRAFT_ONLY)` 模拟人工审批决策，避免弹出 `McpApprovalDialog`；
- `EmbeddedMcpHttpServer` 单测务必绑定随机空闲端口（或独立测试端口）并在 `@AfterEach` 停止服务，防止占用默认 `1997` 端口。
