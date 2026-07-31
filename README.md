# BoviniShell - 架构与开发文档 (Architectural & Technical Documentation)

> **版本 (Version)**: 2.1.0-RELEASE  
> **编写者 (Author)**: 15年资深高级开发架构师  
> **更新时间 (Updated)**: 2026-07-23  
> **适用对象**: 核心开发人员、架构师、插件开发者、运维与 QA 工程师  

---

## 目录 (Table of Contents)

1. [项目概述与架构设计理念 (Project Overview & Design Principles)](#1-项目概述与架构设计理念)
2. [技术栈全景 (Technology Stack)](#2-技术栈全景)
3. [系统整体分层架构拓扑 (Overall Architecture Topology)](#3-系统整体分层架构拓扑)
4. [包路径全景索引与模块详解 (Package Panorama & Module Specifications)](#4-包路径全景索引与模块详解)
   - [4.1 启动与应用入口 (`com.jgl.bovinishell`)](#41-启动与应用入口-comjglbovinishell)
   - [4.2 核心调度与业务控制 (`com.jgl.bovinishell.core`)](#42-核心调度与业务控制-comjglbovinishellcore)
   - [4.3 异步事件驱动子系统 (`com.jgl.bovinishell.core.event`)](#43-异步事件驱动子系统-comjglbovinishellcoreevent)
   - [4.4 线程与任务进度管理 (`com.jgl.bovinishell.core.progress`)](#44-线程与任务进度管理-comjglbovinishellcoreprogress)
   - [4.5 SSH/SFTP 通信与终端渲染核心 (`com.jgl.bovinishell.ssh`)](#45-shsftp-通信与终端渲染核心-comjglbovinishellssh)
   - [4.6 架构重构级三类统一异常体系 (`com.jgl.bovinishell.exception`)](#46-架构重构级三类统一异常体系-comjglbovinishellexception)
   - [4.7 配置与持久化管理 (`com.jgl.bovinishell.config`)](#47-配置与持久化管理-comjglbovinishellconfig)
   - [4.8 视图控制器层 (`com.jgl.bovinishell.controller`)](#48-视图控制器层-comjglbovinishellcontroller)
   - [4.9 桌面级 UI 框架与扩展点 (`com.jgl.bovinishell.ui`)](#49-桌面级-ui-框架与扩展点-comjglbovinishellui)
   - [4.10 矢量 SVG 图标加载与微核引擎 (`com.jgl.bovinishell.ui.icon`)](#410-矢量-svg-图标加载与微核引擎-comjglbovinishelluiicon)
   - [4.11 IDE 级 Action 动作响应系统 (`com.jgl.bovinishell.action`)](#411-ide-级-action-动作响应系统-comjglbovinishellaction)
   - [4.12 SSH 密钥/凭据安全管理器 (`com.jgl.bovinishell.keymanager`)](#412-ssh-密钥凭据安全管理器-comjglbovinishellkeymanager)
   - [4.13 领域模型与状态数据 (`com.jgl.bovinishell.model`)](#413-领域模型与状态数据-comjglbovinishellmodel)
   - [4.14 通用基础工具库 (`com.jgl.bovinishell.utils`)](#414-通用基础工具库-comjglbovinishellutils)
   - [4.15 插件生态与微核框架 (`com.jgl.bovinishell.plugin` / `i18n`)](#415-插件生态与微核框架-comjglbovinishellplugin--i18n)
5. [架构重构：三类统一异常处理规范 (Exception System Standard)](#5-架构重构三类统一异常处理规范)
6. [设计系统与现代化 UI 范式 (Design System & UI Guidelines)](#6-设计系统与现代化-ui-范式)
7. [构建、打包与部署规范 (Build & Distribution Specifications)](#7-构建打包与部署规范)

---

## 1. 项目概述与架构设计理念

`BoviniShell` 是一款采用 **Java 17 LTS + JavaFX 21** 构建的下一代极简、高性能、跨平台（macOS / Windows / Linux）SSH/SFTP 运维终端与桌面客户端。

### 核心架构原则：
1. **微核扩展性 (Microkernel & Plugin-First)**：采用 **PF4J (Plugin Framework for Java)** 架构，解耦核心终端引擎与上层扩展（主题、语言包、工具窗口、命令集），具备极强的二次开发能力。
2. **事件驱动与松耦合 (Event-Driven Architecture)**：基于线程安全的轻量级 `EventBusManager`，解耦控制器（Controller）、侧边栏（ToolWindow）、终端选项卡（TerminalTab）与后台服务，避免组件间强引用导致的内存泄漏。
3. **分层清晰与单向依赖 (Clean Layered System)**：严格划分 UI 视图层、核心领域层、基础设施通信层与底层数据持久化层，避免循环依赖。
4. **系统级沉浸体验 (Native Look & Feel)**：针对 macOS 的原生标题栏透明、深浅主题无缝同步，结合高阶 CSS 扁平化控制（Flat Design System），提供媲美 JetBrains IDE 的极致开发与运维体验。

---

## 2. 技术栈全景

| 层次 | 核心技术 / 库 | 版本 | 说明 |
| :--- | :--- | :--- | :--- |
| **Java 运行环境** | Java OpenJDK | `17 LTS` | 高效垃圾回收与现代 Java 语言特性 |
| **UI 视图框架** | JavaFX | `21.0.2` | 跨平台 GUI 框架，基于 Scene Graph |
| **SSH/SFTP 引擎** | Apache MINA SSHD | `2.12.1` | 高性能异步 NIO2 SSH 客户端库 |
| **终端模拟器** | JediTerm | Custom Integration | JetBrains 开源的高性能 ANSI 终端渲染引擎 |
| **插件微核框架** | PF4J | `3.10.0` | 动态加载与生命周期隔离的插件引擎 |
| **密码学安全** | BouncyCastle | `1.77` | SSH 各种加密算法与 OpenSSH 密钥解析支持 |
| **JSON 持久化** | Google Gson | `2.10.1` | 优雅的高性能 JSON 序列化/反序列化工具 |
| **日志组件** | SLF4J + Logback | `2.0.12` | 异步日志记录与文件回滚 |
| **构建管理** | Apache Maven | `3.9+` | 自动化依赖管理与多平台打包 |

---

## 3. 系统整体分层架构拓扑

```
+-----------------------------------------------------------------------------------+
|                            UI / Presentation Layer                                |
|  +---------------------+  +----------------------+  +--------------------------+  |
|  |   MainController    |  | Top/FolderTabBarCtrl |  | ToolWindowManager / Wins |  |
|  +---------------------+  +----------------------+  +--------------------------+  |
|  | ExplorerPanelCtrl   |  | TerminalAreaController| | ExceptionDialogController|  |
|  +---------------------+  +----------------------+  +--------------------------+  |
+-----------------------------------------+-----------------------------------------+
                                          | (EventBus & Commands)
                                          v
+-----------------------------------------------------------------------------------+
|                        Core & Domain Logic Layer                                  |
|  +---------------------+  +----------------------+  +--------------------------+  |
|  | AppContext (IoC)    |  | TerminalSessionMgr   |  | EventBusManager (Bus)    |  |
|  +---------------------+  +----------------------+  +--------------------------+  |
|  | TerminalTabManager  |  | CommandService       |  | ProgressManager (Tasks)  |  |
|  +---------------------+  +----------------------+  +--------------------------+  |
+-----------------------------------------+-----------------------------------------+
                                          | (NIO / I/O / Hardware)
                                          v
+-----------------------------------------------------------------------------------+
|                   Infrastructure & Communication Layer                            |
|  +---------------------+  +----------------------+  +--------------------------+  |
|  | SshService (MINA)   |  | JediTerminalWidget   |  | SftpServiceImpl (SFTP)   |  |
|  +---------------------+  +----------------------+  +--------------------------+  |
|  | SshTtyConnector     |  | LocalDataManager     |  | GlobalExceptionHandler   |  |
|  +---------------------+  +----------------------+  +--------------------------+  |
+-----------------------------------------+-----------------------------------------+
                                          | (Extensibility)
                                          v
+-----------------------------------------------------------------------------------+
|                      Plugin & Extension Microkernel (PF4J)                        |
|  +--------------------+  +----------------------+  +---------------------------+  |
|  | ThemeExtensionPoint|  | IconExtensionPoint   |  | LanguageExtensionPoint    |  |
|  +--------------------+  +----------------------+  +---------------------------+  |
+-----------------------------------------+-----------------------------------------+
```

---

## 4. 包路径全景索引与模块详解

### 4.1 启动与应用入口 (`com.jgl.bovinishell`)
- **`Launcher.java`**: 应用程序的主启动引导类，绕过 JavaFX 模块化高版本直接启动主类的限制。
- **`BoviniShellApplication.java`**: JavaFX 主应用类（继承自 `javafx.application.Application`），负责全局未捕获异常注册 (`GlobalExceptionHandler`)、AppContext 容器初始化、首次启动多语言引导、macOS 系统主题无缝同步及主 Scene 的加载与展演。

### 4.2 核心调度与业务控制 (`com.jgl.bovinishell.core`)
- **`AppContext.java`**: 轻量级 IoC 与全局上下文依赖注入容器，管理单例组件的生命周期（注册、获取、安全销毁）。
- **`TerminalSessionManager.java`**: 终端会话核心生命周期管理器。负责驱动 SSH 会话连接、绑定 `TerminalTab`、管理 `folderTabsMap` 文件夹映射关系，并确保在连接失败或关闭时优雅收尾。
- **`TerminalTabManager.java`**: 管理终端卡片的创建、去重、状态切换与切换回调。
- **`TerminalEditorFactory.java`**: 工厂模式类，负责根据配置创建集成了 SFTP 侧边栏与 Terminal 渲染区域的组合编辑视图。
- **`CommandService.java`**: 快速命令/自定义快捷命令的执行与发送服务。

### 4.3 异步事件驱动子系统 (`com.jgl.bovinishell.core.event`)
解耦全系统通信的事件总线定义集：
- **`EventBusManager.java`**: 基于线程安全的观察者模式总线，支持主线程（`ThreadMode.MAIN`）与后台异步线程的事件分发。
- **`OpenSessionEvent.java`**: 触发打开特定 SSH/SFTP 会话。
- **`FolderSwitchedEvent.java`**: 目录/工作区切换事件。
- **`SshSessionStatusEvent.java`**: SSH 连接状态变更事件（CONNECTING, CONNECTED, DISCONNECTED）。
- **`SftpPathChangeEvent.java` / `SftpViewEvent.java`**: SFTP 路径变化与视图联动事件。
- **`ToolWindowStateChangedEvent.java` / `ToggleToolWindowEvent.java`**: 侧边工具窗口展开/收起/切换事件。
- **`MountSftpEvent.java`**: 挂载 SFTP 资源事件。
- **`NewNotificationEvent.java`**: 系统消息与通知派发事件。

### 4.4 线程与任务进度管理 (`com.jgl.bovinishell.core.progress`)
- **`ProgressManager.java`**: 后台长时间运行异步任务（如 SFTP 大文件上传/下载）的全局进度管理器。
- **`ProgressTask.java`**: 异步任务模型，封装百分比、传输速度（B/s, KB/s）、剩余时间及取消控制。

### 4.5 SSH/SFTP 通信与终端渲染核心 (`com.jgl.bovinishell.ssh`)
- **`SshService.java`**: 基于 Apache MINA SSHD 封装的核心网络服务，处理 TCP 握手、密码/RSA/ED25519 密钥认证、心跳检测与会话重连。
- **`JediTerminalWidget.java`**: 集成 JetBrains JediTerm 的 Swing-JavaFX 跨框架终端渲染组件，处理 Terminal 像素重绘、Shell 交互及不可见 Tab 的离屏缓冲区重绘。
- **`SshTtyConnector.java`**: 适配器模式类，实现 JediTerm 的 `TtyConnector` 接口，桥接 PipedInputStream/PipedOutputStream 与 SSH Shell 通道。
- **`SftpService.java` / `SftpServiceImpl.java`**: SFTP 文件服务接口与实现类，串行化异步调度元数据操作（`listDir`, `mkdir`, `delete`, `canonicalPath`），防止 MINA SSHD NIO2 并发 `WritePendingException`。
- **`SftpBrowserWidget.java`**: SFTP 远程文件浏览器组件（集成 TableView、面包屑地址栏、文件图标渲染与拖拽上传）。
- **`SftpTransferManager.java`**: 高效文件传输引擎，支持分块读写与进度回调。
- **`SftpContextMenuHandler.java`**: 处理 SFTP 文件夹/文件的右键菜单逻辑（新建、删除、重命名、权限修改、下载）。
- **`SftpFileFormatter.java`**: 文件大小（B, KB, MB, GB）与 Unix 权限位格式化工具。
- **`ModenaScrollBarUI.java`**: JediTerm 滚动条外观极简适配器。

### 4.6 架构重构级三类统一异常体系 (`com.jgl.bovinishell.exception`)
基于 15 年架构师范式重构的结构化异常体系：
- **`ExceptionCategory.java`**: 三大分类枚举：
  - `PROGRAM`: 程序异常（应用内部错误、配置/IO/UI渲染错误）。
  - `SERVER`: 服务器异常（远程 SSH 连接/认证/SFTP/网络错误）。
  - `OTHER`: 其他异常（全局未捕获异常、JVM 运行时错误、插件与未预期的扩展点异常）。
- **`BaseException.java`**: 抽象异常基类，继承自 `RuntimeException`，统一持有分类 Badge、错误码 `ErrorCode`、发生时间戳与上下文键值对。
- **`ProgramException.java`**: 程序内部异常实体。
- **`ServerException.java`**: 服务器与网络交互异常实体。
- **`OtherException.java`**: 未预期的运行时/其他异常实体。
- **`ErrorCode.java`**: 分组规划的错误码枚举：
  - `PROGRAM_*` (1000 ~ 1999)
  - `SERVER_*` (2000 ~ 3999)
  - `OTHER_*` (9000 ~ 9999)
- **`AppException.java`**: 兼容旧版本的代理异常类（继承 `ProgramException`）。
- **`GlobalExceptionHandler.java`**: 接管未捕获线程异常，包装为 `OtherException` 并触发优雅弹窗。
- **`ExceptionAlertUtils.java`**: 弹窗调度器，负责加载 FXML 并配置按钮组（“发送日志”高亮绿按钮与“关 闭”按键）。
- **`ExceptionDialogController.java` & `exception-dialog.fxml`**: 异常对话框视图与控制器，动态渲染彩色分类 Badge、ErrorCode、排查建议（Suggestions）与可折叠的堆栈信息。

### 4.7 配置与持久化管理 (`com.jgl.bovinishell.config`)
- **`AppConfig.java` / `AppConfigManager.java`**: 用户全局应用偏好设置（主题、语言、字体、终端行数、同步系统主题等）的加载与持久化。
- **`SessionConfig.java` / `SessionManager.java`**: SSH 会话列表（Host, Port, User, Password, PrivateKey, Folder）的增删改查与分组管理。
- **`LocalDataManager.java`**: 本地 JSON 文件通用读写持久化管理器（自动拷贝 Classpath 模板，处理数据安全加锁）。
- **`NotificationManager.java`**: 系统消息与通知历史记录存取器。
- **`AppConstants.java`**: 全局系统级常量定义（文件路径、默认端口、Tab 类型等）。
- **`I18nKeys.java`**: 国际化 Key 静态索引常量表。

### 4.8 视图控制器层 (`com.jgl.bovinishell.controller`)
- **`MainController.java`**: 应用主界面总控制器，管理左右侧边栏与中央终端区域的布局。
- **`TopBarController.java`**: 顶部窗口栏控制（会话快速切换下拉框、全局操作）。
- **`FolderTabBarController.java`**: 工作区/文件夹分组选项卡栏控制器。
- **`ExplorerPanelController.java`**: 左侧资源管理器控制器（会话树 TreeView，支持右键快捷菜单与新建会话）。
- **`TerminalAreaController.java`**: 中央终端卡片展示区域控制器。
- **`SystemInfoPanelController.java`**: 右侧“同步状态”与服务器系统监控面板控制器（展示 CPU、内存、磁盘及进程列表）。
- **`SystemMonitorService.java`**: 通过远程 SSH 批量执行 `top` / `free` / `df` 命令的系统监控数据抓取服务。
- **`CommandEditorController.java`**: 自定义快捷命令面板控制器（支持命令分类、搜索、右键发送至当前活动终端）。
- **`SettingsDialogController.java`**: 设置中心弹窗控制器（通用设置、主题选择、插件管理子页面调度）。
- **`NewSessionDialogController.java`**: 新建/编辑 SSH 会话弹窗控制器（含连接测试功能）。
- **`CloseConfirmDialogController.java`**: 关闭所有标签时的安全二次确认弹窗。
- **`FarLeftBarController.java` / `FarRightBarController.java`**: IDE 风格最外侧边缘工具栏控制器。
- **`StatusBarController.java`**: 底部状态栏控制器。

#### 4.8.1 系统监控模块核心实现 (`SystemInfoPanelController` & `SystemMonitorService`)
为了保证“同步状态”面板能够精准、稳定地读取远程服务器的性能指标，系统采用了“主控制器直接提取与守护线程后台轮询”的混合实现方案：
1. **可靠的 SSH 实例获取 (`SystemInfoPanelController.java`)**：
   - 彻底摒弃了仅依赖异步事件 (`SessionSwitchedEvent`) 来初始化面板的脆弱做法。
   - 实现了基于单例的**主动状态补偿机制**。在面板显示 (`onShow`) 或标签切换 (`onSessionSwitched`) 时，如果发现 SSH 服务上下文丢失（为 null），它将直接通过 `MainController.getInstance()` 顺藤摸瓜找到 `TerminalAreaController`，再深入 `TabPane` 中提取当前 `selectedTab` 所持有的 `JediTerminalWidget` 实例，从而强韧地提取到正在活跃的 `SshService`。
2. **免代理无侵入式监控 (`SystemMonitorService.java`)**：
   - 通过在系统内置的 Classpath 中预设 `/scripts/fetch_system_info.sh` 脚本。
   - 利用 `ScheduledExecutorService` 创建单线程守护定时器，每 3 秒静默执行一次远程 SSH 命令 (`executeRemoteCommand`) 获取系统的 `OS`、`Uptime`、`LoadAvg`、`Memory`、`CPU`、`Disk`、`Top`、`Network`。
   - 服务器返回的大段原生文本经过 `parse(String rawOutput)` 分割，转化为 Java 实体 `SystemMonitorData` 吐出，交由 UI 线程（`Platform.runLater`）驱动各类 JavaFX 控件（进度条、Label、列表）进行实时渲染重绘。

### 4.9 桌面级 UI 框架与扩展点 (`com.jgl.bovinishell.ui`)
- **`ToolWindowManager.java` / `ToolWindow.java`**: JetBrains IDE 风格的侧边工具窗口抽屉管理器，支持左/右/底边栏折叠与展开。
- **`ToolWindowFactory.java`**: 工具窗口工厂接口，支持插件注册自定义侧边栏。
- **`ExplorerToolWindowFactory.java` / `SystemInfoToolWindowFactory.java` / `CommandEditorToolWindowFactory.java`**: 内置工具窗口工厂实现。
- **`MacThemeHelper.java`**: macOS 原生 Cocoa API 交互类，通过反射调用 Glass Native 接口切换系统标题栏 Dark/Light 外观。
- **`PermissionDialog.java`**: SFTP 600/755/777 文件权限可视化勾选修改对话框。
- **`ThemeExtensionPoint.java`**: PF4J 主题扩展点接口。

### 4.10 矢量 SVG 图标加载与微核引擎 (`com.jgl.bovinishell.ui.icon`)
- **`SvgResourceLoader.java`**: 图标资源加载器，优先查找当前选中的主题图标，降级查找内置图标。
- **`CompositeSvgLoader.java`**: 组合设计模式下的 SVG 加载器。
- **`ClasspathSvgLoader.java` / `PluginSvgLoader.java`**: 分别支持 Classpath 内置与外部 Jar 插件中的 SVG 加载。
- **`SvgParser.java` / `SvgPathData.java` / `SvgIconData.java`**: 自研极轻量级 SVG XML 解析引擎，提取 `<path d="...">` 渲染为 JavaFX `SVGPath` 节点。

### 4.11 IDE 级 Action 动作响应系统 (`com.jgl.bovinishell.action`)
- **`AnAction.java`**: 抽象动作类，定义快捷键、图标、文本及 `actionPerformed` 执行逻辑。
- **`ActionManager.java`**: 全局 Action 注册表，统一绑定菜单项、工具栏按钮与快捷键。

### 4.12 SSH 密钥/凭据安全管理器 (`com.jgl.bovinishell.keymanager`)
- **`KeyManagerService.java`**: 本地 SSH Key（RSA, ECDSA, ED25519）私钥文件的扫描与安全性校验服务。
- **`KeyManagerDialog.java` / `KeyManagerDialogController.java`**: 密钥管理可视化对话框，支持私钥导入、指纹生成与预览。

### 4.13 领域模型与状态数据 (`com.jgl.bovinishell.model`)
- **`TerminalModel.java`**: 当前打开终端、卡片与文件夹映射的状态模型。
- **`CommandEditorModel.java` / `CommandItem.java` / `CommandCategory.java`**: 自定义命令模型。
- **`NotificationItem.java`**: 通知消息模型。
- **`PluginItem.java`**: 插件元数据模型。

### 4.14 通用基础工具库 (`com.jgl.bovinishell.utils`)
- **`ThemeUtils.java`**: 向 Scene 或 DialogPane 注入基础样式与动态主题 CSS 的注入器。
- **`I18nUtils.java` / `MergedResourceBundle.java`**: 支持多 ResourceBundle 动态合并的国际化多语言工具。
- **`ToastUtils.java`**: 屏幕角落非阻塞 Toast 提示框。
- **`BCSecurityInitializer.java`**: BouncyCastle 密码学 Provider 初始化注册器。
- **`SvgUtils.java`**: SVG 转换工具。

### 4.15 插件生态与微核框架 (`com.jgl.bovinishell.plugin` / `i18n`)
- **`MockPluginMarketService.java`**: 插件市场数据服务。
- **`LanguageExtensionPoint.java`**: 多语言扩展点接口。

---

## 5. 架构重构：三类统一异常处理规范

系统建立了三类结构化异常架构，彻底禁止死吞异常或直接抛出未处理的 `RuntimeException`：

```
                    ┌─────────────────────────┐
                    │      BaseException      │
                    └────────────┬────────────┘
                                 │
     ┌───────────────────────────┼───────────────────────────┐
     ▼                           ▼                           ▼
┌──────────────────┐    ┌──────────────────┐    ┌──────────────────┐
│ ProgramException │    │  ServerException │    │  OtherException  │
│  (CODE: 1000+)   │    │  (CODE: 2000+)   │    │  (CODE: 9000+)   │
└──────────────────┘    └──────────────────┘    └──────────────────┘
```

### 开发人员抛出规范：
1. **本地逻辑/配置/IO 失败**：抛出 `new ProgramException(ErrorCode.PROGRAM_CONFIG_LOAD_ERROR, msg, cause)`
2. **SSH 连接/认证/SFTP 失败**：抛出 `new ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED, msg, cause)`
3. **第三方未预测异常**：交由 `GlobalExceptionHandler` 自动封装为 `OtherException` 处理。

---

## 6. 设计系统与现代化 UI 范式

BoviniShell 采用面向现代 IDE 的两套系统级设计规范（Light Mode & Dark Mode），基于极简纯平 (Flat Design Architecture) 与高对比度可读性原则，彻底抛弃了 JavaFX Modena 默认的 3D 凸起渐变、灰内阴影线与青色选择条渗色伪影：

### 6.1 全局双主题设计哲学与 Token 色彩体系 (Theme Design System & Tokens)

工程构建了层次分明且互相隔离的双主题 Token 体系（`base.css` 与 `dark.css`），并在应用全局（所有 FXML 布局视图、自定义控件、右键 ContextMenu、 PopOver 浮窗以及动态 Alert 弹窗）中达成 100% 视觉对齐：

- **浅色主题 (Light Mode - Apple / IDEA Light)**：
  - **画布与背景**：`#f7f8fa` 主背景画布；卡片面板采用纯白 `#ffffff`，搭配 `#ebecf0` / `#d1d1d6` 柔和单像素边框。
  - **核心色板**：品牌/选中高亮蓝 `#3574F0` (IDEA Blue)；推荐主操作翡翠绿 `#00be55`；文本层次（`#1D1D1F` 强强调 / `#333333` 正文 / `#7A7A7A` 辅助 / `#868A91` 禁用）。
- **深色主题 (Dark Mode - JetBrains Darcula / Dark Aqua)**：
  - **画布与背景**：`#1e1f22` 沉浸式画布底色；卡片面板采用质感暗灰 `#2b2d30`，搭配 `#393b40` 精细暗色边框。
  - **核心色板**：品牌/高亮蓝 `#3574f0` / `#4096ff`；推荐主操作电光蓝 `#1677ff`；文本层次（`#FFFFFF` 纯白强强调 / `#DFE1E5` 亮白灰正文 / `#A9B7C6` Darcula灰辅助 / `#868A91` 占位与禁用）。
- **完全消除 Modena 3D 伪影与渗色**：
  - 强制重置 JavaFX Modena `-fx-selection-bar` / `-fx-selection-bar-non-focused` / `-fx-selection-bar-text` 底层根变量，彻底杜绝任何控件在获得焦点时产生青色或淡蓝模糊渗色。
  - 移除 TableView / TreeView 单元格在点击与获取焦点时的默认 3D 凸起框与内切线，斑马纹交替背景置为空，使组件具备极致平整感。

### 6.2 macOS 原生外观融合与动态无缝主题切换架构 (macOS Native Appearance & Hot-Reload Theme Architecture)

为了打造极致的原生级桌面终端体验，BoviniShell 在底层实现了 macOS 系统外观融合与全局无缝 hot-reload 主题热重载机制：

- **JNA macOS 原生桥接 (`MacThemeHelper.java`)**：
  - 通过 JNA 动态加载 AppKit 与 Foundation 运行时库，发起 Objective-C 消息调用 (`objc_msgSend`)，针对 `NSApplication` 强制设置全局外观 (`setAppearance:`) 为 `NSAppearanceNameDarkAqua` 或 `NSAppearanceNameAqua`。
  - 具备智能检测 macOS 系统外观能力 (`isSystemDarkMode()`)，使应用程序窗口标题栏、原生右键菜单与系统级 Chrome 无需重启即可与应用内部主题 100% 同步。
- **无缝 CSS 热重载与组件广播 (`ThemeUtils.java`)**：
  - 动态遍历向当前所有 `Window` 场景与 `DialogPane` 注入基础样式集 (`BASE_CSS_FILES`) 与目标主题 CSS (`dark.css` 或插件扩展 `ThemeExtensionPoint`)；
  - 弹窗显示前预设置 Scene `fill` 底色（深色 `#2b2d30` / 浅色 `#f4f4f4`），彻底杜绝 JavaFX Alert / Dialog 弹窗在初始化展示时的白屏或黑屏闪烁。
  - 动态主题广播机制：一键切主题时自动触发 `JediTerminalWidget.updateAllThemes()` 并递归遍历 UI 节点树 `notifyTerminalWidgets()`，使底层 ANSI 终端渲染引擎与卡片面板实时响应新主题。

### 6.3 现代 IDE 工具窗口与停靠布局范式 (Tool Window Docking & Headless Tab Architecture)

BoviniShell 的主界面布局深刻吸收了现代 IDE (JetBrains / VS Code) 的模块化停靠与面板收纳设计理念：

- **三区域 IDE 锚点停靠系统 (`ToolWindowManager.java`)**：
  - 划分 `LEFT` (会话资源管理器 Session Explorer)、`RIGHT` (系统监控 System Monitor / 通知面板 Notification)、`BOTTOM` (命令编辑器 Command Editor / SFTP / 终端交互区) 三大锚点。
  - 基于分层 `SplitPane` 容器，结合轻量级 `ToggleToolWindowEvent` 与 `ToolWindowStateChangedEvent` 广播，实现极简的一键收起/展开与比例自适应 (Divider position auto-adjust)。
  - 左右两侧边栏 (`FarLeftBarController`, `FarRightBarController`) 结合自定义 IDEA 风格徽章 (`idea-badge-1~8`) 呈现动态未读数与交互提醒。
- **无头 Tab 面板与双层级选项卡体系 (`tabs.css`, `FolderTabBarController`)**：
  - **无头 Tab 面板 (`.headless-tab-pane`)**：通过 `visibility: hidden; max-height: 0;` 彻底封禁 JavaFX 原生 TabPane 粗糙的灰阶标签头部 (`.tab-header-area`)，消除底部分界白线与多余空间占位。
  - **顶层文件夹标签栏 (`.folder-tab-scroll`)**：`32px` 高度，用于环境/服务器分组展示，采用 `8px` 圆角悬浮胶囊 (`.folder-tab-btn`)。
  - **内层终端标签栏 (`.terminal-tab-scroll`)**：`40px` 高度，卡片顶部连接感，支持数字圆点 SVG 图标 (`.tab-number-label`) 与精准关闭动作 (`.custom-tab-close-btn`)。

### 6.4 全局双主题按钮与分段控件体系规范 (Button System & Segmented Control Specifications)

工程统一规范了主操作按钮 (Primary Action)、通用/次要按钮 (Secondary Action) 以及图标按钮与分段控件的响应式 Token：

#### 按钮体系 (Button Specifications)
- **通用/次要按钮 (`取消` / `应用` / `关闭` / `导入` / `导出` 等)**：
  - **浅色主题**：纯白底层 **`#ffffff`** + `1px` 柔和外框 **`#d1d1d6`**，悬停响应为 **`#f2f2f7`**，文本为高对比黑字 **`#1d1d1f`**。
  - **深色主题**：质感暗灰胶囊底 **`#36383c`** + `1px` 细边框 **`#4a4d52`**，悬停响应为亮灰 **`#45474d`**，文本为高清晰浅灰 **`#dfe1e5`**。
- **推荐主操作按钮 (`确定` / `保存` / `连接` / `新建` 等)**：
  - **浅色主题**：鲜艳翡翠绿底 **`#00be55`** (`.flat-btn-success`, `.button:default`, `.primary-button`)，搭配纯白粗体文本 **`#ffffff`** 与 `6px` 胶囊圆角，悬停响应为 **`#00a84b`**。
  - **深色主题**：Electric 电光蓝底 **`#1677ff`** (`.button:default`, `.primary-button`)，搭配纯白粗体文本 **`#ffffff`** 与 `6px` 胶囊圆角，悬停响应为 **`#4096ff`**。
- **纯平无边框图标按钮 (`.icon-button`)**：
  - 彻底剔除 3D 凸起与边框，设置背景与边框为完全透明 (`transparent` / `0px border`)。
  - Hover 时浅色触发微暗灰色遮罩 (`rgba(0, 0, 0, 0.08)`)，深色触发微亮半透明遮罩 (`rgba(255, 255, 255, 0.15)`) 与 `4px` 圆角，广泛应用于终端搜索翻页、SFTP 工具栏、顶部更多菜单等。

#### 分段切换控件规范 (Segmented Control Specifications)
- 替代传统下拉框 (ComboBox) 进行二选一/多选一模式切换（如主题设置切换、退出确认行为设置等），彻底避免 PopUp 浮窗弹出时造成的 UI 布局抖动与白边问题。
- 边缘圆角融合（左侧按钮 `6 0 0 6`，右侧按钮 `0 6 6 0`），相邻按钮通过 `-1px` 边框偏移 (`-fx-border-insets: 0 0 0 -1`) 实现优雅单像素边框合并。选中态高亮填充 IDEA 蓝 `#3574F0` (浅色) / 电光蓝 `#1677ff` (深色)。

### 6.5 对话框、系统弹窗与异常处理架构 (Alert, Dialog & Exception Telemetry Architecture)

- **Scene 级动态样式注入与卡片沉浸**：
  - 通过 `ThemeUtils.applyCurrentTheme(Dialog<?> dialog)`，在 `dialog.setOnShowing` 钩子中将主题样式直接注入至弹窗底层 Scene 节点。
  - 所有系统弹窗（包含设置中心、右键删除确认 `close-confirm-dialog.fxml`、新建会话 `new-session-dialog.fxml`、SSH 密钥管理 `key-manager-dialog.fxml`、命令添加 `add-command-dialog.fxml`）在深色模式下统一沉浸为 **`#2b2d30`** 卡片底色，彻底杜绝白屏与伪影。
- **架构级异常弹窗与远程日志遥测 (`ExceptionAlertUtils.java`)**：
  - 统一捕获三类系统异常 (ProgramException, ServerException, OtherException)，按错误分类与错误码 (`ErrorCode`) 动态加载 `exception-dialog.fxml` 渲染，具备可展开/收起的异常堆栈信息面板 (`.exception-stacktrace-area`)。
  - **内置日志上报与安全校验**：提供“发送日志”动作，弹出支持选填电子邮箱的对话框。利用正则表达式拦截非法的 Email 输入（若格式错误则阻止对话框关闭并红框高亮提示）；利用 `java.net.http.HttpClient` 异步 POST 上报崩溃日志与系统 Platform 信息，发送完成后通过 `NotificationManager` 呈现 Toast 反馈。

### 6.6 列表、表格与沉浸式卡片组件规范 (Table, TreeView & Immersive Card Components)

- **TableView 沉浸式色调与色值过渡**：
  - 所有 TableView（含 SFTP `fileTable`、系统监控 `system-table`、SSH 密钥列表）统一移除 OS 默认 3D 凸起表头。
  - 浅色主题表头采用 `#fafafa` 极简灰白底色；深色主题下表头、行单元格 (`.table-row-cell`) 及视口背景统一采用沉浸式暗灰 **`#2b2d30`**，与面板标题及卡片结构保持一致，与主窗口画布的纯黑背景 (`#1e1f22`) 形成清晰的视觉层级阶梯。
- **TreeView 会话树与设置导航树 (`.session-tree-view`, `.settings-menu-tree`)**：
  - 会话树显式设置 `-fx-indent: 0px` 消除左侧冗余空白，节点容器呈居中左对齐 (`-fx-alignment: center-left`)，使 Hover 与 Selected 背景高亮 100% 横向充满单元格。
  - TreeView 树节点内部编辑按钮 (`.explorer-edit-button`) 严格约束为 `16px × 16px` 极简尺寸，悬停时产生微灰遮罩，取代传统大面积白色大框。
- **极简 Bordered TextArea / TextField**：使用 `.bordered-text-area` 与 `.bordered-text-field` 样式，移除 JavaFX Modena 默认的顶部灰内阴影线，获得极致清爽的输入体验。

### 6.7 矢量 Chevron 箭头与 SVG 图标系统 (SVG Chevron & Icon Path System)

- **统一矢量 Path Token**：全局抛弃 JavaFX Modena 默认的粗糙 3D 三角形与 ASCII `>` 字符，统一采用精细 `6px × 11px` 黄金比例 SVG 路径（`-fx-shape: "M10.157 12.711L4.5 18.368l-1.414-1.414l4.95-4.95l-4.95-4.95L4.5 5.64l5.657 5.657a1 1 0 0 1 0 1.414z"`）。
- **TreeView 树形折叠交互 (`.tree-cell .tree-disclosure-node .arrow`)**：应用于全应用所有 TreeView（左侧会话树 `sessionTreeView`、设置导航树 `settings-menu-tree` 等）：
  - **折叠状态 (`:collapsed`)**：向右 **`›` (`0deg`)**，浅色灰 `#777777` / 深色灰 `#868a91`；
  - **展开状态 (`:expanded`)**：顺时针旋转 **`90deg` 呈向下 `˅`**，并动态高亮为主题主色（浅色 Emerald Green **`#00be55`** / 深色 Electric Blue **`#1677ff`**）。
- **下拉菜单与 ComboBox 交互 (`.menu-button > .arrow-button > .arrow`, `.common-dropdown`, `.project-dropdown`)**：应用于顶部项目下拉框、命令编辑器选项下拉框、发送目标下拉框等：
  - **闭合状态**：默认向下 **`˅` (`90deg`)** 指示；
  - **展开/悬停状态 (`:showing` / `:hover`)**：向上翻转 **`270deg` (`˄`)**，并高亮反馈主题色。

### 6.8 复选框、单选框与 TitledPane 纯平控件规范 (CheckBox, RadioButton & TitledPane Specifications)

- **统一多选框规范 (CheckBox UI Specifications)**：
  - **选中态 (Selected & Indeterminate)**：无论在浅色还是深色主题下，选中状态始终填充为高辨识度的经典 **IDEA 蓝 (`#3574F0`)** 实心背景，去除冗余边框，内部打钩标记 (Mark) 统一为纯白色。
  - **未选中态 (Unchecked)**：浅色保持纯白背景 + `#c4c4c4` 细边框；深色严格匹配 Darcula 风格，使用沉稳的深灰底色 (`#43454a`) 与暗色边框 (`#6b6b6b`)，完美融入周围环境。
  - **层级独立**：解决并杜绝了表格行/列表行被高亮选中时，内部 CheckBox 颜色被外层行选择色强行覆盖或污染的层级穿透 Bug。
- **纯平 TitledPane 与单选框规范 (TitledPane & RadioButton Specifications)**：
  - **TitledPane 标题栏纯平化 (`.titled-pane > .title`)**：浅色采用 `#f2f2f7` 底色 + `#d1d1d6` 1px 细边框与 `6px` 顶部圆角，彻底消除 3D 浮雕伪影；深色采用 `#36383c` 底色 + `#4a4d52` 边框，标题文字加粗呈高对比色；内容区 (`.titled-pane > .content`) 与外部卡片 (`.permission-dialog-recursive`) 采用一致的平整底色。
  - **单选框 (RadioButton) 纯平规范 (`.radio-button`)**：未选中时使用纯平圆环边框 (`#c4c4c4`)；选中状态 (`:selected`) 自动高亮为 **IDEA 蓝 (`#3574F0`)** 选中点与外环，彻底替代传统 OS 灰暗控件。

### 6.9 输入法安全交互与 ExpandableSearchBox 搜索组件 (IME-Safe Input & Expandable Search Component)

- **macOS 中文拼音输入法安全机制 (`ExpandableSearchBox.java`)**：
  - 针对在 macOS 系统下使用“浮动弹窗”中文拼音输入法时，用户选择中文候选词后残留 ASCII 拼音字母被错误拼接至 TextField 尾部的 JavaFX 平台级 Bug 进行防御性修复。
  - 通过拦截 `InputMethodEvent.INPUT_METHOD_TEXT_CHANGED` 事件，实时追踪组合状态 (`isComposing`) 与光标起始位置 (`startPositionOfCompose`)；
  - 候选词提交后，利用 `Platform.runLater` 异步调度与 `findTrailingAsciiStart()` 算法精准识别并剥离前置遗留拼音字母，保障输入框文本 100% 干净准确。
- **平滑展开与 300ms 防抖响应**：
  - 支持从无边框图标按钮平滑展开为 `80px~110px` 文本框 (`.search-field-custom`)，内置 300ms `PauseTransition` 实时防抖过滤机制，支持 Escape 键一键折叠与 Enter 键直接提交。

### 6.10 双主题字体色彩语义 Token 与 WCAG 可读性规范 (Semantic Typography & WCAG Readability Standard)

从资深 UI/UX 设计师的角度出发，BoviniShell 建立了严格符合 **WCAG 2.1 AA/AAA 级对比度标准** 的双主题语义化字体色彩 Token 系统：

#### 字体色彩语义 Token 架构 (Semantic Color Hierarchy)

| 语义层级 (Semantic Level) | 浅色主题 Token (Light) | 深色主题 Token (Dark) | 适用场景与代表组件 (Target Components) | WCAG 对比度 |
| :--- | :--- | :--- | :--- | :--- |
| **Level 1: 强强调/标题 (Primary Title)** | `#1D1D1F` (苹果黑) | `#FFFFFF` (纯白) | 卡片主标题、弹窗 Header、选中的 Tab 文本、通知标题 (`.notification-item-title`) | **> 12:1 (AAA)** |
| **Level 2: 正文/主要交互 (Secondary/Body)** | `#333333` (墨黑) | `#DFE1E5` (亮白灰) | 通知正文 (`.notification-item-subtitle`)、表头文本、命令按钮 (`.cmd-editor-btn`) | **> 7:1 (AA)** |
| **Level 3: 辅助信息/时间戳 (Muted/Tertiary)** | `#7A7A7A` (中灰) | `#A9B7C6` (Darcula灰) | 通知时间戳 (`.notification-item-time`)、状态栏面包屑、路径导航、时间轴 | **> 4.5:1 (AA)** |
| **Level 4: 占位符/禁用态 (Placeholder/Disabled)** | `#868A91` (淡灰) | `#6C707E` (暗灰) | 搜索框 Prompt 占位符 (`.search-field-custom`)、禁用按钮 (`.button:disabled`) | **> 4.5:1 (AA)** |
| **Brand Accent: 品牌主色/交互高亮 (Brand Accent)** | `#3574F0` (IDEA蓝) | `#3574F0` / `#4096FF` | 选中的 CheckBox/RadioButton、通知操作 (`.notification-clear-all`)、活动面包屑 | **高对比度聚焦** |

#### 领域组件优化设计落地 (Design Implementation)
1. **通知面板与卡片 (Notification Component System)**：
   - 消息卡片标题 (`.notification-item-title`) 在深色主题下强制升级为粗体纯白 **`#ffffff`**，与深灰背景 (`#2b2d30`) 形成高达 15:1 的视觉对比。
   - 消息详情正文 (`.notification-item-subtitle`) 升级为清晰浅白灰 **`#dfe1e5`**，彻底解决了硬编码暗灰导致在暗色模式下不可读的体验痛点。
   - 时间戳信息 (`.notification-item-time`) 采用 Darcula 经典柔和灰 **`#a9b7c6`**，避免干扰核心消息注意力。
2. **命令编辑器与分类导航 (Command Editor Typography)**：
   - 分类 Tab 按钮及命令卡片 (`.cmd-editor-btn`, `.cmd-card-item`) 在深色模式下统一重构为 **`#dfe1e5`** 基础文本。
   - 悬停 (`:hover`) 及高亮选中 (`:selected`) 状态呈纯白 **`#ffffff`**，配合 **`#3574F0`** 经典 IDEA 蓝实心背景，赋予按钮极致的现代感与触觉触感。
3. **表格与沉浸式卡片 (TableView & Card Panel Typography)**：
   - 表头 (`.column-header .label`) 浅色采用 `#1d1d1f` 强对比黑，深色采用加粗纯白/亮白灰 `#dfe1e5`。
   - 表格行单元格与视口底色完全融于 `#2b2d30` 深灰卡片中，消除与纯黑主背景 (`#1e1f22`) 的断层感。
4. **SFTP 路径面包屑导航 (SFTP Path Bar Typography)**：
   - 路径节点由蓝青色标志性点 (`.breadcrumb-root-dot`) 引导，分隔符为柔和暗灰 `›` (`.breadcrumb-separator`)，当前激活层级呈高亮纯白加粗 (`.breadcrumb-active`)，构建出清晰直观的路径指示流。

---

## 7. 构建、打包与部署规范

### 7.1 本地编译
```bash
# 选用 Java 17 环境进行 Maven 编译
JAVA_HOME=$(/usr/libexec/java_home -v 17) mvn clean compile
```

### 7.2 打包与运行

#### 本地手动打包
```bash
# 编译打包二进制 Jar
JAVA_HOME=$(/usr/libexec/java_home -v 17) mvn clean package

# 启动应用
java -jar target/BoviniShell-2.1.0-RELEASE.jar
```

#### GitHub Actions 云端自动构建安装包
为节省 GitHub Free 账号的 macOS 构建时长（10倍消耗）并保持 Releases 页面整洁，云端构建（生成 `.dmg` 和 `.exe` 安装包）已配置为**按需触发**，每次打包会生成全新的 Release：

1. **方式一：通过推送 Tag 触发正式版打包 (推荐)**
   本地测试完毕后，给最新代码打上形如 `v*` 的 Tag 并推送到 GitHub，即可全自动打包正式版：
   ```bash
   git tag v1.0.1
   git push origin v1.0.1
   ```
   *说明：触发后系统会自动创建一个名为 `Release v1.0.1` 的正式发行版。*

2. **方式二：在网页端手动触发内测版打包 (Workflow Dispatch)**
   如果代码未合并到默认主分支，或仅需要打个内部测试包，可直接在 GitHub 页面手动执行：
   - 打开 GitHub 仓库，前往顶部 **Actions** 面板。
   - 在左侧菜单选择 **Build Native Apps (macOS & Windows)** 工作流。
   - 看到提示条 `This workflow has a workflow_dispatch event trigger.` 后，点击右侧 **Run workflow**，选择您的分支并执行。
   *说明：触发后系统会自动生成一个专属的 `Build #XXX` 测试版 Release。*

#### 原生打包环境的重启机制 (Native Restart)
由于通过 `jpackage` 打包后的应用程序（如 macOS 的 `.app` 和 Windows 的 `.exe`）不再依赖标准的 `java -jar` 启动，而是由底层的原生 C++ 启动器拉起。因此，应用内部（如切换主题需要重启时）实现了**智能进程识别与重启机制** (`AppUtils.restartApplication()`)：
1. **智能识别**：基于 Java 9+ 的 `ProcessHandle` 动态探测当前进程是被 `java` 启动还是被原生二进制包启动。
2. **Windows 处理**：精准定位到 `BoviniShell.exe` 的绝对路径，并直接启动全新的独立进程，随后干净退出老进程。
3. **macOS 处理**：为避免直接执行二进制文件导致 Dock 栏图标跳动或环境变量丢失，程序会动态截取到 `.app` 目录路径，并调用系统级命令 `open -n "BoviniShell.app"`，以最标准、原生且安全的方式启动新实例。

### 7.3 用户本地数据存储目录
应用运行时数据与配置文件均妥善存储于用户 Home 目录下：
- **macOS / Linux**: `~/.bovinishell/`
- **Windows**: `C:\Users\<User>\.bovinishell\`

---
*BoviniShell 开发团队 架构委员会 保留所有权利。*

---

## 附录：项目重命名记录 (FXShell → BoviniShell)

### 1. pom.xml 坐标
```xml
<groupId>com.jgl</groupId>
<artifactId>BoviniShell</artifactId>   <!-- 原为 FXShell -->
<version>1.0.0</version>
<name>BoviniShell</name>               <!-- 原为 FXShell -->
```
`<mainClass>` 两处均改为 `com.jgl.bovinishell.Launcher`。

### 2. Java 包整体重命名
`src/main/java/com/jgl/fxshell` → `com/jgl/bovinishell`（用 `git mv` 保留历史），
包声明、import、全限定引用（如 `com.jgl.bovinishell.config.AppConstants`）全部同步改写 —— 共 163 个文件受影响。

### 3. 所有 FXShell / fxshell 字符串统一替换
- **展示名** `FXShell` → `BoviniShell`
  （README、setup.iss、构建脚本 `--name`、messages 文案、CSS 注释、skills 文档等）
- **小写派生** `fxshell` → `bovinishell`
  （配置目录 `~/.fxshell`、日志目录 `fxshell.log.dir`/`fxshell.log`、图标文件名等，
  故构建产物名也变为 `BoviniShell-1.0.0.jar` / `-fat.jar`）
- **图标资源** `fxshell.icns` / `fxshell.svg` → `bovinishell.icns` / `bovinishell.svg`
  （同步 `git mv`，使构建脚本引用可解析）

### 4. 特殊处理
`messages_zh_CN.properties` 是 GBK 编码，被 UTF-8 文本探测跳过，
已用字节级替换单独修正（ASCII 子串，编码安全）。

### ⚠️ 一处需要确认的外部依赖
错误日志上报端点 `eum_fxshell/insert`（`exception/ExceptionAlertUtils.java`）
已一并改为 `eum_bovinishell/insert`。这是硬编码的后端 HTTP 接口地址 ——
**如果后端服务没有同步改名，日志上报功能会失败**。
若后端不动，请把那两处 URL 改回 `eum_fxshell/insert`。

### 验证
- `pom.xml` 坐标与 `Launcher.java` 包名已确认正确。
- 全仓大小写不敏感搜索 `fxshell` 已无任何匹配。

