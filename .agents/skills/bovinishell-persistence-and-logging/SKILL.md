---
name: bovinishell-persistence-and-logging
description: >-
  Complete local JSON persistence, src/main/resources/json template sync, APP_DATA_DIR directory layout,
  atomic JsonFileDataStorageService, Guice JSON repositories, PasswordCrypto (.master.key / AES-256-GCM / SM4-128-GCM),
  Logback runtime logs (LogDirPropertyDefiner), and MCP daily operation audit logs (McpOperationFileLogger + mcp.json)
  specification for BoviniShell.
  Use this skill whenever adding or modifying persisted JSON configs/repositories, editing src/main/resources/json/*,
  debugging data directory or test sandbox isolation, configuring Logback or MCP operation audit logging, handling
  encrypted credentials at rest, or updating import/export and .gitignore rules (持久化、JSON配置、src/main/resources/json、
  原子落盘、操作日志、运行日志、MCP审计日志、Logback、PasswordCrypto、.master.key、数据目录).
---

# BoviniShell 持久化配置、JSON 模板与操作日志规范

BoviniShell 采用 **本地磁盘原子 JSON 存储（Gson）+ 领域仓储分层（10 个 Repository）+ 静态凭据动态加密（`.master.key` / PBKDF2）+ 双轨日志引擎（Logback 运行日志 & MCP 全量按天操作审计日志）** 架构，全面实现跨平台零数据库依赖、断电不损文件与测试沙箱绝对隔离。

查看完整 `APP_DATA_DIR` 目录树、全部 10 个仓储迁移细节、`.gitignore` 排除清单与 MCP 日志报文格式，按需阅读：
- [数据目录树、全量仓储明细与双轨日志格式手册](./references/storage-and-logs-catalog.md)

---

## 1. 数据根目录 (`APP_DATA_DIR`) 与三态隔离机制

应用运行期数据根目录由 `AppConstants.APP_DATA_DIR` 按操作系统决定：
- **macOS**：`~/Library/Application Support/BoviniShell`
- **Windows / Linux**：`~/.bovinishell`

系统在三种运行环境下执行严格分流：

| 运行环境 | JSON 持久化落点 | 日志落点 (`bovinishell.log` / `mcp-*.log`) | 隔离规则 |
| :--- | :--- | :--- | :--- |
| **真机生产态（打包运行）** | `APP_DATA_DIR/*.json`（首次缺失从 Classpath `/json/*.json` 释放模板） | `APP_DATA_DIR/logs/` 与 `APP_DATA_DIR/logs/mcp/` | 绝不依赖源码路径 |
| **IDE 源码开发态（Dev Dual-Sync）** | `APP_DATA_DIR/*.json` **并双轨回写** `src/main/resources/json/*.json` 与 `target/classes/json/*.json` | `APP_DATA_DIR/logs/` 与 `APP_DATA_DIR/logs/mcp/` | 仅 7 个含模板仓储开启；提交 Git 前必须核查脱敏，严禁将真实服务器凭据/通知垃圾提交进 `src/main/resources/json/` |
| **单元测试沙箱态** (`isUnitTestEnvironment()`) | 自动重定向至 `${java.io.tmpdir}/bovinishell-test-appdata`（或单测通过 Guice `@Named("app.data.dir")` 绑定 `@TempDir`） | 自动重定向至 `target/logs/` 与 `target/logs/mcp/` | **严禁污染真机 `APP_DATA_DIR` 与 `src/main/resources/json/`**；专项双同步测试须调用 `setDevFileForTesting(File)` |

---

## 2. `src/main/resources/json/` 模板与核心持久化文件总览

| 文件名 | 模板位于 `src/main/resources/json/` | 归属仓储 / 管理类 | 写入方式 & 上限 | 敏感加密 | 导入导出 (`ConfigFileType`) / 云同步 |
| :--- | :---: | :--- | :--- | :---: | :--- |
| `app_config.json` | 是 (`/json/app_config.json`) | `JsonConfigRepository` | 同步，内存 `volatile` 缓存 | 是（本机密钥） | 仅本机（`.gitignore` 排除） |
| `sessions.json` | 是 (`/json/sessions.json`) | `JsonSessionRepository` | 同步 | 是（密码/代理） | 是 (`SESSIONS`) / 同步 |
| `key_management.json` | 是 (`/json/key_management.json`) | `JsonKeyRepository` | 异步追踪 | 是（Passphrase） | 是 (`KEYS`) / 同步 |
| `project_management.json` | 是 (`/json/project_management.json`) | `JsonProjectRepository` | 异步追踪 | 否 | 是 (`PROJECTS`) / 同步 |
| `command_management.json` | 是 (`/json/command_management.json`) | `JsonCommandRepository`（`JsonScriptRepository` 委托） | 同步 | 否 | 是 (`COMMANDS`) / 同步 |
| `history.json` | 是 (`/json/history.json`) | `JsonHistoryRepository` | 异步追踪，上限 `500` 条 | 否 | 是 (`HISTORY`) / 同步 |
| `notifications.json` | 是 (`/json/notifications.json`) | `JsonNotificationRepository`（订阅 `NewNotificationEvent`） | 异步追踪，上限 `200` 条 | 否 | 仅本机（`.gitignore` 排除） |
| `mcp.json` | 否（纯运行期） | `JsonMcpAuditRepository` | 同步，上限 `200` 条（`120s` 轮次聚合） | 脱敏 | 仅本机 |
| `playbooks.json` | 否（纯运行期） | `JsonPlaybookRepository` | 同步 | 否 | 支持云同步 |
| `active_sessions.json` | 否（纯运行期） | `TerminalSessionManager` | 退出/重启快照 | 否 | 仅本机（`.gitignore` 排除） |

> `JsonFileDataStorageService.saveData(...)` 在成功落盘 5 类业务核心文件（`ConfigFileType.fromFileName(fileName) != null`）后，自动发布 `LocalDataSavedEvent(fileName)` 触发云同步 5 秒防抖自动推送。

---

## 3. 原子写盘、异步排空与静态加密契约

1. **原子写盘 (`JsonFileDataStorageService`)**：
   - 全程由 `ReentrantLock ioLock` 保护，使用 UTF-8 + `PrettyPrinting` + `disableHtmlEscaping()`（排除 `TRANSIENT` / `STATIC` 字段）。
   - 先完整写入 `<file>.tmp` 并 `flush()`，再执行 `Files.move(tmp, target, REPLACE_EXISTING, ATOMIC_MOVE)`（文件系统不支持原子移动时自动回退至 `REPLACE_EXISTING`），`finally` 清理残留 `.tmp`，彻底杜绝掉电/强杀导致 JSON 截断损坏。
2. **异步写盘与优雅排空**：
   - `JsonHistoryRepository`、`JsonNotificationRepository`、`JsonKeyRepository`、`JsonProjectRepository` 的异步写盘通过 `AppExecutors.trackAsyncIoWrite(...)` 登记；应用关闭（`AppContext.shutdown()`）与 JUnit 5 SPI 扩展（`CiTestLifecycleGuardExtension`）会统一等待最多 5 秒排空，防止数据丢失或 `@TempDir` 删除失败。
3. **静态凭据动态加密 (`PasswordCrypto`)**：
   - 本机自动在 `APP_DATA_DIR/.master.key` 生成 `0600` 权限 256-bit 随机主密钥（`GitEnvironmentService.ensureGitIgnore` 强制排除，并在误暂存时自动 `git rm --cached` 移出跟踪）。
   - 支持 **AES-256-GCM** (`ENC(...)`) 与 **国密 SM4-128-GCM** (`ENC_SM4(...)`)，每次加密生成 12B 随机 IV + 128-bit GCM Tag。
   - 配置跨机云同步口令（或环境变量 `BOVINI_SYNC_PASSPHRASE`）时，通过 **PBKDF2 210,000 次迭代**派生跨设备共享密钥；`app_config.json` 本机令牌通过 `encryptMachineLocal(...)` 强制使用 `.master.key` 避免冷启动循环依赖。

---

## 4. 双轨操作日志体系

### 4.1 应用运行日志（SLF4J + Logback）
- **配置**：`src/main/resources/logback.xml` + `config.LogDirPropertyDefiner` + `BoviniShellLauncher` 静态块预注入 `bovinishell.log.dir`。
- **目录优先级**：显式 `-Dbovinishell.log.dir` > 单测沙箱 `target/logs` > 生产 `APP_DATA_DIR/logs`。
- **双 Appender 策略**：
  - `CONSOLE`：供 IDE 调试；
  - `FILE`（`RollingFileAppender` + `ThresholdFilter: INFO` 过滤 DEBUG）：写入 `${bovinishell.log.dir}/bovinishell.log`，滚动模板 `bovinishell-%d{yyyy-MM-dd}.%i.log`，单文件上限 `10MB`，保留 `30` 天，总容量上限 `1GB`。

### 4.2 MCP 全量按天操作审计日志 (`McpOperationFileLogger`)
- **落盘路径**：`<mcpLogDir>/mcp-yyyy-MM-dd.log`；目录优先级：`-Dbovinishell.mcp.log.dir` > 单测沙箱 `target/logs/mcp` > 生产 `APP_DATA_DIR/logs/mcp`。
- **与 `mcp.json` 双向锚定**：
  - 每次 RPC 调度通过 `beginCorrelation()` 绑定线程 `CorrelationContext`（携带 `traceId`、`turnId`、`stepNumber`、`sessionTarget`、`auditDecision`、`logFile`）；
  - `McpMonitorPanel` 双击 `mcp.json` 审计卡片时，调用 `McpOperationFileLogger.locateAuditEntry(logContent, record)` 精准定位整轮提问首尾行号与字符偏移区间并高亮跳转（兼容新版 `────` 与历史 `====` 分隔线及无 `traceId` 多级降级匹配）。
- **SRE 可读性设计**：
  - 自动标记 `[INFO]`/`[WARN]`/`[ERROR]`，耗时 ≥ `3000ms` 自动标注 `[SLOW]`；
  - `HTTP_AUTH` / `HTTP_REQUEST` / `SERVER_START` / `SERVER_STOP` / `SSE_*` / `NOTIFICATION` / `ping` 采用紧凑单行 Access Log 降噪；
  - 工具调用块采用零截断拆包还原 `command` 及多行 `content/markdown/diff/patch/script/body` 参数与完整输出。

---

## 5. 开发红线与验证命令

1. **严禁直接 `new FileOutputStream(target)` 覆盖写盘**：所有业务 JSON 持久化必须经 `DataStorageService`（`.tmp` + `ATOMIC_MOVE`）。
2. **严禁在仓储层使用 `synchronized` 阻塞虚拟线程**：统一使用 `ReentrantLock`。
3. **严禁单测污染真实目录**：涉及真实目录读写的新测试必须通过 Guice `Modules.override` 绑定 `@Named("app.data.dir")` 至 `@TempDir`，或通过构造器注入临时目录与可控 `Clock`。
4. **严禁将 `.master.key`、`app_config.json`、`logs/`、`active_sessions.json` 等机密/运行态文件纳入 Git 云同步**，新增本机运行态文件时须同步更新 `GitEnvironmentService.ensureGitIgnore(...)`。
5. **严禁在 `src/main/resources/json/` 提交真实生产主机 IP、密码或大体积测试通知**。

```bash
# 运行存储引擎、全量仓储、日志目录解析与 MCP 操作日志审计测试
./mvnw test -Dtest=ProgressAndStorageServiceTest,LogDirPropertyDefinerTest,McpOperationFileLoggerTest,McpAuditPersistenceAndJumpTest,RepositoryTest,HistoryPersistenceTest,NotificationPersistenceTest,KeyPersistenceTest,ProjectPersistenceTest,CommandRepositoryTest
```
