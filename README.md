# BoviniShell - 架构与开发文档 (Architectural & Technical Documentation)

> **版本 (Version)**: 2.2.0-RELEASE  
> **编写者 (Author)**: 大放厥词成  
> **更新时间 (Updated)**: 2026-08-02  
> **适用对象**: 核心开发人员、架构师、前端 UI 开发、插件开发者、运维与 QA 工程师  

---

## 目录 (Table of Contents)

1. [项目概述与架构设计理念 (Project Overview & Design Principles)](#1-项目概述与架构设计理念)
2. [技术栈全景 (Technology Stack)](#2-技术栈全景)
3. [系统整体分层架构拓扑 (Overall Architecture Topology)](#3-系统整体分层架构拓扑)
4. [包路径全景索引与模块详解 (Package Panorama & Module Specifications)](#4-包路径全景索引与模块详解)
   - [4.1 启动与应用入口 (`com.jgl.bovinishell`)](#41-启动与应用入口-comjglbovinishell)
   - [4.2 核心调度与业务控制 (`com.jgl.bovinishell.core`)](#42-核心调度与业务控制-comjglbovinishellcore)
   - [4.3 异步事件驱动子系统 (`com.jgl.bovinishell.core.event`)](#43-异步事件驱动子系统-comjglbovinishellcoreevent)
   - [4.4 SSH/SFTP 通信与终端渲染核心 (`com.jgl.bovinishell.ssh`)](#44-shsftp-通信与终端渲染核心-comjglbovinishellssh)
   - [4.5 架构重构级三类统一异常体系 (`com.jgl.bovinishell.exception`)](#45-架构重构级三类统一异常体系-comjglbovinishellexception)
   - [4.6 视图控制器层 (`com.jgl.bovinishell.controller`)](#46-视图控制器层-comjglbovinishellcontroller)
   - [4.7 矢量 SVG 图标加载与解析引擎 (`com.jgl.bovinishell.ui.icon`)](#47-矢量-svg-图标加载与解析引擎-comjglbovinishelluiicon)
   - [4.8 通用基础工具库 (`com.jgl.bovinishell.utils`)](#48-通用基础工具库-comjglbovinishellutils)
   - [4.9 插件生态与微核框架 (`com.jgl.bovinishell.plugin`)](#49-插件生态与微核框架-comjglbovinishellplugin)
   - [4.10 AI 大模型通信与代理引擎 (`com.jgl.bovinishell.core.ai`)](#410-ai-大模型通信与代理引擎-comjglbovinishellcoreai)
   - [4.11 软件授权与设备绑定体系 (License & Activation Mechanism)](#411-软件授权与设备绑定体系-license--activation-mechanism)
5. [重构：三类统一异常处理规范 (Exception System Standard)](#5-重构三类统一异常处理规范)
6. [设计系统与现代化 UI 范式 (Design System & UI Guidelines)](#6-设计系统与现代化-ui-范式)
   - [6.1 抗抖动布局引擎与极简 CSS (Anti-Jitter Layout Engine)](#61-抗抖动布局引擎与极简-css-anti-jitter-layout-engine)
   - [6.2 智能通知与右侧抽屉体系 (Smart Notification Drawer)](#62-智能通知与右侧抽屉体系-smart-notification-drawer)
   - [6.3 极简全局滚动条规范 (Minimalist Global Scrollbar)](#63-极简全局滚动条规范-minimalist-global-scrollbar)
   - [6.4 macOS 原生外观融合与无缝主题热切换](#64-macos-原生外观融合与无缝主题热切换)
7. [构建、打包与部署规范 (Build & Distribution Specifications)](#7-构建打包与部署规范)
8. [AI 助手与智能化运维 (AI Assistant & Intelligent Operations)](#8-ai-助手与智能化运维-ai-assistant--intelligent-operations)

---

## 1. 项目概述与架构设计理念

`BoviniShell` 是一款采用 **Java 21 LTS + JavaFX 21** 构建的下一代极简、高性能、跨平台（macOS / Windows / Linux）SSH/SFTP 运维终端与桌面客户端。

### 核心架构原则：
1. **像素级抗抖动 UI 渲染引擎 (Pixel-Perfect Anti-Jitter)**：针对传统 JavaFX/Swing 在悬停和焦点状态下因边框重排导致的“视觉抖动”问题，底层实现了基于透明预占位 (`transparent border`) 和严苛的 `!important` 权重锁定的布局引擎。
2. **事件驱动与松耦合 (Event-Driven Architecture)**：基于线程安全的轻量级 `EventBusManager`，解耦控制器（Controller）、侧边栏（ToolWindow）、终端选项卡（TerminalTab）与全局通知服务（NotificationManager）。
3. **分层清晰与单向依赖 (Clean Layered System)**：严格划分 UI 视图层、核心领域层、基础设施通信层与底层数据持久化层，避免循环依赖。
4. **系统级沉浸体验 (Native Look & Feel)**：针对 macOS 的原生标题栏透明、深浅主题无缝同步，结合高阶 CSS 扁平化控制（Flat Design System），提供媲美 JetBrains IDE 的极致开发与运维体验。

---

## 2. 技术栈全景

| 层次 | 核心技术 / 库 | 版本 | 说明 |
| :--- | :--- | :--- | :--- |
| **Java 运行环境** | Java OpenJDK | `21 LTS` | 高效垃圾回收与现代 Java 语言特性 |
| **UI 视图框架** | JavaFX | `21.0.2` | 跨平台 GUI 框架，基于 Scene Graph |
| **SSH/SFTP 引擎** | Apache MINA SSHD | `2.12.1` | 高性能异步 NIO2 SSH 客户端库 |
| **终端模拟器** | JediTerm | Custom | JetBrains 开源的高性能 ANSI 终端渲染引擎 |
| **插件微核框架** | PF4J | `3.10.0` | 动态加载与生命周期隔离的插件引擎 |
| **密码学安全** | BouncyCastle | `1.77` | SSH 各种加密算法与 OpenSSH 密钥解析支持 |
| **JSON 持久化** | Google Gson | `2.10.1` | 优雅的高性能 JSON 序列化工具 |

---

## 3. 系统整体分层架构拓扑

```text
+-----------------------------------------------------------------------------------+
|                            UI / Presentation Layer                                |
|  +---------------------+  +----------------------+  +--------------------------+  |
|  |   MainController    |  | Top/FolderTabBarCtrl |  | ToolWindowManager / Wins |  |
|  +---------------------+  +----------------------+  +--------------------------+  |
|  | ExplorerPanelCtrl   |  | TerminalAreaController| | NotificationPanelCtrl    |  |
|  +---------------------+  +----------------------+  +--------------------------+  |
+-----------------------------------------+-----------------------------------------+
                                          | (EventBus & Commands)
                                          v
+-----------------------------------------------------------------------------------+
|                        Core & Domain Logic Layer                                  |
|  +---------------------+  +----------------------+  +--------------------------+  |
|  | AppContext (IoC)    |  | TerminalSessionMgr   |  | EventBusManager (Bus)    |  |
|  +---------------------+  +----------------------+  +--------------------------+  |
+-----------------------------------------+-----------------------------------------+
                                          | (NIO / I/O)
                                          v
+-----------------------------------------------------------------------------------+
|                   Infrastructure & Communication Layer                            |
|  +---------------------+  +----------------------+  +--------------------------+  |
|  | SshService (MINA)   |  | JediTerminalWidget   |  | SftpServiceImpl (SFTP)   |  |
|  +---------------------+  +----------------------+  +--------------------------+  |
+-----------------------------------------------------------------------------------+
```

---

## 4. 包路径全景索引与模块详解

### 4.1 启动与应用入口 (`com.jgl.bovinishell`)
- **`Launcher.java`**: 应用程序的主启动引导类，绕过 JavaFX 模块化高版本直接启动主类的限制。
- **`BoviniShellApplication.java`**: JavaFX 主应用类，负责全局未捕获异常注册 (`GlobalExceptionHandler`)、AppContext 容器初始化、系统主题同步及主 Scene 的加载与展演。

### 4.2 核心调度与业务控制 (`com.jgl.bovinishell.core`)
- **`AppContext.java`**: 轻量级 IoC 与全局上下文依赖注入容器。
- **`TerminalSessionManager.java`**: 终端会话核心生命周期管理器。负责驱动 SSH 会话连接、管理工作区映射，并确保在连接失败或关闭时优雅收尾。

### 4.3 异步事件驱动子系统 (`com.jgl.bovinishell.core.event`)
解耦全系统通信的事件总线定义集：
- **`EventBusManager.java`**: 基于线程安全的观察者模式总线。
- **`NewNotificationEvent.java`**: 驱动全局通知面板的弹出与消息累加（例如 SSH 连接成功、报错等动态回传）。
- **`FolderSwitchedEvent.java`** / **`SshSessionStatusEvent.java`**: UI 状态同步的核心脉搏。

### 4.4 SSH/SFTP 通信与终端渲染核心 (`com.jgl.bovinishell.ssh`)
- **`SshService.java`**: 基于 Apache MINA SSHD 封装的核心网络服务，处理 TCP 握手、RSA/ED25519 密钥认证、心跳检测与会话重连。
- **`JediTerminalWidget.java`**: 集成 JetBrains JediTerm 的跨框架终端渲染组件，处理 Terminal 像素重绘、Shell 交互。
- **`SftpBrowserWidget.java`**: 重构后的 SFTP 远程文件浏览器组件（集成 TableView、面包屑地址栏、智能防截断布局与抗抖动交互）。

### 4.5 架构重构级三类统一异常体系 (`com.jgl.bovinishell.exception`)
基于 15 年架构师范式重构的结构化异常体系（`ProgramException`, `ServerException`, `OtherException`），辅以 `ExceptionAlertUtils` 自动提取堆栈并提供遥测上报闭环。

### 4.6 视图控制器层 (`com.jgl.bovinishell.controller`)
- **`ExplorerPanelController.java`**: 左侧资源管理器控制器。彻底重构了 TreeCell 的自定义 HBox 渲染方案，解决了负外边距 (`margin`) 与图标缩放时的截断 (`...`) 问题。
- **`NotificationPanelController.java`**: 全新引入的全局通知中心，采用 ListView 与自定义 ListCell 渲染，实现了严格的 1px 间距控制与 Hover 态抗抖动边框。

### 4.7 矢量 SVG 图标加载与解析引擎 (`com.jgl.bovinishell.ui.icon`)
- **`SvgResourceLoader.java`**: 图标资源加载器，优先查找当前选中的主题图标，降级查找内置图标。
- **`CompositeSvgLoader.java`**: 组合设计模式下的 SVG 加载器。
- **`ClasspathSvgLoader.java` / `PluginSvgLoader.java`**: 分别支持 Classpath 内置与外部 Jar 插件中的 SVG 加载。
- **`SvgParser.java` / `SvgPathData.java`**: 自研极轻量级 SVG XML 解析引擎，提取 `<path d="...">` 渲染为 JavaFX `SVGPath` 节点，是系统实现极简 UI 和可变色图标（如 Hover 状态高亮）的基础支撑。

### 4.8 通用基础工具库 (`com.jgl.bovinishell.utils`)
- **`ThemeUtils.java`**: 向 Scene 或 DialogPane 注入基础样式与动态主题 CSS 的核心注入器。
- **`I18nUtils.java` / `MergedResourceBundle.java`**: 支持多 ResourceBundle 动态合并的国际化多语言工具。
- **`ToastUtils.java`**: 屏幕角落非阻塞 Toast 提示框，与全局通知面板互补。
- **`BCSecurityInitializer.java`**: BouncyCastle 密码学 Provider 初始化注册器。

### 4.9 插件生态与微核框架 (`com.jgl.bovinishell.plugin`)
- **`MockPluginMarketService.java`**: 插件市场数据服务，为未来的插件化生态提供接入点。
- **`LanguageExtensionPoint.java`**: 多语言扩展点接口。
- **`ThemeExtensionPoint.java`**: 允许通过第三方插件提供自定义 CSS 深浅主题扩展。

### 4.10 AI 大模型通信与代理引擎 (`com.jgl.bovinishell.core.ai`)
本模块是支撑终端智能化（NL2Cmd、上下文诊断等）的底层大脑，负责屏蔽多云端厂商异构协议，提供高度容错与敏捷的网络通信枢纽：
- **`LLMClient.java` / `DefaultLLMClient.java`**: 统一的大模型客户端实现。内置双轨解析引擎，无缝兼容标准 OpenAI 协议（含 Nvidia Nemotron、Ollama 等）与 Google Gemini 特化协议（`contents/parts`）。支持通过异步 Server-Sent Events (SSE) 协议完成极低延迟的流式渲染，并自动向模型注入运维系统级指令 (System Prompt)。
- **智能代理调度与动态超时控制**: 深度结合自研的 `AiProxyUtils`，能够动态感知用户的代理状态切换（支持透明转发 HTTP/SOCKS5 协议），并在不重启应用的前提下即刻热重载 `HttpClient` 会话。针对拥有超长推理时间的大规模模型（如 `nemotron-3-super-120b`），实装了自适应的异步长连接等待机制（如针对测试场景 30s+ 的 timeout 控制），彻底根除因首字延迟 (TTFT) 过长造成的连接截断异常。

### 4.11 软件授权与设备绑定体系 (License & Activation Mechanism)
为了应对不同网络环境并保障软件防盗版体系的安全性，BoviniShell 构建了一套兼顾“云端校验”与“彻底离线”的混合激活认证架构。
全链路核心流转机制如下：
1. **预签发授权码 (Pre-issue Auth Code)**：服务端仅生成一串记录于 `eum_app_license` 数据库中但未包含设备指纹的简短授权码，并将此码分发给用户。
2. **设备上报与后台绑定 (Machine Binding)**：用户在客户端页面点击“申请”跳转至授权系统，或管理员在后台将用户终端的 `machineId` (机器硬件指纹) 录入 `eum_app_license_machine` 进行绑定映射。
3. **在线换取离线证书 (Online Activation)**：客户端（`SettingsLicenseController`）将用户填写的简短授权码与本机的 `machineId` 一起通过 `/app/device/activate` 接口异步 POST 发送给后端。
4. **实时私钥签发 (Dynamic JWT Issuance)**：服务端校验绑定关系通过后，利用服务端隐秘的 RSA 私钥，将原授权信息连同 `machineId` 一并压入 JWT 中进行签名，下发专属的 `jwtToken`。
5. **离线校验与持久化 (Offline Verification)**：客户端接收到这串包含本机指纹的 JWT 后，通过内置的 `LicenseManager` 配合硬编码的 Base64 RSA 公钥完成验签，比对 JWT 内部的机器码是否与当前物理机相符，最终保存至本地。从此，软件无需联网即可自我进行强特征离线授权校验。

---

## 5. 重构：三类统一异常处理规范

系统建立了三类结构化异常架构，彻底禁止死吞异常或直接抛出未处理的 `RuntimeException`：

```text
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
**开发规范：** 任何底层 SSH 或 IO 操作失败，必须抛出 `ServerException` 或 `ProgramException`，由顶层统一拦截并转化为美观的故障弹窗与通知面板流。

---

## 6. 设计系统与现代化 UI 范式

BoviniShell 采用面向现代 IDE 的两套系统级设计规范（Light Mode & Dark Mode），基于极简纯平 (Flat Design Architecture) 与高对比度可读性原则，彻底抛弃了 JavaFX Modena 默认的 3D 凸起渐变、灰内阴影线与青色选择条渗色伪影。

### 6.1 抗抖动布局引擎与极简 CSS (Anti-Jitter Layout Engine)

针对 JavaFX 中常见的“悬停抖动（Hover Jitter）”痛点，架构组制定并全面应用了严苛的 CSS 约束规范：

- **透明边框预占位技术 (Pre-allocated Transparent Borders)**：
  所有的 `TreeCell` (资源管理器)、`ListCell` (通知中心与下拉框)、`ComboBox` 必须在基础状态 (`base state`) 下分配 `1px solid transparent` 边框（深色模式下通过基础灰色如 `#393b40` 占位）。
- **强制盒模型锁定 (`!important` Locking)**：
  在 `:hover` 与 `:focused` 伪类中，严禁修改 `padding` 或 `border-width`。我们通过全局覆盖：
  ```css
  -fx-border-width: 1px !important;
  -fx-background-insets: 0 !important;
  -fx-border-insets: 0 !important;
  -fx-padding: 0 !important;
  ```
  锁定物理渲染体积，使状态切换仅发生颜色的重绘，实现了**100% 像素级无缝平滑交互**。

### 6.2 智能通知与右侧抽屉体系 (Smart Notification Drawer)

为了改善传统弹窗打断工作流的问题，引入了非阻塞式的通知抽屉（`NotificationPanel`）：
- **全状态生命周期追踪**：SSH 连接成功、认证失败、连接断开均会发送 `NewNotificationEvent`。
- **UI 细节打磨**：通知项上下左右通过负边距（`-1px`）或显式的内边距实现了完美排列，默认消除灰色描边，仅在鼠标悬停时激活高亮亮边，且左右亮边距离容器两侧精准保留 `1px` 安全区。

### 6.3 极简全局滚动条规范 (Minimalist Global Scrollbar)

为了达成 UI 视觉语言的绝对统一并对标终端 (`Terminal`) 极简的设计美学，应用内的所有 JavaFX 原生滚动条（包含且不限于左侧 SFTP 面板、底部命令编辑器、右侧通知抽屉等）均严格遵循以下定制化规范：
- **极细轨道设计**：全局强制设定滚动条物理宽度（或高度）为极薄的 `6px`，彻底摒弃传统 JavaFX `12px` 的臃肿轨道。
- **隐藏步进按键**：通过宽高 `0`、`padding: 0` 以及 `shape` 擦除处理，将滚动条两端的步进箭头与按钮完全隐藏。
- **半透明纤细滑块**：滑块采用 `radius: 3` 与 `insets: 1` 配合，使得实际可见像素宽度仅为极致细腻的 `4px`，并结合带有 Alpha 透明通道的颜色 (`rgba(160, 160, 160, 0.7)`) 优雅地悬浮于内容之上，带来近似系统原生的现代隐形滚动条交互体验。

### 6.4 侧边栏及顶栏功能图标的极致视觉与交互对齐
### 6.4 侧边栏及顶栏功能图标的极致视觉与交互对齐

针对分布于系统界面不同边缘（如右上角顶栏的“更多”、右下角侧边栏的“通知/设置”）的功能图标，本系统实施了极其严苛的像素级对齐方案，彻底消灭了默认组件排版中常见的毫厘级错位与视觉污染：
- **容器硬约束与中轴线对齐**：放弃依赖 `HBox`/`VBox` 的内边距机制，而是强制将所有挂载于边缘的功能按钮统一包裹在宽度锁死的 `StackPane (36px)` 或对应尺寸约束的列中。该设计确保了无论是顶部操作栏还是右侧边栏，所有图标块的视觉中心点均能保证 100% 落在同一条绝对的垂直基准线上。
- **底层残影及蓝色焦点边框（亮边）根除**：由于 JavaFX 默认的 Modena 主题在构建 `<Button>` 时，不仅引入了复杂的阴影涂层填充背景，还在聚焦（Focus）或点击时伴随突兀的蓝色亮边。为了达成清爽的悬停响应，我们显式声明了 `focusTraversable="false"` 以禁用焦点亮边，并回归了 `0 insets` 内边距纯净的 `.icon-button` 样式类。这保证了鼠标悬停时只会浮现出精准的 `28x28` 极简方型半透明灰色背景，而不会有任何底层轮廓泄露。
- **Tooltip（悬浮提示）的动态几何修正偏移量**：传统 Tooltip 根据控件边缘基准（`getMinX`）计算悬浮位置，这在面临不同内边距 (`insets`) 设定的按钮时，会产生数个像素的水平偏移漂移误差。为此，我们对底层的 `TooltipUtils.java` 引擎进行了几何代数级的重构，支持通过 `xOffset` 传入特定的动态反向补偿值（如针对无内边距的图标传入 `-4`），成功消解了系统误差，使所有悬浮提示框也同样达到了完全完美的纵向绝对对齐。

### 6.5 macOS 原生外观与红绿灯 (Traffic Lights) 逆向坐标系补偿

为了在 macOS 下实现沉浸式的一体化无边框设计（全透标题栏）并彻底解决 JavaFX 与原生 AppKit 窗口事件循环的冲突，本系统在 `MacWindowHacker` 模块中落地了极其深入的 Objective-C 底层桥接与坐标系逆向调和方案：

- **深色模式强制接管与动态切换**：
  通过 JNA 动态发送 `objc_msgSend`，绕过 JavaFX 固化的 Window Context，强制改写底层 `NSWindow` 的 `appearance` 属性，实现了与内置深浅 CSS 主题的毫秒级同步无缝热切换。
- **透明沉浸式标题栏与深浅 Token 语义化**：
  利用原生调用启用 `NSWindowStyleMaskFullSizeContentView` 允许画布延展至标题栏区域，并将 `titlebarAppearsTransparent` 置为 `YES`。这使我们的深浅 Token（浅色主背景 `#f7f8fa` / 深色 `#1e1f22`）能够全屏铺满，不留任何原生边框死角。
- **红绿灯逆向坐标系防抖隔离 (Inverse Kinematics Isolation)**：
  针对全屏切换、退出全屏以及鼠标悬停顶部时，系统 AppKit 事件循环强制重置标题栏坐标（导致红绿灯抽搐、闪烁、下坠撕裂）的顽疾，我们摒弃了传统的“高频事件覆盖（Tick Overriding）”对抗模式，首创了基于**视界隔离**的设计哲学：
  1. **层级剥离与专属包裹**：利用 `NSView` 动态创建独立的透明 Wrapper 容器视图，将原生的 `_NSThemeCloseWidget`、`_NSThemeWidget` 等标准红绿灯按钮强制 `removeFromSuperview` 并吸纳挂载到专属的隔离容器中。
  2. **逆向偏差对消 (Negative boundsOrigin Shift)**：彻底放弃对标准 `frame` 几何体位置的强行控制权，任由系统在全屏或悬停时修改外层标题栏的布局。我们转而利用 Cocoa 视图底层特性的 `setBoundsOrigin:` 向内部注入一段**方向绝对相反、数值精准相抵的位移偏差**。
  3. **屏幕绝对物理静止**：当 AppKit 的原生布局逻辑试图将界面重组或下压偏移时，由于 Wrapper 内容的原点被我们逆向抬升，其在物理屏幕上的绝对渲染坐标得以完美对消，彻底实现了全生命周期内红绿灯的像素级静止与无暇融合。
- **开发态应用标识定制**：在 Maven 的 `javafx:run` 启动流程中，通过注入 `-Xdock:name=BoviniShell` 与特调的 `.icns` 参数，确保在无需打包的研发形态下，Dock 栏与菜单栏依然维持纯正的原生桌面应用形态。

---

## 7. 构建、打包与部署规范

### 7.1 本地编译
```bash
# 选用 Java 21 环境进行 Maven 编译
JAVA_HOME=$(/usr/libexec/java_home -v 21) mvn clean compile
```

### 7.2 打包与运行
```bash
# 编译打包二进制 Jar
JAVA_HOME=$(/usr/libexec/java_home -v 21) mvn clean package

# 启动应用
java -jar target/BoviniShell-2.2.0-RELEASE.jar
```

### 7.3 GitHub Actions 云端全自动跨平台构建 (CI/CD Pipeline)

本项目已配置基于 `jpackage` 的高阶原生打包工作流 (`build-release.yml`)。它能够将应用及自带的 Java 21 运行时环境深度裁剪并直接打包为各操作系统的**原生免依赖安装包**。

工作流会在云端矩阵并发执行，一次性输出以下三种操作系统的原生发行版，并自动上传至 GitHub Releases：
- **macOS (`macos-latest`)**: 生成带有自定义 `.icns` 图标的原生 `.dmg` 挂载镜像包。
- **Windows (`windows-latest`)**: 生成原生 `.exe` 独立安装程序，自带开始菜单与桌面快捷方式。
- **Linux (`ubuntu-latest`)**: 一次性生成适用于 Debian/Ubuntu 的 `.deb` 包，适用于 RedHat/CentOS 的 `.rpm` 包，以及免安装的绿色版 `.tar.gz`。

**触发规则 (Trigger Rules)**：
为避免每次 Commit 频繁耗尽 GitHub Free 账号的 macOS 编译时间额度（消耗为 Linux 的 10 倍），流水线配置为 **“严格按需触发”**：

1. **自动触发（生产环境发版）**：
   开发与测试完成后，在本地打上 `v*` (例如 `v2.2.0`) 的 Git 标签并推送到远端，即可自动拉起构建并创建一个名为 `Release v2.2.0` 的正式发行版。
   ```bash
   git tag v2.2.0
   git push origin v2.2.0
   ```
2. **手动触发（测试与内测发版）**：
   进入 GitHub 顶部的 **Actions** 面板，选择 `Build Native Apps (macOS, Windows & Linux)`，点击 **Run workflow** 即可从任意分支手动触发。自动生成的 Release 名称格式为 `Build #123`，并自动标记为 Pre-release 状态。

#### ⚠️ 原生打包环境的重启架构 (Native Restart Engine)
由于通过 `jpackage` 分发的应用不再依赖系统全局安装的 `java -jar`，而是由底层 C++ Launcher 直接唤起，这就导致应用内部（如切换主题、切换语言时）发起的传统 `java` 重启失效。
为此，BoviniShell 引入了智能进程识别与原生重启机制：
1. **智能探测**: 基于 Java 9+ `ProcessHandle` 探测当前进程是被 `java` 裸启还是被 C++ Launcher 启动。
2. **macOS 安全重启**: 截取当前运行的 `.app` 绝对路径，利用系统底层的 `open -n "BoviniShell.app"` 发起重启，完美保留 Dock 栏图标不跳动，并且不丢失环境变量。
3. **Windows / Linux 强硬重启**: 精准定位自身的可执行文件路径（如 `BoviniShell.exe` 或 Linux 原生 ELF 文件），直接作为独立的新进程衍生启动，随后当前进程通过 `System.exit(0)` 安全退出。

### 7.4 用户本地数据存储目录
应用运行时数据与配置文件均妥善存储于用户 Home 目录下：
- **macOS / Linux**: `~/.bovinishell/`
- **Windows**: `C:\Users\<User>\.bovinishell\`

---

## 8. AI 助手与智能化运维 (AI Assistant & Intelligent Operations)

BoviniShell 深度集成了智能化大模型能力（BYOK, Bring Your Own Key），提供上下文感知的自然语言运维助手，极大降低了 Linux 运维门槛并提高了排障效率。

### 8.1 智能命令生成 (NL2Cmd)
- **快捷唤醒**: 在任何终端页面按下全局快捷键 `Ctrl+K`，即可呼出悬浮的 AI 命令调色板（Command Palette）。
- **自然语言转命令**: 输入你想要执行的操作（如“查找当前目录下大于 100M 的日志文件”），AI 会自动生成精准的 Bash 命令。
- **一键注入终端**: 按下 Enter 键，生成的命令将安全、无缝地自动注入到当前活跃的 SSH 终端中，无需繁琐的复制粘贴。

### 8.2 上下文感知 AI 侧边栏 (Context-Aware AI Sidebar)
- **纯黑沉浸式 UI**: 点击最右侧工具栏的 `✦` (AI) 图标，即可平滑展开 AI 助手侧边栏。侧边栏采用了与全局通知/系统信息面板完全一致的极简卡片风格（`notification-panel`），并自动应用抗抖动布局引擎，无缝融合系统主题。
- **动态可拖拽分屏**: 侧边栏内部基于 `SplitPane` 进行了布局重构，将聊天历史记录和底部输入区域完美分离。默认状态下输入区精简为底部高度的四分之一，并允许用户自由拖拽调节，结合与终端一致的极简纤细滚动条设计，极大提升了大量内容输出时的阅读体验。
- **多轮流式对话**: 基于 Server-Sent Events (SSE) 协议实现的流式响应输出，支持多轮对话上下文交互。底层复用 `DefaultLLMClient` 以非阻塞的方式进行网络通信。

### 8.3 终端右键智能诊断 (Terminal Context Diagnosis)
- **划词解释**: 在终端中选中文本（如报错堆栈），右键点击选择「✦ 用 AI 解释选中内容」。
- **全屏分析**: 右键点击终端空白处，选择「✦ 用 AI 分析当前屏幕输出」，自动读取缓冲区最近的内容。
- **事件总线联动**: 这类诊断操作会通过底层事件驱动架构发出 `AiExplainEvent`，系统将自动唤起 AI 侧边栏，并将上下文传递给模型进行根因分析与修复建议的输出。

### 8.4 终端错误流被动监听与智能提示 (Terminal Error Interception)
- **无侵入流旁路监听**: 在底层的 SSH 通信管道 (`SshTtyConnector`) 注入旁路读取钩子，实时且完全无侵入地读取终端字节输出流。
- **本地极简特征正则引擎**: 配备完全本地运行的轻量级正则匹配器。结合基于服务器 IP 隔离的环形缓冲池（RingBuffer / 滑动窗口），能够实时捕捉特征错误（如 `Exception`, `Error`, `Traceback`, `command not found` 等），并自带 5 秒的节流限频（Throttling）防刷屏轰炸机制。
- **主动式气泡关怀卡片**: 当底层拦截到报错后，立刻通过 `EventBus` 广播错误事件。当 AI 侧边栏处于连接状态时，聊天信息流中会自动插入一张非阻塞式的“💡 发现终端异常”建议卡片。用户仅需点击【分析并解决】按钮，系统即可将精准截获的上下游错误上下文打包投递给大模型。这一机制巧妙地兼顾了 AI 的主动智能化体验，同时杜绝了全自动化长连接分析所带来的不必要 Token 成本与资源浪费。

---
*BoviniShell 开发团队 架构委员会 保留所有权利。*
