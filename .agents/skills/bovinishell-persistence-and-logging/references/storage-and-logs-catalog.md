# BoviniShell 数据目录树、全量仓储明细与双轨日志格式手册

本文档补充 `SKILL.md`，提供 `APP_DATA_DIR` 完整磁盘结构、全部仓储迁移与缓存契约以及 Logback / MCP 操作日志的精确报文格式。

---

## 1. 运行时 `APP_DATA_DIR` 完整磁盘布局

```text
<APP_DATA_DIR>/   (macOS: ~/Library/Application Support/BoviniShell | Win/Linux: ~/.bovinishell)
├── .master.key                 # [机密/0600/.gitignore] 256-bit 本机随机主密钥，绝不进 Git
├── .gitignore                  # 由 GitEnvironmentService.ensureGitIgnore 自动维护的机密与运行态排除表
├── app_config.json             # [本机/.gitignore] 主题、语言、字体、壁纸、终端、MCP、云同步游标等全局偏好
├── sessions.json               # [同步/导入导出] SSH/Local/Container/Serial/VNC/RDP 会话树（敏感字段 ENC/ENC_SM4 加密）
├── key_management.json         # [同步/导入导出] SSH 私钥元数据与加密 Passphrase
├── project_management.json     # [同步/导入导出] 项目分类/文件夹名称列表
├── command_management.json     # [同步/导入导出] 分组脚本与常用运维命令（JsonScriptRepository 委托适配）
├── history.json                # [同步/导入导出] 底部命令栏历史（上限 500 条，兼容迁移旧版 command_history.json）
├── playbooks.json              # [同步] 多主机自动化运维剧本定义
├── notifications.json          # [本机/.gitignore] 全局通知历史（上限 200 条）
├── mcp.json                    # [本机] MCP 审计摘要卡片记录（上限 200 条，120s 轮次聚合）
├── active_sessions.json        # [本机/.gitignore] 重启/关闭时的活跃终端会话恢复快照
├── logs/                       # [本机/.gitignore]
│   ├── bovinishell.log         # Logback 活跃运行日志（INFO+，按天 + 10MB 滚动，保留 30 天 / 1GB）
│   ├── bovinishell-yyyy-MM-dd.i.log
│   └── mcp/
│       └── mcp-yyyy-MM-dd.log  # McpOperationFileLogger 按自然日切分的全量无截断操作审计日志
├── runbooks/                   # [同步] 用户私有 Markdown 运维 Runbook 知识库源文档
├── rag/                        # [派生缓存/.gitignore] 本地 RAG BM25 与 Mmap 量化向量索引
├── recordings/                 # [本机/.gitignore] 会话全景录像 (.cast)
├── scrollback-cache/           # [本机/.gitignore] 终端堆外 MmapScrollbackBuffer (.mmap，启动自动清理孤儿文件)
├── updates/                    # [本机/.gitignore] 自动更新下载缓存与替换脚本
├── sync-backups/               # [本机/.gitignore] 云同步拉取前自动创建的本地还原点 ZIP（最多保留 5 份）
└── synced-keys/                # [机密/.gitignore] 云同步解密落盘私钥目录（连同 *.pem / *.key 严禁跟踪）
```

---

## 2. 全部仓储实现、历史迁移与并发特性明细

| 仓储实现类 | 管理文件 | 缓存 / 锁模型 | 特殊迁移与联动行为 |
| :--- | :--- | :--- | :--- |
| `JsonConfigRepository` | `app_config.json` | `volatile AppConfig` + `ReentrantLock` | 自动将历史平铺 `terminalFontFamily` 等迁移至嵌套 `terminal` 对象；自动升级旧版 `LEGACY` 密文；替换默认占位 MCP Token (`bs_mcp_default_token_auto_replaced`)；Git 同步模式自动同步 `PasswordCrypto.configureSharedPassphrase` |
| `JsonSessionRepository` | `sessions.json` | `ReentrantLock` | 自动加解密会话密码与跳板机凭据 |
| `JsonKeyRepository` | `key_management.json` | `ReentrantLock` + 异步落盘 | 自动加解密私钥 Passphrase；`AppContext.shutdown()` 等待 5s 排空 |
| `JsonCommandRepository` | `command_management.json` | `ReentrantLock` | 默认分类 `AppConstants.DEFAULT_SCRIPT_CATEGORY` (`"默认分类"`) |
| `JsonScriptRepository` | 委托 `CommandRepository` | 无独立文件 | 历史接口适配器，按 `ScriptItem` ↔ `CommandCategory/CommandItem` 双向转换 |
| `JsonHistoryRepository` | `history.json` | 异步落盘 + 上限 `500` 条 | 兼容自动迁移历史 `command_history.json`；`AppContext.shutdown()` 等待 5s 排空 |
| `JsonProjectRepository` | `project_management.json` | 异步落盘 | 始终保障默认项目 `default` 存在；`AppContext.shutdown()` 等待 5s 排空 |
| `JsonNotificationRepository` | `notifications.json` | `CopyOnWriteArrayList` + 串行异步链 + 上限 `200` 条 | 构造时自动订阅 `NewNotificationEvent`（`BACKGROUND` 线程模式）实现全系统通知自动落盘；`shutdown(5s)` 排空 |
| `JsonMcpAuditRepository` | `mcp.json` | `ArrayList` + `ReentrantLock` + 上限 `200` 条 | 支持 `upsertByTurnId` 按 120s 轮次聚合多步工具调用 |
| `JsonPlaybookRepository` | `playbooks.json` | `ReentrantLock` | 持久化 `Playbook` 剧本与步骤编排 |

---

## 3. MCP 操作日志文件格式与锚定定位算法 (`McpOperationFileLogger`)

### 3.1 紧凑单行模式（高频降噪）
适用于 `HTTP_AUTH`、`HTTP_REQUEST`、`SERVER_START`、`SERVER_STOP`、`SSE_CONNECT`、`SSE_MESSAGE`、`NOTIFICATION` 与 `ping(OK)`：
```text
[2026-12-08 16:00:01.123] [INFO]  [HTTP_AUTH] [OK] [0ms] method=POST target=/mcp | client=127.0.0.1 | traceId=... | turnId=...
```

### 3.2 详细多行块模式（工具调用与异常）
- 条目头行固定从第 0 列开始（`isEntryHeaderLine` 校验 `[yyyy-MM-dd HH:mm:ss.SSS] [` 格式），正文区块严格 2 空格/4 空格缩进，确保命令输出永不与条目头冲突；
- 块间以 80 字符细分隔线 `────...`（`BLOCK_SEPARATOR`）分隔，向下兼容历史 `====...`（`LEGACY_ENTRY_SEPARATOR`）；
- 耗时 ≥ `3000ms` 自动附加 `[SLOW]` 标签；
- 自动拆包 JSON-RPC 内的 `command` 及 `content`/`markdown`/`diff`/`patch`/`script`/`body` 字段为可读多行文本。

### 3.3 `locateAuditEntry` 多级锚定降级顺序
1. **精确轮次/链路匹配（首选）**：收集 `turnId=<id>` 与所有子步骤 `traceId=<id>`，锁定首条匹配块头行到末条匹配块尾行，一次高亮整轮提问全部日志。
2. **时间戳 ±2s + 工具名匹配（历史降级）**：检索同时包含 `HH:mm:ss`（含 ±1s/±2s 容差）与 `target=<toolName>` 的行。
3. **工具名 + 摘要片段匹配**：逆序匹配 `target=<toolName>` 并在块内前 40 行验证 `summary` 片段。
4. **纯时间戳兜底**：逆序匹配最后一次出现目标时间戳的日志块。

---

## 4. `ConfigImportExportService` 5 类核心配置导入导出边界

仅涵盖 **跨机可迁移业务数据**（`ConfigFileType`）：
1. `COMMANDS` → `command_management.json`
2. `HISTORY` → `history.json`
3. `KEYS` → `key_management.json`
4. `PROJECTS` → `project_management.json`
5. `SESSIONS` → `sessions.json`

支持 `OVERWRITE`（全量覆盖）与 `MERGE`（按主键/名称增量去重合并）两种策略，ZIP 导入严格执行 Zip Slip 路径规范化与解压上限防护。
