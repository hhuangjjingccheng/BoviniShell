# BoviniShell 源码包结构、资源、测试与发布工程全量映射

本文档提供 BoviniShell 全部源码包（69 个主源码包 / 368 个 Java 文件）、资源目录、单元测试体系（38 个测试包 / 129 个测试文件）、工程辅助脚本与跨平台发布流水线的完整索引。

---

## 1. 主源码分层包目录 (`src/main/java/com/jgl/bovinishell/`)

### 1.1 启动入口、核心基础设施与配置（16 个包）

| 包路径 | 文件数 | 核心类 | 职责与关联依赖 |
| :--- | :---: | :--- | :--- |
| `(root)` | 1 | `BoviniShellLauncher` | 应用主入口：GPU 管线初始化 → `AppContext.init()` → 清理孤儿 `.mmap` → 壁纸并发预热 → i18n → macOS 外观属性 → `KeyManagerService.ensureEdDSASupport()` → 关闭钩子 → 启动 `MainWindow` |
| `core` | 6 | `AppModule`, `AppContext`, `AppExecutors`, `AppLifecycleManager`, `BoundedVirtualExecutorService`, `EventBusManager` | Guice DI 容器、Java 21 虚拟线程/IO/调度池、弱引用事件总线 |
| `core.event` | 26 | `OpenSessionEvent`, `TerminalTabSwitchedEvent`, `ConnectionStateChangedEvent`, `McpAuditEvent`, `CloudSyncStateEvent`, `ToggleToolWindowEvent` 等 | 全应用解耦事件载荷定义 |
| `core.monitor` | 5 | `SystemMonitorTask`, `SystemMetrics`, `DiskMountInfo`, `ServerInspectionCollector`, `ServerInspectionSnapshot` | 服务器 CPU/内存/磁盘/网络监控与深度巡检采集 |
| `core.progress` | 2 | `ProgressManager`, `ProgressTask` | 状态栏全局后台任务进度追踪 |
| `core.transfer` | 2 | `TransferManager`, `TransferTask` | SFTP 上传/下载并发传输队列 |
| `config` | 12 | `AppConfig`, `AppConstants`, `AppIcons`, `I18nKeys`, `SessionConfig`, `TerminalConfig`, `KeyConfig`, `McpConfig`, `RagConfig`, `CloudSyncConfig`, `PortForwardRule`, `LogDirPropertyDefiner` | 配置 POJO、全局常量、强类型 i18n 键与 Logback 日志路径解析器 |
| `exception` | 7 | `BaseException`, `ErrorCode`, `ExceptionCategory`, `ServerException`, `ProgramException`, `OtherException`, `GlobalExceptionHandler` | 分级异常体系与未捕获异常兜底 |
| `infrastructure.storage` | 2 | `DataStorageService`, `JsonFileDataStorageService` | **Gson** + `.tmp` 原子替换落盘引擎 |
| `repository` / `repository.impl` | 9 + 9 | `Config/Session/Script/History/Key/Notification/McpAudit/Command/ProjectRepository` 及对应 `Json*Repository` | 基于 `DataStorageService` 的 9 组持久化仓储（**Guice** Eager Singleton） |
| `model` / `model.domain` / `model.domain.tree` | 8 + 1 + 3 | `ActiveSessionInfo`, `AreaType`, `CommandItem`, `NotificationItem`, `ValidationResult`, `FolderNode`, `SessionLeafNode`, `SessionNode` | 会话树与通用领域模型 |
| `service` / `service.impl` | 2 + 2 | `SessionHierarchyService`, `ConfigImportExportService` 及其 `Impl` | 会话树层级管理、配置导入导出（含 Zip Slip 防御） |

### 1.2 连接协议、终端引擎与运维核心（17 个包）

| 包路径 | 文件数 | 核心类 | 职责与关联依赖 |
| :--- | :---: | :--- | :--- |
| `connection` / `connection.impl` | 6 + 9 | `ConnectionManager`, `ConnectionProvider`, `TerminalConnection`, `TerminalStateMachine`, `Ssh/Local/Container/SerialConnectionProvider`, `PtyProcessTtyConnector`, `SerialTtyConnector` | 统一连接引擎策略抽象，桥接 **JediTerm** `TtyConnector` 与 **Pty4J** / **SSHD** / **jSerialComm** |
| `ssh` | 13 | `SshClientManager`, `SshService`, `SshTtyConnector`, `SftpService`, `SftpServiceImpl`, `SftpFileItem`, `SftpBrowserWidget`, `BoviniServerKeyVerifier` | **Apache MINA SSHD** 核心实现：虚拟线程 NIO2 工厂、心跳/空闲策略、TOFU `known_hosts` 公钥校验、SFTP 批删与浏览 |
| `serial` | 9 | `SerialPortBackend`, `JSerialCommBackend`, `LoopbackSerialPortBackend`, `SerialPortDiscoveryService`, `SerialLineConfig`, `SerialPinState`, `SerialHexTapBuffer` | **jSerialComm** 隔离封装、软环回测试后端与 HEX 监听缓冲 |
| `container` | 1 | `ContainerDiscoveryService` | 本地 Docker / Kubernetes 容器与 Pod 自动探测 |
| `remotedesktop` (+`rdp`/`vnc`) | 1 + 1 + 3 | `SshTunnelEndpointResolver`, `NativeRdpSessionLauncher`, `RfbVncClient`, `VncKeysymMapper`, `VncPixelFormat` | 通过 **SSHD** 隧道代理的纯 Java RFB/VNC 客户端与系统原生 RDP 启动器 |
| `terminal.buffer` | 2 | `MmapScrollbackBuffer`, `DirectBufferCleaner` | 内存映射（`.mmap`）海量终端历史回滚缓冲与堆外内存回收 |
| `pipeline` (+`filter`/`impl`) | 4 + 3 + 1 | `CommandPipeline`, `DefaultCommandPipeline`, `VariableInterpolationFilter`, `DangerousCommandFilter`, `HistoryAuditFilter` | 命令执行责任链（**Guice Multibinder**） |
| `playbook` | 5 | `Playbook`, `PlaybookStep`, `PlaybookRepository`, `JsonPlaybookRepository`, `PlaybookExecutionEngine` | 多主机自动化运维剧本编排与并发执行（**Gson**） |
| `recording` | 4 | `SessionCastRecorder`, `SessionCastPlayer`, `SessionCastHeader`, `SessionCastEvent` | 终端会话录像录制与倍速回放（**Gson**） |
| `crypto` / `keymanager` | 1 + 2 | `NationalSmCrypto`, `KeyManagerService`, `Pkcs11HardwareKeyService` | **BouncyCastle** 国密算法（SM2/SM3/SM4）、Ed25519/RSA/ECDSA 密钥管理与 PKCS#11 硬件令牌 |
| `updater` | 3 | `AutoUpdateService`, `ReleaseInfo`, `VersionComparator` | **JDK HttpClient** + **Gson** 拉取 GitHub Release 并执行 Fat JAR SHA-256 校验热更新 |

### 1.3 AI、本地 RAG、MCP 协议与端到端云同步（22 个包）

| 包路径 | 文件数 | 核心类 | 职责与关联依赖 |
| :--- | :---: | :--- | :--- |
| `ai` | 3 | `AiDiagnosticService`, `TerminalErrorInterceptor`, `TerminalErrorMatch` | 终端错误实时捕获 + 规则/RAG/LLM 三擎根因诊断（**JDK HttpClient** + **Gson**） |
| `rag.embedding` / `index` / `ingest` / `model` | 3 + 3 + 2 + 3 | `HybridRagQueryEngine`, `SreBm25InvertedIndex`, `MmapQuantizedVectorStore`, `HttpApiEmbeddingProvider`, `OfflineFeatureHashEmbeddingProvider`, `MarkdownRunbookChunker`, `DefaultRunbookSeeder` | 离线可用本地混合 RAG 知识库（BM25 + 量化向量 + Markdown 分块） |
| `mcp.core` / `protocol` / `server` / `client` | 7 + 4 + 1 + 1 | `EmbeddedMcpHttpServer`, `McpJsonRpcDispatcher`, `McpCapabilityRegistry`, `McpSessionBridge`, `McpClientConnection`, `JsonRpcMessage` | **JDK HttpServer** 嵌入式 MCP 服务端、JSON-RPC 2.0 分发、终端会话桥接（**JediTerm** + **Gson**） |
| `mcp.tools` / `resources` / `prompts` | 12 + 1 + 2 | `SessionListTool`, `SessionConnectTool`, `SshBackgroundExecTool`, `TerminalSendCommandTool`, `TerminalReadScreenTool`, `ServerMetricsTool`, `SftpFileTool`, `OpenRemoteEditorTool`, `GitStatusTool`, `GitDiffTool`, `RagSearchTool`, `RagSaveRunbookTool`, `BoviniWorkspaceResourceProvider`, `ServerDiagnosePromptProvider`, `TerminalErrorExplainPromptProvider` | 通过 **Guice Multibinder** 注册的 12 个 MCP 工具、1 个工作区资源与 2 个诊断 Prompt |
| `mcp.security` / `logging` | 8 + 2 | `McpSecurityGateway`, `CommandRiskClassifier`, `McpSecretRedactor`, `McpSensitivePathGuard`, `McpOperationFileLogger`, `McpLogAnalyzer` | MCP 风险分级审批、脱敏、敏感路径防线与按天 JSONL 审计日志 |
| `sync` (+`crypto`/`git`/`impl`/`model`/`provider`/`provider.impl`/`snapshot`) | 1 + 1 + 2 + 1 + 8 + 1 + 5 + 1 | `CloudSyncServiceImpl`, `SyncVaultCrypto`, `SyncSnapshotAssembler`, `GitEnvironmentService`, `Gist/GitRepoContents/GitNative/WebDav/LocalFolderCloudSyncProvider` | 无服务器端到端加密云同步（5 种后端通过 **Guice Multibinder** 注册，HTTP 类后端直连 **JDK HttpClient**） |

### 1.4 桌面 UI 与通用工具层（14 个包）

| 包路径 | 文件数 | 核心类 | 职责与关联依赖 |
| :--- | :---: | :--- | :--- |
| `ui` | 24 | `MainWindow`, `TopBarPanel`, `ProjectTabBarPanel`, `FarLeftBarPanel`, `FarRightBarPanel`, `StatusBarPanel`, `ToolWindowManager`, `TerminalAreaController`, `SwingTerminalPanel`, `ExplorerPanel`, `SftpPanelWrapper`, `CommandEditorPanel`, `SystemInfoPanel`, `NotificationPanel`, `KeyManagerPanel`, `McpMonitorPanel`, `PlaybookPanel`, `AreaWallpaperRenderer`, `ShortcutManager` | Swing + **FlatLaf** + **JediTerm** 主窗口壳层与停靠工具窗口（详见 `bovinishell-ui-design` Skill） |
| `ui.components` | 14 | `RoundedCardPanel`, `DropdownSelectButton`, `FileBrowserTableSupport`, `AlignedSliderUI` 等 | 通用自绘 Swing/FlatLaf 基础组件 |
| `ui.dialog` / `ui.dialog.settings` | 19 + 11 | `DialogTitleBarPanel`, `DialogWallpaperSupport`, `SettingsDialog`, `NewSessionDialog`, `PortForwardDialog`, `AiDiagnosticDialog`, `AboutDialog`, `ExceptionDialog` 及 11 个设置页签 | 模态/独立弹窗、macOS 34px 标题栏适配与分区设置页 |
| `ui.editor` / `ui.syntax` | 6 + 8 | `SftpFileEditorPanel`, `LineNumberGutter`, `GutterDiffComputer`, `ShellLexer`, `McpLogLexer`, `LogSyntaxTheme` | 远程文件在线代码编辑器、Gutter Diff 与词法高亮 |
| `ui.terminal` / `ui.transfer` / `ui.sync` / `ui.rag` / `ui.serial` / `ui.remotedesktop` / `ui.render` | 6+4+14+3+1+1+1 | `TerminalAutocompleteController`, `TerminalAiDiagnosticBadge`, `TransferProgressPopup`, `CloudSyncSidePanel`, `GitLogPanel`, `KnowledgeBaseSidePanel`, `SerialControlStripPanel`, `RemoteDesktopPanel`, `GpuRenderPipeline` | 终端增强覆盖层、传输浮窗、Git/云同步工作台、RAG 知识库、串口控制条、远程桌面与 GPU 加速管线 |
| `utils` | 19 | `MacWindowUtils` (**JNA**), `PinyinUtils` (**Pinyin4j**), `ThemeUtils`, `IconUtils` (**FlatSVGIcon**), `I18nUtils`, `PasswordCrypto`, `FontUtils`, `FileUtils` 等 | 跨模块工具集（注意：严禁新建分裂的 `util` 包） |

---

## 2. 资源文件与工程脚本

- `src/main/resources/`
  - `logback.xml`：Logback 控制台 + 按天/10MB 滚动文件输出配置，引用 `LogDirPropertyDefiner`
  - `messages.properties` & `messages_zh_CN.properties`：英/中双语国际化文案（修改后执行 `sh sh/generate_i18n_keys.sh` 自动刷新 `config/I18nKeys.java`）
  - `icon/` & `icon/app/`：全套 SVG 矢量图标（`FlatSVGIcon` 加载）及 `bovinishell.icns` / `bovinishell.ico` 应用图标
  - `json/`：默认配置与示例 JSON 模板（**运行时与单测严禁回写此目录**）
  - `scripts/fetch_system_info.sh`：远端主机状态采集脚本
  - `THIRD_PARTY_LICENSES.txt`：第三方开源依赖许可证声明（新增/移除 POM 依赖需同步维护）
- `sh/`
  - `generate_i18n_keys.sh`：扫描 `messages.properties` 生成强类型 `I18nKeys.java`
  - `sync_skill_to_cursorrules.sh`：将 `skills/SKILL.md` 监听同步至 `.cursorrules`

---

## 3. 测试目录与 CI/CD 发布结构

- **`src/test/java/com/jgl/bovinishell/`**（38 个包 / 129 个测试类）：
  - `architecture/ArchitectureComplianceTest.java`：自动化架构红线门禁
  - `testsupport/CiTestLifecycleGuardExtension.java`：通过 `src/test/resources/META-INF/services/org.junit.jupiter.api.extension.Extension` 自动挂载的 JUnit 5 全局生命周期守卫
  - UI 测试集中在 `ui/`（42 个）、`ui/dialog/`（11 个）、`ui/dialog/settings/`（3 个），所有测试须支持 `-Dbovinishell.test.mode=true -Djava.awt.headless=true` 无头运行
- **`.github/workflows/`**：
  - `ci.yml`：在 `macos-latest`、`ubuntu-latest`、`windows-latest` 三平台以 Java 21 (Temurin) 运行无头全量单测并收集 Surefire XML/Dump 诊断
  - `build-release.yml`：Tag `v*` 触发，执行 `versions:set` → `./mvnw clean package -DskipTests -B` → 固定名 `BoviniShell-fat.jar` → 产出 macOS `.dmg`、Windows `.exe`、Linux `.deb`/`.rpm`、自动更新 Fat JAR 及全部 `.sha256` 校验文件
  - `cleanup-runs.yml`：历史工作流记录清理
- **`packing/`**：
  - macOS：`build-mac-app.sh`、`build-mac-local-jre.sh`、`mac/{Info.plist, entitlements.plist, launcher.sh, notarize-mac-app.sh}`
  - Windows：`build-win-exe.sh`、`build-win-exe.ps1`、`build-win-local-jre.sh`、`setup.iss`、`win/{AppxManifest.xml, BoviniShell.bat, BoviniShell.vbs, build-win-msix.ps1, setup-local-jre.iss}`
  - Linux：`linux/{build-linux-packages.sh, com.jgl.BoviniShell.desktop, com.jgl.BoviniShell.metainfo.xml, com.jgl.BoviniShell.yml}`
