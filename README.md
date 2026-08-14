# BoviniShell

> 跨平台 SSH / SFTP 运维终端与桌面客户端 · 架构与开发文档

- **版本 (Version)**: `1.0.0`
- **运行环境**: Java 21 LTS · Swing + FlatLaf
- **适用对象**: 核心开发人员、架构师、插件开发者、运维与 QA 工程师

---

## 目录 (Table of Contents)

1. [项目简介与架构理念](#1-项目简介与架构理念)
2. [核心特性](#2-核心特性)
3. [技术栈全景](#3-技术栈全景)
4. [系统要求与快速开始](#4-系统要求与快速开始)
5. [系统整体分层架构拓扑](#5-系统整体分层架构拓扑)
6. [包结构全景索引与模块职责](#6-包结构全景索引与模块职责)
7. [核心设计机制](#7-核心设计机制)
8. [数据持久化与配置](#8-数据持久化与配置)
9. [构建、打包与发布](#9-构建打包与发布)
10. [项目目录速览](#10-项目目录速览)
11. [开发约定与已知问题](#11-开发约定与已知问题)

---

## 1. 项目简介与架构理念

`BoviniShell` 是一款基于 **Java 21 + Swing + FlatLaf** 构建的跨平台（macOS / Windows / Linux）SSH / SFTP
运维终端桌面客户端。项目采用轻量级自研微内核（事件总线 + Guice 依赖注入 + PF4J 插件框架），在保持极简、高性能的同时，提供现代化的
IDE 风格界面、双主题（浅色/深色）、SFTP 文件管理、远程系统监控与可扩展的插件生态。

> **历史说明（重要）**：项目早期基于 JavaFX 构建，现已**完全迁移至 Swing + FlatLaf** 技术栈。
> `BoviniShellLauncher` 已明确弃用 `JavaFX Application.launch()`，直接通过
> `SwingUtilities.invokeLater(() -> new MainWindow().setVisible(true))` 启动主窗口；仓库内已**无任何 JavaFX 依赖、FXML 或
CSS 文件**。本文档描述当前 Swing 实现，旧 JavaFX 架构描述已作废。

### 核心架构原则

1. **微内核 + 插件优先 (Microkernel & Plugin-First)**：Guice 负责对象生命周期与依赖注入，PF4J 负责主题 / 图标 /
   语言扩展点的动态加载与隔离，核心与扩展解耦，具备二次开发能力。
2. **事件驱动与松耦合 (Event-Driven)**：自研 `EventBusManager`（`ThreadMode.MAIN` 走 Swing EDT，`BACKGROUND` 走发布线程）解耦
   UI、侧边栏、终端与后台服务，避免组件间强引用导致的内存泄漏。
3. **单向分层依赖 (Clean Layered System)**：严格划分 UI 视图层 → 核心域层 → 基础设施通信层 → 插件微内核，禁止反向与循环依赖。
4. **系统级沉浸体验 (Native Look & Feel)**：FlatLaf Mac Light / Dark 主题，依托 FlatLaf 内置的 macOS 原生支持（窗口标题栏外观由系统驱动，无需 JNA / BouncyCastle 等额外依赖），支持跟随系统浅色 / 深色。

---

## 2. 核心特性

- **多会话 SSH 终端**：基于 Apache MINA SSHD + JetBrains JediTerm 工业级终端渲染引擎。
- **凭据与密钥管理**：支持密码 / RSA / ED25519 私钥认证；密钥统一扫描、指纹预览与管理。
- **内置 SFTP 文件浏览器**：远程目录列表、面包屑地址栏、新建 / 删除 / 重命名 / 权限修改 / 上传下载。
- **会话分组与多标签**：文件夹（Folder）Tab 栏分组 + 终端标签页管理，连接状态实时同步。
- **远程系统监控**：定期通过 SSH 执行 `scripts/fetch_system_info.sh` 采集 CPU / 内存 / 磁盘 / 负载 / 网络等指标。
- **命令编辑器**：自定义快捷命令分类、搜索、一键发送至当前活动终端。
- **双主题 + 原生外观**：浅色 / 深色主题，macOS 原生标题栏外观由系统驱动（跟随系统或按启动时配置固定），无需第三方原生桥接库。
- **自研 SVG 图标微核**：Classpath / 插件双源加载，Retina 任意缩放始终清晰锐利。
- **三类统一异常体系**：结构化异常 + 全局未捕获异常捕获与日志上报。
- **本地 JSON 持久化**：会话、应用配置、通知历史全部落盘。

---

## 3. 技术栈全景

| 层次                | 核心技术 / 库                        | 版本                 | 说明                                         |
|:------------------|:--------------------------------|:-------------------|:-------------------------------------------|
| **Java 运行环境**     | OpenJDK (Temurin)               | `21 LTS`           | 编译 `source/target` 均为 21                   |
| **UI 框架**         | Swing + **FlatLaf**             | `3.7.1`            | 现代跨平台 Look & Feel（替代旧 JavaFX）              |
| **终端模拟器**         | JetBrains JediTerm              | `3.73`             | `jediterm-core` / `jediterm-ui`（Swing 渲染）  |
| **SSH / SFTP 引擎** | Apache MINA SSHD                | `2.14.0`           | `sshd-common` / `sshd-core` / `sshd-sftp`  |
| **密码学安全**         | JDK 21 内置 JCE + eddsa         | `21` / `0.3.0`      | RSA 由 JDK(SunRsaSign) 提供；Ed25519 由 net.i2p.crypto:eddsa 支撑 Apache SSHD（已移除 BouncyCastle） |
| **依赖注入 (IoC)**    | Google Guice                    | `7.0.0`            | `AppContext` / `AppModule`                 |
| **插件微核框架**        | PF4J                            | `3.15.0`           | 动态插件加载与生命周期隔离                              |
| **JSON 持久化**      | Google Gson                     | `2.10.1`           | 本地数据序列化 / 反序列化                             |
| **YAML 解析**       | SnakeYAML                       | `2.2`              | 配置解析                                       |
| **日志组件**          | SLF4J + Logback                 | `2.0.x` / `1.5.32` | 异步日志与文件回滚                                  |
| **构建管理**          | Maven (mvnw) + shade + jpackage | `3.9+`             | Fat JAR + 原生安装包                            |
| **单元测试**          | JUnit 5                         | `5.12.1`           | `test` 作用域                                 |

> 版本号统一由 `pom.xml` 的 `<properties>` 管理（如 `${sshd.version}`、`${jediterm.version}`）。

---

## 4. 系统要求与快速开始

- **开发环境**：JDK 21（推荐 Temurin）；Maven 通过项目自带 `mvnw` 包装器（无需预装）。
- **运行环境**：最终分发包（jpackage 产物）内嵌 JRE，**终端用户无需安装 Java**。

```bash
# 1. 本地编译（生成 Fat JAR，跳过测试）
./mvnw clean package -DskipTests
# 产出：target/BoviniShell-1.0.0-fat.jar

# 2. 直接运行（需本机 JDK 21）
java -jar target/BoviniShell-1.0.0-fat.jar

# 3. 打包原生安装包
#    macOS  -> target/pkg/BoviniShell-1.0.0.pkg
bash packing/build-mac-app.sh
#    Windows -> 需在有 Inno Setup 的 Windows 环境执行
powershell -File packing/build-win-exe.ps1        # 或 Git Bash: bash packing/build-win-exe.sh
```

---

## 5. 系统整体分层架构拓扑

```
+-----------------------------------------------------------------------------------+
|                        UI / 表现层 (Swing + FlatLaf)                              |
|  MainWindow · TopBarPanel · ExplorerPanel · ProjectTabBarPanel ·                  |
|  SwingTerminalPanel · TerminalAreaController · SystemInfoPanel ·                 |
|  CommandEditorPanel · NotificationPanel · StatusBarPanel ·                       |
|  FarLeft/RightBarPanel · SftpPanelWrapper · ToolWindow(左/右/底) · Dialogs       |
+-----------------------------------------+-----------------------------------------+
                                          | (EventBus + 直接调用)
                                          v
+-----------------------------------------------------------------------------------+
|                          Core & Domain Logic Layer (core)                         |
|  AppContext(Guice+PF4J) · EventBusManager · TerminalSessionManager ·             |
|  core.event(20+ 领域事件) · core.monitor · core.progress                          |
+-----------------------------------------+-----------------------------------------+
                                          | (SSH / I/O / NIO2)
                                          v
+-----------------------------------------------------------------------------------+
|                   Infrastructure & Communication Layer (ssh)                       |
|  SshService(MINA SSHD) · SshTtyConnector · SftpService/SftpServiceImpl ·         |
|  SftpBrowserWidget · SftpFileItem · ModenaScrollBarUI                             |
+-----------------------------------------+-----------------------------------------+
                                          | (Extensibility)
                                          v
+-----------------------------------------------------------------------------------+
|                      Plugin & Extension Microkernel (PF4J)                        |
|  ThemeExtensionPoint · IconExtensionPoint · LanguageExtensionPoint ·             |
|  MockPluginMarketService                                                        |
+-----------------------------------------------------------------------------------+
```

---

## 6. 包结构全景索引与模块职责

| 包路径                   | 职责说明                                                                                                                                                                                                                                                                                                                                                                                                                                                        |
|:----------------------|:------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `com.jgl.bovinishell` | **入口** `BoviniShellLauncher`（main：启动 Swing 主窗口、注册全局异常、初始化 AppContext、订阅 ERROR 通知弹窗）                                                                                                                                                                                                                                                                                                                                                          |
| `config`              | 配置与持久化：`AppConfig` / `AppConfigManager`、`SessionConfig` / `SessionManager`、`LocalDataManager`（JSON 通用读写）、`AppConstants`、`I18nKeys`、`KeyConfig`                                                                                                                                                                                                                                                                                                              |
| `core`                | 微内核：`AppContext`（Guice 注入器 + PF4J 插件管理器）、`AppModule`（Guice 模块）、`EventBusManager`（事件总线）                                                                                                                                                                                                                                                                                                                                                                      |
| `core.event`          | 20+ 领域事件：`OpenSessionEvent`、`SessionSwitchedEvent`、`SshSessionStatusEvent`、`FolderSwitchedEvent`、`ReconnectEvent`、`ToggleToolWindowEvent`、`ToolWindowStateChangedEvent`、`NewNotificationEvent`、`MountSftpEvent`、`SftpViewEvent`、`TerminalTabSwitchedEvent`、`EditSessionEvent`、`CheckSessionEvent`、`ClearStatusBarEvent`、`CloseSessionTerminalsEvent`、`OpenNewSessionDialogEvent`、`OpenDetailedSystemInfoEvent`、`ShowExplorerViewEvent`、`SendCommandEvent` 等 |
| `core.monitor`        | 远程系统监控：`SystemMonitorTask`（定时采集）、`SystemMetrics`（指标模型）                                                                                                                                                                                                                                                                                                                                                                                                      |
| `core.progress`       | 后台任务进度：`ProgressManager`、`ProgressTask`                                                                                                                                                                                                                                                                                                                                                                                                                     |
| `event`               | 顶层事件：`CommandExecutedEvent`                                                                                                                                                                                                                                                                                                                                                                                                                                 |
| `exception`           | 三类统一异常：`BaseException` → `ProgramException` / `ServerException` / `OtherException`，`ErrorCode`、`ExceptionCategory`、`GlobalExceptionHandler`、`AppException`（兼容代理类）                                                                                                                                                                                                                                                                                           |
| `i18n`                | `LanguageExtensionPoint`（多语言扩展点）                                                                                                                                                                                                                                                                                                                                                                                                                            |
| `keymanager`          | `KeyManagerService`（SSH 密钥扫描与安全校验）                                                                                                                                                                                                                                                                                                                                                                                                                          |
| `model`               | 领域模型：`TerminalModel` / `TerminalTab`、`CommandEditorModel` / `CommandItem` / `CommandCategory`、`NotificationItem`、`PluginItem`                                                                                                                                                                                                                                                                                                                               |
| `plugin`              | `MockPluginMarketService`（插件市场数据服务）                                                                                                                                                                                                                                                                                                                                                                                                                         |
| `ssh`                 | SSH/SFTP 与终端核心：`SshService`（SSHD 封装：握手、认证、心跳、重连）、`SshTtyConnector`（JediTerm `TtyConnector` 桥接 PipedStream 与 Shell 通道）、`SftpService` / `SftpServiceImpl`、`SftpBrowserWidget`、`SftpFileItem`、`ModenaScrollBarUI`（仿 Mac 滚动条 UI）                                                                                                                                                                                                                                |
| `ui`                  | 主界面与面板：`MainWindow`、`TopBarPanel`、`ExplorerPanel`、`ProjectTabBarPanel`、`SwingTerminalPanel`、`TerminalAreaController`、`TerminalSessionManager`、`SystemInfoPanel`、`CommandEditorPanel`、`NotificationPanel`、`StatusBarPanel`、`FarLeftBarPanel` / `FarRightBarPanel`、`SftpPanelWrapper`、`ToolWindow` / `ToolWindowManager` / `ToolWindowFactory` / `ToolWindowAnchor`、`AvatarIcon`                                                   |
| `ui.components`       | 通用 Swing 组件：`RoundedCardPanel` 等                                                                                                                                                                                                                                                                                                                                                                                                                            |
| `ui.dialog`           | 对话框：`ExceptionDialog`、`SettingsDialog`、`NewSessionDialog`、`KeyManagerDialog`                                                                                                                                                                                                                                                                                                                                                                                |
| `ui.icon`             | SVG 微核引擎：`SvgResourceLoader` / `CompositeSvgLoader` / `ClasspathSvgLoader` / `PluginSvgLoader` / `SvgParser` / `SvgPathData` / `SvgIconData` / `SwingSvgIconBuilder`；`IconExtensionPoint`                                                                                                                                                                                                                                                                   |
| `ui.theme`            | `ThemeExtensionPoint`                                                                                                                                                                                                                                                                                                                                                                                                                                       |
| `utils`               | 基础工具：`ThemeUtils`（FlatLaf 主题）、`I18nUtils` / `MergedResourceBundle``IconUtils`、`PopupMenuUtils`                                                                                                                                                                                                                                                                                                           |

---

## 7. 核心设计机制

### 7.1 事件总线（EventBusManager）

自研极简事件总线，基于 `ConcurrentHashMap<Class, CopyOnWriteArrayList<EventSubscription>>` + `Consumer` 订阅，**无反射开销
**。

- `ThreadMode.MAIN`：自动经 `SwingUtilities.invokeLater` 切换至 Swing EDT 执行，保证 UI 安全。
- `ThreadMode.BACKGROUND`：在事件发布者原线程执行。
- UI 与后台服务通过 `EventBusManager.post(Object)` / `subscribe(Class, Consumer)` 解耦，组件不互相持有强引用。

### 7.2 IoC 与插件（AppContext）

- `AppContext.init()` 同时构建 **Guice 注入器**（绑定 `AppModule`）与 **PF4J `DefaultPluginManager`**（从
  `<APP_DATA_DIR>/plugins` 加载并启动插件）。
- 业务对象通过 `AppContext.getService(Class)` 获取；插件扩展通过 `getPluginManager().getExtensions(ExtensionPoint.class)`
  暴露。
- `installPlugin(Path)` 支持运行时动态安装并启动插件 JAR。

### 7.3 异常处理体系（exception）

统一结构化异常架构，彻底禁止死吞异常或裸抛 `RuntimeException`：

```
                    ┌─────────────────────────┐
                    │      BaseException      │  (RuntimeException)
                    └────────────┬────────────┘
     ┌───────────────────────────┼───────────────────────────┐
     ▼                           ▼                           ▼
┌──────────────────┐    ┌──────────────────┐    ┌──────────────────┐
│ ProgramException │    │  ServerException │    │  OtherException  │
│  (CODE: 1000+)   │    │  (CODE: 2000+)   │    │  (CODE: 9000+)   │
└──────────────────┘    └──────────────────┘    └──────────────────┘
```

- `BaseException` 统一持有 `ExceptionCategory`（PROGRAM / SERVER / OTHER）、`ErrorCode`、发生时间戳与上下文键值对。
- `GlobalExceptionHandler` 接管线程未捕获异常，包装为 `OtherException` 并由 `ExceptionDialog` 优雅弹窗。
- `ErrorCode` 分段规划：`PROGRAM_*` (1000–1999)、`SERVER_*` (2000–3999)、`OTHER_*` (9000–9999)。
- 抛出规范：本地/配置/IO 失败 → `ProgramException`；SSH/SFTP/网络失败 → `ServerException`；第三方未预期异常交由
  `GlobalExceptionHandler` 自动封装。

### 7.4 主题与外观（Swing + FlatLaf）

- `ThemeUtils.initLookAndFeel()` 依据配置 / 系统选择 `FlatMacLightLaf` 或 `FlatMacDarkLaf`，启用原生窗口装饰，并覆盖部分
  `UIManager` 默认值（如 `Tree.selectionBackground`）。
- macOS 原生外观由 FlatLaf 内置能力驱动：`BoviniShellLauncher.main()` 在 AWT/Swing 初始化之前通过
  `System.setProperty("apple.awt.application.appearance", ...)` 设置窗口标题栏外观（跟随系统 `system`，或按启动时配置固定为
  `NSAppearanceNameDarkAqua` / `NSAppearanceNameAqua`）。系统深色 / 浅色变化时标题栏自动切换，**无需 JNA**。`ThemeUtils.isSystemDarkMode()`
  使用 JDK 原生桌面属性（`macosx.appearance`）检测系统外观，用于"跟随系统主题"时选择 FlatLaf 浅色 / 深色主题。
- `ThemeUtils.switchThemeGlobal()` 运行时遍历所有 `Window` 执行 `SwingUtilities.updateComponentTreeUI()` 热重绘，并通知
  `SwingTerminalPanel.updateAllThemes()` 与插件主题扩展，实现双主题无缝切换。
- 语义色板集中在 `AppConstants`：`COLOR_ACTIVE #4b89c9`、`COLOR_SUCCESS #5cb85c`、`COLOR_DANGER #FF0000`、
  `COLOR_ERROR #F44336`、`COLOR_MUTED #999999`、`COLOR_BORDER #CCCCCC` 等，双主题通过 FlatLaf 默认主题保证高对比可读性。

### 7.5 SVG 图标微核（ui.icon）

自研轻量级 SVG 解析引擎，提取 `<path d="...">` 渲染为 Swing 图形节点。`CompositeSvgLoader` 优先查当前主题图标、降级查内置（
`ClasspathSvgLoader`）与插件（`PluginSvgLoader`）图标，保证在高分屏 / 任意窗口缩放下图标始终清晰锐利。

---

## 8. 数据持久化与配置

应用运行时数据与配置按操作系统存放于用户目录：

- **macOS**：`~/Library/Application Support/BoviniShell`
- **Windows / Linux**：`~/.bovinishell`

- **默认模板**（`src/main/resources/json/`）首次运行时由 `LocalDataManager` 自动拷贝：
    - `default_app_config.json`（主题 / 语言 / 字体 / 同步系统主题等偏好）
    - `default_sessions.json`（会话列表，扁平数组：`host/port/username/password/privateKeyPath/folderName`）
    - `default_notifications.json`（通知历史）
- **插件目录**：`<APP_DATA_DIR>/plugins`
- **日志目录**：`<APP_DATA_DIR>/logs`（由系统属性 `bovinishell.log.dir` 指定，Logback 异步滚动）
- 远程监控脚本：`src/main/resources/scripts/fetch_system_info.sh`（由 `SystemMonitorTask` 定时远程执行）

---

## 9. 构建、打包与发布

### 9.1 Fat JAR

`maven-shade-plugin` 将依赖打入可执行 Fat JAR：

- 主类：`com.jgl.bovinishell.BoviniShellLauncher`（见 pom `ManifestResourceTransformer`）
- 产物：`target/BoviniShell-1.0.0-fat.jar`（classifier `fat`）
- **加密依赖精简**：密钥生成交由 JDK 21 内置 JCE（Ed25519 由 SunEC、RSA 由 SunRsaSign 提供），私钥以 OpenSSH 格式由 Apache SSHD 原生写/读；
  已彻底移除约 5MB 的 BouncyCastle，改用仅 ~50KB 的 `net.i2p.crypto:eddsa` 支撑 SSHD 的 Ed25519（SSHD 不使用 JDK 的 Ed25519 引擎），shade 不再需要为其签名文件单独配置 `<filter>`。
- 同时使用 `ServicesResourceTransformer` 合并 SPI 服务文件（SSHD / Gson 等）。

### 9.2 原生安装包（jpackage）

- **macOS**：`packing/build-mac-app.sh` 产出 `.pkg`（本地）/ CI 产出 `.dmg`；图标
  `src/main/resources/icon/app/bovinishell.icns`。
- **Windows**：`packing/build-win-exe.sh` 或 `.ps1` 产出自包含 JRE 的 `.exe` 应用目录，再经 Inno Setup（`packing/setup.iss`
  ）生成含桌面快捷方式与卸载程序的 `setup.exe`；图标 `bovinishell.ico`。
- 各安装包内嵌 JRE，终端用户无需安装 Java。

### 9.3 持续集成（GitHub Actions）

`.github/workflows/build-release.yml` 使用 **Java 21 (temurin)**，在以下时机触发，于 `macos-latest` / `windows-latest`
双矩阵构建，产物自动上传至 GitHub Release：

1. **推送 `v*` Tag**（推荐，正式版）：
   ```bash
   git tag v1.0.0 && git push origin v1.0.0
   ```
2. **手动 `workflow_dispatch`**（内测版）：在仓库 Actions 页面选择 **Build Native Apps (macOS & Windows)** 后 Run workflow。

### 9.4 版本

当前统一版本为 **`1.0.0`**（pom、打包脚本、CI 三处一致）。

---

## 10. 项目目录速览

```
BoviniShell/
├── pom.xml                 # Maven 构建（Java 21, shade fat jar, 依赖版本集中管理）
├── mvnw / mvnw.cmd         # Maven 包装器（跨平台）
├── packing/                # 原生打包脚本与配置
│   ├── build-mac-app.sh    # macOS .pkg
│   ├── build-win-exe.sh    # Windows 应用目录（Git Bash）
│   ├── build-win-exe.ps1   # Windows 应用目录（PowerShell）
│   └── setup.iss           # Inno Setup 安装包配置
├── .github/workflows/      # CI：build-release.yml / cleanup-runs.yml
├── src/main/java/com/jgl/bovinishell/   # 源码（见 §6 包结构）
└── src/main/resources/
    ├── icon/               # SVG 图标 + 应用图标（bovinishell.icns / bovinishell.svg）
    ├── json/               # 默认配置模板
    ├── scripts/            # fetch_system_info.sh（远程监控）
    ├── messages.properties / messages_zh_CN.properties  # 国际化
    └── logback.xml         # 日志配置
```

---

## 11. 开发约定与已知问题

### 开发约定（历史沉淀）

- **命名约定**：UI 面板以 `XxxPanel` 命名；控制器 / 逻辑以 `XxxManager` / `XxxService` 命名；领域事件统一置于 `core.event`。
- **解耦优先**：新增功能优先通过 `EventBusManager` 解耦，而非在组件间直接持有引用。
- **依赖版本**：所有第三方版本集中在 `pom.xml` 的 `<properties>`，禁止在 `<dependency>` 内硬编码版本号。

### ⚠ 已知问题 / 技术债（建议修复）

- **打包主类名失实**：`packing/build-*.sh`（以及 `.github/workflows/build-release.yml`）中的 `--main-class` 仍指向**已不存在
  **的 `com.jgl.bovinishell.Launcher`；实际主类为 `com.jgl.bovinishell.BoviniShellLauncher`（pom 的 shade `mainClass`
  已正确配置）。若直接执行现有打包脚本，`jpackage` 生成的安装包会因找不到 `Launcher` 而**无法启动**。建议将脚本与 CI 中的
  `--main-class` 统一改为 `com.jgl.bovinishell.BoviniShellLauncher`。
- **遗留 JavaFX 描述**：仓库内已无 JavaFX 依赖 / FXML / CSS；任何旧文档或脚本中出现的 "JavaFX / Scene / FXML / `-fx-*`
  CSS" 描述均已作废，请以本文档为准。

---

*BoviniShell 开发团队 · 架构委员会 保留所有权利。*
