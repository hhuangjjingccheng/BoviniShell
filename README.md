# BoviniShell

> 跨平台 SSH / SFTP 现代运维终端与桌面客户端 · 核心架构与开发文档

- **版本 (Version)**: `1.0.0`
- **运行环境**: Java 21 LTS · Swing + FlatLaf
- **可视化设计**: 深度适配 **Eclipse WindowBuilder Editor**（所见即所得双向同步）
- **适用对象**: 核心开发人员、架构师、插件开发者、运维与 QA 工程师

---

## 目录 (Table of Contents)

1. [项目简介与架构理念](#1-项目简介与架构理念)
2. [核心特性](#2-核心特性)
3. [技术栈全景](#3-技术栈全景)
4. [系统要求与快速开始](#4-系统要求与快速开始)
5. [系统整体分层架构拓扑](#5-系统整体分层架构拓扑)
6. [包结构全景索引与模块职责](#6-包结构全景索引与模块职责)
7. [核心设计机制与规范](#7-核心设计机制与规范)
8. [数据持久化与配置](#8-数据持久化与配置)
9. [构建、打包与分发](#9-构建打包与分发)
10. [项目目录速览](#10-项目目录速览)
11. [开发规范与最佳实践](#11-开发规范与最佳实践)

---

## 1. 项目简介与架构理念

`BoviniShell` 是一款基于 **Java 21 + Swing + FlatLaf** 构建的跨平台（macOS / Windows / Linux）现代 SSH / SFTP 运维终端桌面客户端。项目采用轻量级自研微内核（响应式事件总线 + Guice 依赖注入 + PF4J 插件微核），在极致轻量、超低内存占用的同时，提供沉浸式 macOS 原生风格界面、双向可视化设计器支持、高并发 SSH 线程池化与完备的远程监控/SFTP管理生态。

> **技术栈演进说明**：项目已**彻底完成从早期 JavaFX 到纯 Swing + FlatLaf 的系统级重构**，主窗口直接由 `BoviniShellLauncher` 通过 Swing EDT 调度启动，仓库内无任何 JavaFX 冗余依赖。

### 核心架构原则

1. **动静分离与可视化设计 (Clean View Lifecycle)**：全量 UI 严格遵循 `initComponents()`（纯静态组件树）、`initData()`（数据绑定与设计时 Mock）和 `initEvents()`（响应式监听）的三段式生命周期，100% 适配 **Eclipse WindowBuilder Editor** 双向拖拽设计。
2. **高并发连接池化 (Scalable Connection Pooling)**：全局 `SshClientManager` 单例驱动底层 Apache MINA SSHD，10~20+ 多会话同时在线时共享 NIO 线程组，大幅压降系统线程数与内存开销。
3. **专用线程池与安全调度 (Isolated Concurrency)**：`AppExecutors` 统一管理后台 IO（`bovini-io`）与周期性调度（`bovini-scheduler`），杜绝慢速网络阻塞公共 ForkJoin 线程。
4. **事件驱动与生命周期闭环 (Reactive EventBus)**：自研无反射 `EventBusManager`，支持 `Subscription` 凭据句柄反注册，杜绝长时间运行下的内存泄漏。
5. **系统级沉浸体验 (Native Look & Feel)**：深度结合 FlatLaf macOS 沉浸式标题栏（`apple.awt.fullWindowContent` 与全屏红绿灯自适应），提供统一的语义色彩 Token 字典。

---

## 2. 核心特性

- **多会话高性能 SSH 终端**：基于 Apache MINA SSHD（单例连接池）+ JetBrains JediTerm 原生工业级终端渲染引擎。
- **Eclipse WindowBuilder 可视化设计支持**：所有 Dialogs、ToolWindows 与核心面板均支持在 Eclipse 中打开 `Design` 视图直接拖拽维护。
- **全生命周期凭据与密钥管理**：支持密码认证与 RSA / Ed25519 私钥免密登录；密钥统一指纹扫描与导出。
- **多标签与分组工作区**：项目分类（Folder）与多会话 TerminalTab 联动，支持一键切换与批量管理。
- **内置图形化 SFTP 文件管理器**：远程目录树列表、面包屑导航、文件重命名/权限修改与高速上传下载。
- **实时远程系统仪表盘**：动态采集与展示远端服务器的 CPU、内存、交换分区、磁盘占用、负载与网络上行/下行速率。
- **快捷命令编辑器**：多行命令草稿区、格式化、一键分发至指定活动终端。
- **FlatLaf 现代双主题**：深色（FlatMacDarkLaf）/ 浅色（FlatMacLightLaf）无缝热切换，语义色板全局自适应。
- **极简依赖与本地 JRE 原生打包**：支持通过 `build-mac-local-jre.sh` 组装仅 ~11MB 的 `BoviniShell-local.app`，开箱即用并支持自定义 `JAVA_HOME` 环境变量探测。

---

## 3. 技术栈全景

| 层次 | 核心技术 / 依赖 | 版本 | 说明 |
| :--- | :--- | :--- | :--- |
| **Java 运行环境** | OpenJDK (Temurin) | `21 LTS` | 编译 target 与运行时基准均为 Java 21 |
| **UI 表现层** | Swing + **FlatLaf** | `3.7.1` | 现代跨平台 Look & Feel，支持 macOS 沉浸式窗口 |
| **终端模拟器** | JetBrains JediTerm | `3.73` | `jediterm-core` / `jediterm-ui`（原生 Swing 渲染） |
| **SSH / SFTP 核心**| Apache MINA SSHD | `2.14.0` | `sshd-core` / `sshd-sftp`（全局单例池化驱动） |
| **密码学支持** | JDK 21 内置 JCE + eddsa | `21` / `0.3.0` | RSA 由 JDK 提供；Ed25519 由 `net.i2p.crypto:eddsa` 支撑 |
| **依赖注入 (IoC)** | Google Guice | `7.0.0` | `AppContext` / `AppModule` 全局容器 |
| **插件微核** | PF4J | `3.15.0` | 动态插件加载与扩展点隔离 |
| **JSON 数据持久化** | Google Gson | `2.10.1` | 本地配置、会话列表序列化与反序列化 |
| **日志框架** | SLF4J + Logback | `2.0.x` / `1.5.32` | 异步文件滚动日志 |
| **构建管理** | Maven (mvnw) + shade | `3.9+` | Fat JAR 构建与本地 JRE 应用打包 |

---

## 4. 系统要求与快速开始

- **开发环境**：JDK 21；Maven 使用项目自带包装器 `./mvnw`。
- **运行环境**：macOS / Windows / Linux（需配置有 Java 21 环境，或使用打包脚本生成的本地 App）。

```bash
# 1. 编译并校验源码（跳过单元测试）
./mvnw clean test-compile

# 2. 构建可执行 Fat JAR
./mvnw clean package -DskipTests
# 产物：target/BoviniShell-1.0.0.jar

# 3. 本地启动运行
java -jar target/BoviniShell-1.0.0.jar

# 4. 构建 macOS 极简原生应用 (依赖本地 JRE，仅 ~11MB)
bash packing/build-mac-local-jre.sh
# 产物：
#   App: target/dist/mac/BoviniShell-local.app
#   DMG: target/dist/mac/BoviniShell-local-1.0.0-mac-arm64.dmg
```

---

## 5. 系统整体分层架构拓扑

```
+-----------------------------------------------------------------------------------+
|                        UI / 表现层 (Swing + FlatLaf)                              |
|  MainWindow · TopBarPanel · ExplorerPanel · ProjectTabBarPanel ·                  |
|  SwingTerminalPanel · TerminalAreaController · SystemInfoPanel ·                 |
|  CommandEditorPanel · NotificationPanel · StatusBarPanel ·                       |
|  FarLeft/RightBarPanel · SftpPanelWrapper · ToolWindowManager · Dialogs           |
+-----------------------------------------+-----------------------------------------+
                                          | (EventBus 响应式解耦 + Direct Calls)
                                          v
+-----------------------------------------------------------------------------------+
|                          Core & Domain Logic Layer (core)                         |
|  AppContext · AppModule · EventBusManager(带Subscription反注册) ·                  |
|  AppExecutors(专用IO/调度线程池) · TerminalSessionManager · core.event · monitor   |
+-----------------------------------------+-----------------------------------------+
                                          | (Pooled NIO2 / SSH Transport)
                                          v
+-----------------------------------------------------------------------------------+
|                   Infrastructure & Communication Layer (ssh)                       |
|  SshClientManager(全局共享单例池) · SshService · SshTtyConnector ·                  |
|  SftpService/SftpServiceImpl · SftpBrowserWidget · ModenaScrollBarUI              |
+-----------------------------------------+-----------------------------------------+
                                          | (Extensibility)
                                          v
+-----------------------------------------------------------------------------------+
|                      Plugin & Extension Microkernel (PF4J)                        |
|  ThemeExtensionPoint · IconExtensionPoint · LanguageExtensionPoint                |
+-----------------------------------------------------------------------------------+
```

---

## 6. 包结构全景索引与模块职责

| 包路径 | 核心职责说明 |
| :--- | :--- |
| `com.jgl.bovinishell` | **入口** `BoviniShellLauncher`（注册系统属性、JVM 关闭钩子、全局异常拦截、启动 Swing 主界面） |
| `config` | 配置与持久化：`AppConfig`、`SessionConfig`、`KeyConfig`、`LocalDataManager`、`AppConstants`、`I18nKeys` |
| `core` | 微内核：`AppContext`（Guice 容器）、`AppModule`、`EventBusManager`、`AppExecutors`（专用线程池） |
| `core.event` | 领域事件总线：`OpenSessionEvent`、`SessionSwitchedEvent`、`SshSessionStatusEvent`、`FolderSwitchedEvent` 等 |
| `core.monitor` | 远程系统监控：`SystemMonitorTask`、`SystemMetrics` |
| `exception` | 三类统一异常体系：`BaseException` → `ProgramException` / `ServerException` / `OtherException` |
| `keymanager` | `KeyManagerService`（SSH 密钥解析、Ed25519 支持检查与指纹提取） |
| `model` | 领域模型：`TerminalModel`、`TerminalTab`、`NotificationItem`、`CommandItem` |
| `ssh` | SSH/SFTP 核心：`SshClientManager`（连接池）、`SshService`、`SshTtyConnector`、`SftpBrowserWidget` |
| `ui` | 视图组件：`MainWindow`、`TopBarPanel`、`ExplorerPanel`、`ProjectTabBarPanel`、`SwingTerminalPanel`、`SystemInfoPanel` 等 |
| `ui.components` | 通用基础组件：`RoundedCardPanel`（带阴影圆角卡片面板） |
| `ui.dialog` | 交互弹窗：`NewSessionDialog`、`SettingsDialog`、`KeyManagerDialog`、`ExceptionDialog` |
| `utils` | 基础工具：`ThemeUtils`（主题与语义色板 Token）、`JavaEnvUtils`（本地 JVM 环境检测）、`I18nUtils`、`IconUtils` |

---

## 7. 核心设计机制与规范

### 7.1 动静分离与 WindowBuilder 兼容规范

所有 UI 面板与对话框严格遵循以下设计模式：
1. **构造函数与注解**：提供 `@wbp.parser.constructor` 无参或设计时安全的构造函数；
2. **`initComponents()`**：纯声明式组件构建，每个控件及其布局约束（如 `GridBagConstraints`）拥有完全独立的声明与实例化，彻底消除双重关联冲突；
3. **`initData()` 与 `initEvents()`**：通过 `if (!Beans.isDesignTime())` 严格隔离网络、后台轮询与 EventBus 订阅，保证设计器与运行态环境解耦。

### 7.2 高并发 SSH 连接池化架构 (`SshClientManager`)

为应对同时开启 10~20 个 SSH 会话的高频运维场景：
* 放弃了“每个连接一个 SshClient”的低效做法，改由 `SshClientManager.getClient()` 统一提供全局共享单例；
* 单个会话断开（`SshService.disconnect()`）仅关闭当前会话通道，不销毁全局底层客户端与 NIO 线程组，性能稳定且内存占用更低。

### 7.3 专用线程池隔离 (`AppExecutors`)

* **`AppExecutors.io()`**：专用于 SSH 连接握手、SFTP 文件传输与本地 I/O，配置有界队列与拒绝回退策略；
* **`AppExecutors.scheduler()`**：专用于系统指标轮询与连接心跳检测；
* **优雅停机**：在 `BoviniShellLauncher` 中注册 JVM Shutdown Hook，应用退出时自动回收线程池资源。

### 7.4 响应式 EventBus 与内存防泄漏

* `EventBusManager.subscribe(...)` 返回 `Subscription` 凭据句柄，支持通过 `unsubscribe()` 或 `close()` 注销监听；
* 列表为空时自动清理关联 Class 键值，阻断长生命周期引用残留。

### 7.5 FlatLaf 语义设计系统 (`ThemeUtils`)

在 `ThemeUtils` 中集中注入了语义色彩字典：
* `Bovini.success` / `getSuccessColor()`（成功绿）
* `Bovini.danger` / `getDangerColor()`（错误红）
* `Bovini.warning` / `getWarningColor()`（警告黄）
* `Bovini.info` / `getInfoColor()`（主色蓝）
* `Bovini.ping` / `getPingColor()`（网络青）

业务组件全面引用语义 Token，无缝适配深色与浅色模式。

---

## 8. 数据持久化与配置

应用运行时数据与配置文件统一存放于用户主目录：
- **macOS**：`~/Library/Application Support/BoviniShell`
- **Windows / Linux**：`~/.bovinishell`

首次启动时，由 `LocalDataManager` 自动从内置资源加载默认模板：
- `app_config.json`：外观主题、显示语言、自定义 JAVA_HOME 路径等；
- `sessions.json`：持久化保存的所有服务器连接配置与凭据信息；
- `keys.json`：私钥与公钥管理配置；
- `notifications.json`：操作与连接通知历史。

---

## 9. 构建、打包与分发

### 9.1 依赖本地 JRE 的极简 macOS App (`BoviniShell-local.app`)

项目提供了专门的轻量化打包脚本 [`packing/build-mac-local-jre.sh`](file:///Users/hhuangjjingccheng/Projects/BoviniShell/packing/build-mac-local-jre.sh)：
- 组装标准 macOS Application Bundle（`BoviniShell-local.app`）；
- 启动脚本智能探测用户系统中的 `JAVA_HOME`、`PATH`、SDKMAN、Homebrew、ASDF 等环境，无需在安装包内携带 100MB+ 的冗余 JRE；
- **分发体积仅 ~11MB**，兼顾便携性与极速启动体验。

---

## 10. 项目目录速览

```
BoviniShell/
├── pom.xml                 # Maven 构建配置 (Java 21, FlatLaf, SSHD, JediTerm)
├── mvnw / mvnw.cmd         # Maven 跨平台包装器
├── packing/                # 原生打包脚本与配置
│   ├── build-mac-local-jre.sh # macOS 极简原生 App 打包脚本 (~11MB)
│   ├── build-mac-app.sh    # macOS jpackage 全量打包脚本
│   └── setup.iss           # Windows Inno Setup 安装包配置
├── src/main/java/com/jgl/bovinishell/   # 核心源码
└── src/main/resources/
    ├── icon/               # FlatSVGIcon 矢量图标与应用图标
    ├── json/               # 默认数据模板 (default_app_config.json 等)
    ├── scripts/            # fetch_system_info.sh 远端性能采集脚本
    ├── messages.properties # 国际化多语言资源 (英文)
    ├── messages_zh_CN.properties # 国际化多语言资源 (中文)
    └── logback.xml         # Logback 异步日志配置
```

---

*BoviniShell 开发团队 · 架构委员会 保留所有权利。*
