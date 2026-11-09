# BoviniShell

<div align="center">

```
  ____             _       _ ____  _          _ _ 
 | __ )  _____   _(_)_ __ (_) ___|| |__   ___| | |
 |  _ \ / _ \ \ / / | '_ \| \___ \| '_ \ / _ \ | |
 | |_) | (_) \ V /| | | | | |___) | | | |  __/ | |
 |____/ \___/ \_/ |_|_| |_|_|____/|_| |_|\___|_|_|
```

**面向未来与云原生时代的现代跨平台桌面运维终端与 AI 运维协同工作台**

[![JDK Version](https://img.shields.io/badge/Java-21%20LTS-orange.svg?style=flat-square&logo=openjdk)](https://openjdk.org/projects/jdk/21/)
[![UI Framework](https://img.shields.io/badge/UI-Swing%20%2B%20FlatLaf%203.7.1-blue.svg?style=flat-square)](https://www.formdev.com/flatlaf/)
[![Terminal Engine](https://img.shields.io/badge/Terminal-JetBrains%20JediTerm%203.73-green.svg?style=flat-square)](https://github.com/JetBrains/jediterm)
[![Pty Engine](https://img.shields.io/badge/Pty-JetBrains%20Pty4J%200.13.13-informational.svg?style=flat-square)](https://github.com/JetBrains/pty4j)
[![SSH Protocol](https://img.shields.io/badge/SSH-Apache%20MINA%20SSHD%202.20.1-red.svg?style=flat-square)](https://mina.apache.org/sshd-project/)
[![E2EE Sync](https://img.shields.io/badge/Sync-Serverless%20E2EE%20Vault-purple.svg?style=flat-square)](#51-零知识端到端加密无服务器云同步-e2ee-cloud-sync)
[![AI MCP Bus](https://img.shields.io/badge/AI%20Ops-Built--in%20MCP%202.0%20Server-teal.svg?style=flat-square)](#52-零依赖内置双模-mcp-服务总线与-ai-运维安全护栏)
[![License](https://img.shields.io/badge/License-Apache%202.0-lightgrey.svg?style=flat-square)](LICENSE)

[核心特性](#2-核心特性全景矩阵) • [技术架构](#4-系统总体分层架构拓扑) • [核心子系统](#5-核心子系统架构深度剖析) • [快速开始](#7-快速开始与跨平台分发构建) • [演进路线图](#8-架构师深度思考技术优化建议与演进路线图)

</div>

---

## 目录 (Table of Contents)

- [1. 项目定位与核心架构哲学](#1-项目定位与核心架构哲学)
- [2. 核心特性全景矩阵](#2-核心特性全景矩阵)
- [3. 现代化技术栈矩阵](#3-现代化技术栈矩阵)
- [4. 系统总体分层架构拓扑](#4-系统总体分层架构拓扑)
- [5. 核心子系统架构深度剖析](#5-核心子系统架构深度剖析)
  - [5.1 零知识端到端加密无服务器云同步 (E2EE Cloud Sync)](#51-零知识端到端加密无服务器云同步-e2ee-cloud-sync)
  - [5.2 零依赖内置双模 MCP 服务总线与 AI 运维安全护栏](#52-零依赖内置双模-mcp-服务总线与-ai-运维安全护栏)
  - [5.3 高并发连接池化与多级 ProxyJump / 端口转发隧道](#53-高并发连接池化与多级-proxyjump--端口转发隧道)
  - [5.4 光标跟随式终端智能补全与关键字语义着色引擎](#54-光标跟随式终端智能补全与关键字语义着色引擎)
  - [5.5 终端平铺网格排版与微透水晶玻璃区域壁纸渲染管线](#55-终端平铺网格排版与微透水晶玻璃区域壁纸渲染管线)
  - [5.6 动静分离生命周期与 WindowBuilder 双向可视化设计](#56-动静分离生命周期与-windowbuilder-双向可视化设计)
- [6. 工程包结构全景索引](#6-工程包结构全景索引)
- [7. 快速开始与跨平台分发构建](#7-快速开始与跨平台分发构建)
- [8. 架构师深度思考：技术优化建议与演进路线图](#8-架构师深度思考技术优化建议与演进路线图)

---

## 1. 项目定位与核心架构哲学

`BoviniShell` 是一款面向未来、基于 **Java 21 LTS + Swing + FlatLaf** 构建的跨平台（macOS / Windows / Linux）现代化桌面运维终端与 AI 运维协同工作台。

在当今桌面终端被 Electron 与 Web 技术栈广泛占据、动辄吞噬数 G 内存与高延迟进程通信的背景下，BoviniShell 坚持走**极致性能原生桌面道路**：基于现代 Java 21 虚拟线程 (Virtual Threads) 与高性能 NIO2 异步网络底座，结合 JetBrains 工业级 JediTerm 终端模拟引擎与 FlatLaf 现代化质感设计，在**毫秒级冷启动与 60~90MB 基础内存开销**的前提下，为开发者与 SRE 工程师交付媲美操作系统原生品质的高效交互体验。

### 核心架构原则

```
              ┌─────────────────────────────────────────────────────────┐
              │             BoviniShell 核心架构六大支柱                │
              └─────────────────────────────────────────────────────────┘
                   │                  │                   │
  ┌────────────────┴────────┐ ┌───────┴──────────────┐ ┌──┴─────────────────────────┐
  │ ① 高吞吐 NIO2 连接池化  │ │ ② 零新增依赖纵深安全 │ │ ③ 零知识端到端加密云同步    │
  │ 单例共享底层 SSH 传输   │ │ JDK 原生密码学与 HTTP│ │ 纯私有无服务器直连 6 大存储 │
  └─────────────────────────┘ └──────────────────────┘ └─────────────────────────────┘
                   │                  │                   │
  ┌────────────────┴────────┐ ┌───────┴──────────────┐ ┌──┴─────────────────────────┐
  │ ④ 双模 MCP 服务总线     │ │ ⑤ 动静分离设计器适配 │ │ ⑥ 微透水晶玻璃拟物化管线   │
  │ 内置 AI 协同与三级护栏  │ │ 100% WindowBuilder 拖拽│ │ 全域 5 大区域独立壁纸与渗透 │
  └─────────────────────────┘ └──────────────────────┘ └─────────────────────────────┘
```

1. **高吞吐 NIO2 连接池化 (High-Throughput Connection Pooling)**：彻底摒弃“一会话一客户端”的冗余模型，由全局 `SshClientManager` 驱动底层 Apache MINA SSHD，单机开启数十个会话时共享 NIO Selector 与线程组，将系统开销降至极限。
2. **零新增依赖与纵深安全防护 (Zero-Dependency & Defense-in-Depth)**：深度榨取 JDK 21 原生密码学体系（PBKDF2-HMAC-SHA256、AES-256-GCM、AAD 附加认证数据绑定）与内置轻量 HTTP 服务器；在本地持久化与网络传输层面构建零信任防线，杜绝供应链依赖膨胀。
3. **零知识无服务器云同步 (Zero-Knowledge E2EE Serverless Sync)**：无需部署任何中心化后端，支持直连 GitHub/Gitee Gist、私有 Git 仓库、标准 WebDAV 与本地云盘（iCloud Drive / OneDrive），敏感凭据与跨机 SSH 私钥通过 0600 POSIX 严格权限与路径自适应重写无损流转。
4. **内置双模 MCP 协议总线与 AI 运维协同 (Native Dual-Mode MCP Bus & AI Ops)**：原生支持模型上下文协议（Model Context Protocol, MCP 2.0），内置基于 JDK 21 原生套件的 JSON-RPC 2.0 双模（Streamable HTTP 与 SSE）服务端与客户端，向外部大模型（如 Claude Desktop / Cursor / 自定义 Agent）安全暴露 8 大核心运维 Tools 与 4 类只读 Resources，并构筑三级安全拦截网关。
5. **动静分离生命周期与 WindowBuilder 兼容规范 (Clean View Lifecycle)**：全量 UI 面板严格落地 `initComponents()`（声明式纯组件树）、`initData()`（设计时 Mock 与数据绑定）与 `initEvents()`（响应式解耦）的三段式生命周期，100% 适配 **Eclipse WindowBuilder Editor** 双向可视化拖拽。
6. **微透水晶玻璃拟物化设计与全景区域壁纸渲染 (Modern Crystal Glass & Area Wallpaper Engine)**：支持全场景 5 大核心工作区独立壁纸定制与微透水晶玻璃质感，提供 1:1 交互式微缩布局视口、磨砂半透明融合与智能自适应文本选区高亮色。

---

## 2. 核心特性全景矩阵

| 功能维度 | 核心能力清单 | 架构与技术亮点 |
| :--- | :--- | :--- |
| **现代终端体验** | • 工业级终端模拟<br>• 本地伪终端支持<br>• 光标跟随式内联自动补全<br>• 日志关键字语义着色<br>• 多终端平铺网格分屏<br>• 多终端实时键盘广播<br>• 断线悬浮胶囊一键原地重连 | • JetBrains JediTerm Swing 原生渲染引擎<br>• Pty4J 原生驱动（macOS/Linux `/dev/ptmx`，Windows `ConPTY`）<br>• 历史记录 + 指令库 + 60+ Linux/K8s/Docker 词典三层补全，零夺焦水晶玻璃浮窗<br>• 256 行有界 LRU 语义语法高亮缓存（ERROR/WARN/INFO/IP/URL）<br>• 1x1, 1x2, 2x1, 2x2 网格分屏，卡片拖拽动态互换与全景壁纸透通<br>• `BroadcastAwareTtyConnector` 捕获键盘、IME 与粘贴流无损广播<br>• 断线保留历史屏幕上下文，Enter/Space 防抖原地重连 |
| **网络穿透与传输** | • Apache MINA SSHD 连接池<br>• 多级 SSH 跳板机 (ProxyJump)<br>• 可视化端口转发隧道<br>• 双栏图形化 SFTP 文件系统 | • 全局单例 NIO 线程池，会话断开不销毁底层传输通道<br>• 最高支持 5 级级联 ProxyJump，内置环路与自引用阻断<br>• 本地转发 (`-L`)、远程转发 (`-R`) 与动态 SOCKS5 代理 (`-D`) 可视化启停与监控<br>• 本地文件系统 + 远程主机并排双视窗，拖拽互传、chmod 权限变更与批量删除 |
| **零知识云同步** | • 无服务器端到端加密 (E2EE)<br>• 6 大存储后端驱动<br>• 跨机 SSH 私钥自动打包与重映射<br>• 本地防丢安全还原点<br>• 三路冲突智能检测与合并 | • PBKDF2-HMAC-SHA256 (210,000次迭代) + GZIP + AES-256-GCM + AAD 防篡改信封<br>• GitHub Gist、Gitee Gist、GitHub Repo、Gitee Repo、标准 WebDAV、本地云盘（iCloud / OneDrive）<br>• 随快照打包私钥并落盘至 `synced-keys`（强制 0600 POSIX 权限），自适应重写引用<br>• 同步前自动生成 `sync-backups` 滚动备份 (保留最近 5 份)，支持一键回滚<br>• 基于规范化 SHA256 指纹的三路状态机与可视化冲突决策弹窗 |
| **AI 运维协同** | • 原生内置双模 MCP 服务总线<br>• 8 大核心运维 Tools<br>• 4 类动态只读 Resources<br>• 三级安全护栏网关<br>• 实时流式 MCP 审计面板 | • 零新增依赖，基于 JDK 21 原生 HttpServer 实现 Streamable HTTP 与 SSE 双传输模式<br>• 会话管理、后台命令静默执行、活动终端指令注入、屏幕读取、指标采集与 SFTP 调度<br>• 暴露活动会话、终端屏幕快照、指标与历史记录等安全资源，提供诊断 Prompt<br>• 只读观察 (READ_ONLY)、协同审批 (GUARDED) 与自动托管 (AUTO_APPROVE) 三态，高危命令强拦截<br>• 侧边栏独立抽屉实时展示 AI 工具调用与审批卡片 |
| **视觉美学与拟物** | • FlatLaf 现代双主题<br>• 全场景 5 大核心区域壁纸<br>• 微透水晶玻璃拟物风<br>• 1:1 微缩交互布局选图器<br>• 智能自适应终端选区 | • 深色（FlatMacDarkLaf）与浅色（FlatMacLightLaf）无缝热切换，macOS 红绿灯自适应<br>• 终端区、资源管理器/云同步区、SFTP区、状态栏、顶栏独立背景图与透明度定制<br>• 半透明微磨砂底色、高质感边缘高光边框与圆角阴影立体融合<br>• 设置中心支持空间方位微缩视口拖拽与右侧照片即时预览<br>• 基于相对感知亮度 (Luminance) 自动反转选区文字前景色 |
| **数据生态与安全** | • 第三方客户端全格式配置迁移<br>• 本地敏感凭据 AES-GCM 保护<br>• 危险命令安全拦截管道<br>• 应用内无感增量自动更新 | • 支持导入导出 Xshell、FinalShell、MobaXterm、Termius 与 OpenSSH `~/.ssh/config`<br>• 主机密码、私钥口令与同步凭据本地统一由 `PasswordCrypto` 强加密落盘<br>• `DangerousCommandFilter` 在指令执行层硬拦截 `rm -rf /`、`mkfs`、`dd` 等高危操作<br>• 基于 GitHub Releases 的版本检测与一键增量升级通道 |

---

## 3. 现代化技术栈矩阵

项目严格控制依赖数量，坚持**优先使用 JDK 原生体系与工业级成熟基础设施**的选型标准：

```
                          ┌────────────────────────────┐
                          │   BoviniShell 技术全景栈   │
                          └─────────────┬──────────────┘
                                        │
     ┌──────────────────┬───────────────┴──────────────┬──────────────────┐
     ▼                  ▼                              ▼                  ▼
【运行时与核心底座】    【UI 渲染与终端体系】          【通信传输与网络】    【密码学与持久化】
• Java 21 LTS          • Swing (Java 原生)            • Apache MINA SSHD • JDK 21 JCE (AES-GCM)
• Google Guice 7.0.0   • FlatLaf 3.7.1                • Pty4J 0.13.13    • BouncyCastle 1.86
• Guava 33.4.0         • FlatLaf Extras (SVG)         • JDK HttpClient   • Google Gson 2.10.1
• JDK Virtual Threads  • JetBrains JediTerm 3.73      • JDK HttpServer   • Logback 1.6.6
```

| 层次 / 领域 | 核心组件 / 技术选型 | 版本 | 架构选型理由与技术价值 |
| :--- | :--- | :--- | :--- |
| **核心运行时** | **OpenJDK (Temurin)** | `21 LTS` | 采用 Java 21 现代特性（虚拟线程、模式匹配、Switch 表达式、强封装），作为编译与运行基准。 |
| **依赖注入容器** | **Google Guice** | `7.0.0` | 轻量级依赖注入与生命周期管理，基于 `Multibinder` 实现云同步提供者与 MCP 工具插件化装配。 |
| **UI 表现层** | **Swing + FlatLaf** | `3.7.1` | 现代跨平台 Look & Feel；深度适配 macOS 沉浸式标题栏（`apple.awt.fullWindowContent` 与 Cocoa 红绿灯）。 |
| **SVG 矢量渲染** | **FlatLaf Extras** | `3.7.1` | 原生矢量 SVG 图标实时栅格化解析，在高分屏（Retina / 4K）及窗口缩放下保持像素级锐利。 |
| **终端渲染引擎** | **JetBrains JediTerm** | `3.73` | JetBrains IDE 内置同款工业级 Swing 终端模拟器，支持完备的 VT100 / Xterm 转义序列与自适应颜色高亮。 |
| **本地伪终端驱动** | **JetBrains Pty4J** | `0.13.13`| 封装 macOS/Linux `/dev/ptmx` 与 Windows `ConPTY`，为本地 Shell 提供与原生控制台 100% 一致的体验。 |
| **SSH / SFTP 通信** | **Apache MINA SSHD** | `2.20.1` | 基于 Java NIO2 的高吞吐非阻塞 SSH 栈，支撑全局连接池、多级跳板机与端口转发隧道。 |
| **现代密码学库** | **Bouncy Castle** | `1.86` | 为 SSHD 提供工业级 Ed25519 (EdDSA) 密钥解析与数字签名支持，消除老旧库的 CVE 隐患。 |
| **端到端加密与安全** | **JDK 原生 JCE** | `JDK 21` | PBKDF2-HMAC-SHA256 (210,000次迭代) + AES-256-GCM + AAD 附加认证数据，零新增第三方依赖。 |
| **AI MCP 服务总线** | **JDK 原生 HttpServer** | `JDK 21` | 基于本地回环轻量 HTTP 服务，支持 Streamable HTTP 与 SSE 双传输模式，零新增第三方依赖。 |
| **数据持久化** | **Google Gson** | `2.10.1` | 轻量级规范化 JSON 序列化/反序列化，支持配置快照的确定性 SHA256 排序与字段过滤。 |
| **原生系统互操作** | **JNA (Java Native Access)** | `5.14.0` | 与底层 AppKit / Objective-C Runtime 高保真交互，精准调优窗口阴影与深浅模式状态。 |
| **拼音搜索支持** | **Pinyin4j** | `2.5.1` | 支持拼音首字母与全拼模糊检索，自动提取字符生成多色头像徽标。 |
| **日志记录** | **SLF4J + Logback** | `1.6.6` | 异步文件滚动日志记录，杜绝 I/O 阻塞主事件分发线程 (EDT)。 |

---

## 4. 系统总体分层架构拓扑

BoviniShell 采用严谨的分层解耦拓扑体系，各层之间单向依赖，核心交互通过领域事件总线（`EventBusManager`）与 Guice 依赖注入契约驱动：

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                              1. 视图与交互层 (Presentation Layer)                      │
│   MainWindow · FarLeftBarPanel (左侧停靠栏) · FarRightBarPanel (右侧抽屉栏) · TopBarPanel  │
│   ExplorerPanel · CloudSyncSidePanel · SftpPanelWrapper (双栏浏览器) · CommandEditorPanel  │
│   SwingTerminalPanel (JediTerm 封装) · TerminalAreaController · SystemInfoPanel        │
│   Dialogs (NewSession, PortForward, CloudSyncConflict, Settings, KeyManager, Update)   │
│   Renderer: AreaWallpaperRenderer (5大区域) · DialogWallpaperSupport (微透水晶玻璃态)  │
└───────────────────────────────────────────┬────────────────────────────────────────────┘
                                            │ (事件订阅发布 / ViewModel 状态绑定)
                                            ▼
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                         2. 协作与微核总线层 (Microkernel & Bus Layer)                  │
│   AppContext (Guice 容器) · AppModule (Multibinder 依赖绑定) · AppExecutors (专用隔离池)  │
│   EventBusManager (无反射快速分发, 支持 Subscription 安全反注册与防泄漏)               │
│   EmbeddedMcpHttpServer (双模 MCP 2.0 服务端) · McpSecurityGateway (三级 AI 安全护栏)   │
│   CommandPipeline (安全指令管道: 危险命令拦截 -> 变量安全插值 -> 历史审计流)           │
└───────────────────────────────────────────┬────────────────────────────────────────────┘
                                            │ (服务编排与领域调用)
                                            ▼
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                          3. 业务领域与仓储层 (Domain & Service Layer)                  │
│   SessionHierarchyService · ConfigImportExportService · AutoUpdateService              │
│   CloudSyncService (三路智能状态机编排) · SyncSnapshotAssembler (确定性快照组装器)     │
│   Repositories: SessionRepository · ProjectRepository · CommandRepository · KeyRepo   │
│   Models: TerminalModel · SessionConfig · PortForwardRule · CloudSyncConfig · McpModel │
└───────────────────────────────────────────┬────────────────────────────────────────────┘
                                            │ (传输调度与存储落盘)
                                            ▼
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                      4. 基础设施与传输网络层 (Infrastructure & Transport)              │
│   ConnectionManager (连接抽象与状态机) · SshClientManager (全局单例 NIO 连接池)        │
│   SshService (多级 ProxyJump 跳板链桥接 · -L/-R/-D 端口转发隧道追踪) · SftpService     │
│   SyncVaultCrypto (PBKDF2 + AES-GCM + AAD) · PasswordCrypto (本地凭据保护)             │
│   CloudSyncProviders (GistProvider · GitRepoProvider · WebDavProvider · LocalProvider)│
│   JsonFileDataStorageService (原子性本地文件持久化 · sync-backups 滚动还原点管理)       │
└───────────────────────────────────────────┬────────────────────────────────────────────┘
                                            │ (Native 操作系统协议适配)
                                            ▼
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                        5. 操作系统与原生协议层 (OS & Native Layer)                     │
│   JetBrains JediTerm Core · Pty4J (macOS/Linux /dev/ptmx, Windows ConPTY)              │
│   Apache MINA SSHD (NIO2) · macOS AppKit / JNA Native Window · Local File System       │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

---

## 5. 核心子系统架构深度剖析

### 5.1 零知识端到端加密无服务器云同步 (E2EE Cloud Sync)

#### 零知识端到端加密体系
为了在不依赖任何自建中转后端的前提下实现跨设备协同，BoviniShell 创新性地构建了**零依赖端到端加密（E2EE）同步信封体系**。所有本地会话、密钥与脚本在离开发送端前均已完成强加密，存储平台（GitHub / Gitee / WebDAV 等）仅充当不可信的密文存储桶：

```
 明文配置快照 (JSON)
       │
       ▼
 1. 规范化字段排序与确定性过滤 ─────────► 计算 canonicalSha256 指纹
       │
       ▼
 2. GZIP 流式高速压缩 (大幅压降数据尺寸)
       │
       ▼
 3. PBKDF2-HMAC-SHA256 密钥衍生 ◄────── 用户主同步密码 + 16-byte CSPRNG 盐 (210,000次迭代)
       │ (导出 256-bit AES Key)
       ▼
 4. AES-256-GCM 认证加密 ◄───────────── 12-byte CSPRNG 随机 IV
       │
       ├─► 附加认证数据 (AAD 绑定): 协议版本 + 修订号(revision) + plainSha256
       ▼
 5. 生成 SyncVaultEnvelope (版本号 + salt + iv + gcmTag + ciphertext)
       │
       ▼
 推送至不可信无服务器后端 (GitHub Gist / Gitee / WebDAV / iCloud Drive)
```

- **认证附加数据防篡改 (AAD Binding)**：将信封协议版本、单调递增修订号（`revision`）及明文 SHA256 绑定至 GCM AAD 中。若攻击者试图篡改版本号或执行降级重放，GCM 解密将直接抛出 `AEADBadTagException`。
- **跨平台 SSH 私钥自适应重映射**：随快照安全打包私钥及同名 `.pub` 载荷；异机恢复时由 `SyncSnapshotAssembler` 自动提取至当前系统的受管目录 `~/.bovinishell/synced-keys`（macOS/Linux 下强制设为 `0600` POSIX 权限），并自动重写对应会话中的私钥绝对路径，彻底消除跨操作系统路径不一致问题。
- **本地防丢还原点 (Safety Restore Points)**：任何云端覆盖或合并执行前，系统自动在本地 `sync-backups/` 目录下生成滚动 ZIP 备份（默认保留最近 5 份），支持在左侧抽屉一键无损回滚。

#### 三路冲突智能检测与合并状态机
基于最后同步基准（`baseSha256`）、本地当前（`localSha256`）与云端拉取（`remoteSha256`）的三路指纹对比：
- **`IDLE` (数据一致)**：本地与云端指纹完全相同，幂等免传；
- **`LOCAL_AHEAD` (本地更新)**：仅本地修改，后台防抖自动推送；
- **`REMOTE_AHEAD` (云端更新)**：全新设备首次同步（本地仅默认空工作区）或仅云端修改，无冲突自动快速拉取应用；
- **`CONFLICT` (双端并发冲突)**：本地与云端均发生了独立修改，系统主动拦截并唤起 `CloudSyncConflictDialog` 决策弹窗，支持「智能合并 (`SMART_MERGE`)」、「保留本地并覆盖云端」或「保留云端并覆盖本地」三种策略。

---

### 5.2 零依赖内置双模 MCP 服务总线与 AI 运维安全护栏

BoviniShell 原生实现了 Anthropic 主导的 **模型上下文协议 (Model Context Protocol, MCP 2.0)**，让外部 AI 助手（如 Claude Desktop、Cursor、Cline、自研运维 Agent 等）能够无缝、安全地操控终端与监控环境：

```
 ┌──────────────────────┐         HTTP (Streamable / SSE)
 │  External AI Client  │ ◄─────────────────────────────────────┐
 │ (Claude Desktop / UI)│ ─────────────────────────────────┐    │
 └──────────────────────┘       JSON-RPC 2.0 (Bearer Auth) │    │
                                                           ▼    │
 ┌──────────────────────────────────────────────────────────────┴┴───┐
 │        EmbeddedMcpHttpServer (127.0.0.1:18080 · 双模传输)        │
 │   - /mcp (Streamable HTTP: POST / DELETE)                        │
 │   - /sse + /message (HTTP Server-Sent Events)                    │
 └─────────────────────────────────┬─────────────────────────────────┘
                                   │
                                   ▼
 ┌───────────────────────────────────────────────────────────────────┐
 │               McpSecurityGateway (三级 AI 安全护栏网关)            │
 │   - 模式 1: READ_ONLY (仅允许只读探测与指标查询)                  │
 │   - 模式 2: GUARDED   (弹窗审批: 允许执行 / 仅填入草稿 / 拒绝拦截) │
 │   - 模式 3: AUTO_APPROVE (自动托管执行)                           │
 │   - 硬防御线: DangerousCommandFilter (无条件拦截 rm -rf / 等高危) │
 └─────────────────────────────────┬─────────────────────────────────┘
                                   │ (Guice Multibinder 路由)
                                   ▼
 ┌───────────────────────────────────────────────────────────────────┐
 │                    8 大核心 MCP 运维 Tools                        │
 │  • bovini_list_sessions        • bovini_open_session              │
 │  • bovini_ssh_exec (静默执行)   • bovini_terminal_send (指令注入)  │
 │  • bovini_terminal_read (抓屏)  • bovini_get_metrics (监控指标)   │
 │  • bovini_sftp_operation       • bovini_open_remote_editor        │
 └───────────────────────────────────────────────────────────────────┘
```

1. **零新增依赖协议栈**：依托 JDK 21 原生 `com.sun.net.httpserver` 与现有 Gson，完整构建 JSON-RPC 2.0 调度器，严格绑定本机回环地址（`127.0.0.1`），支持 Bearer Header 与 URL Token 双重认证。
2. **三级安全审批网关**：
   - **只读模式 (READ_ONLY)**：仅开放服务器指标探测与只读资源读取，禁止一切命令下发；
   - **协同审批模式 (GUARDED - 默认)**：AI 尝试执行非只读指令时触发高质感决策弹窗，管理员可选择「直接放行」、「仅填入终端草稿（由人工确认后再按回车）」或「彻底拦截」；
   - **自动托管模式 (AUTO_APPROVE)**：适合受信实验环境，自动化连续调用；
   - **前置硬防御线 (`DangerousCommandFilter`)**：任何模式下均无条件拦截 `rm -rf /`、`mkfs`、`dd` 等破坏性指令。
3. **右侧流式审计抽屉 (`McpMonitorPanel`)**：主界面右侧边栏提供独立抽屉，实时流式更新工具调用流水、入参、耗时、审批状态与输出快照，支持一键启停服务与重新生成鉴权密钥。

---

### 5.3 高并发连接池化与多级 ProxyJump / 端口转发隧道

#### 全局共享 NIO 连接池 (`SshClientManager`)
针对传统终端工具“每个标签页维护一个独立 SSH Client 实例导致线程与内存暴涨”的弊端，BoviniShell 采用单例化共享池设计：
- 全局仅维护一个 `SshClient` 实例，由统一的有界 NIO2 线程池驱动所有活跃 Channel；
- 会话生命周期与底层传输完全解耦：关闭单个标签仅关闭对应的 SSH Session/Channel，底层的 Socket 轮询组常驻复用，避免频繁建立/销毁线程引发的 GC 抖动。

#### 递归多级 ProxyJump 跳板机与端口转发
对于复杂混合云或内网隔离网络：
- **ProxyJump 链路编排**：支持最高 5 级级联跳板机（A -> B -> C -> Target），内置自引用与环路检测机制；底层通过为上一级跳板动态分配本地回环端口创建 `LocalPortForwardingTracker`，建立透明的跨跳隧道。
- **三类隧道全生命周期管理**：
  - **本地转发 (`-L` / LOCAL)**：将本地端口映射至远端内网服务；
  - **远程转发 (`-R` / REMOTE)**：将内网端口反向暴露给远端公网；
  - **动态代理 (`-D` / DYNAMIC)**：在本地开启高性能 SOCKS5 代理隧道；
  - 随 SSH 会话建立自动拉起标记为 `autoStart` 的规则，并在断开时原子性注销与释放端口。

---

### 5.4 光标跟随式终端智能补全与关键字语义着色引擎

#### 光标跟随式三层内联补全
基于 JediTerm Swing 渲染流水线打造的光标跟随补全系统：
- **三层权重补全字典**：
  1. 第一层：本地执行历史库（`HistoryRepository`，高频优先）；
  2. 第二层：用户收藏的快捷脚本库（`CommandRepository`）；
  3. 第三层：内置 60+ 条高频 Linux / Docker / Kubernetes / Systemd / Git 常用排查命令词典。
- **微透水晶玻璃跟随浮窗**：浮窗严格贴合终端光标当前网格坐标（若靠底则自动向上翻转）；通过定制 `TerminalStarter` 精准拦截用户按键，在 vim / htop / less / tmux 等备用屏幕缓冲区（Alternate Screen Buffer）下自动静默，杜绝全屏编辑器中的视觉干扰与误触；
- **智能增量差量上屏**：精确前缀命中仅补齐剩余字节；大小写或模糊匹配自动发送 `0x7F` (DEL) 差量替换已输入词根；支持 Tab 一键采纳与方向键快速切换。

#### 关键字语义语法着色
在 `Graphics2DProxy.drawChars` 渲染层实现的零侵入日志语法高亮：
- 对默认前景色普通文本进行关键字正则匹配：`ERROR`/`Exception`/`FATAL`（珊瑚红）、`WARN`（琥珀橙）、`INFO`/`SUCCESS`（翡翠绿）、URL（亮海蓝）、IPv4:Port（紫罗兰）、日期时间戳（青蓝）；
- 自动绕过程序已自带的 ANSI 彩色转义序列与文本鼠标选区高亮，内部配备 256 条线程安全 LRU 行缓存，完全消除光标闪烁引发的重绘计算开销。

---

### 5.5 终端平铺网格排版与微透水晶玻璃区域壁纸渲染管线

#### 平铺网格与拖拽分屏
终端工作区不仅支持经典标签页模式，更原生支持多终端平铺（Tiled Mode）：
- 支持 1x1、1x2、2x1、2x2 及自定义平铺网格，实现多机运维一屏尽览；
- **卡片自由拖拽互换**：小卡片（`TerminalTileCard`）支持鼠标拖拽互换位置，并提供独立的右键上下文菜单；
- **多终端实时键盘广播**：`BroadcastAwareTtyConnector` 无感捕获键盘敲击、输入法 (IME) 上屏与粘贴事件，通过 `ThreadLocal` 防递归守卫分发至同文件夹下所有平铺终端，批量运维执行秒级生效。

#### 全场景区域壁纸与微透水晶玻璃设计
- **`AreaType` 独立区域壁纸体系**：系统将 UI 划分为 `TERMINAL`（终端主区）、`EXPLORER`（资源管理器与云同步区）、`SFTP`（双栏文件区）、`STATUS_BAR`（底栏）与 `TOP_BAR`（顶栏）5 大独立区域，各区域支持独立设置壁纸图片、缩放模式与透明度；
- **微透水晶玻璃控件 (`DialogWallpaperSupport`)**：有壁纸状态下，弹窗与卡片自动切换为半透明微磨砂底色（Alpha ≈ 180~210）配合浅色高光圆角边框；
- **自适应文本选区高亮算法**：引入相对感知亮度（Relative Luminance）算法，在深浅主题与不同壁纸明暗背景下智能计算选区文字对比度，彻底杜绝选区文字看不清的问题。

---

### 5.6 动静分离生命周期与 WindowBuilder 双向可视化设计

为了保证大型桌面 GUI 项目的可维护性，所有 UI 面板与弹窗严格遵守如下三段式生命周期：

```java
public class MyFeaturePanel extends JPanel {
    // 1. 无参或设计时安全构造器 (适配 Eclipse WindowBuilder)
    public MyFeaturePanel() {
        initComponents(); // 纯声明式静态布局构建
        initData();       // 数据绑定与 Mock 初始化
        initEvents();     // 响应式 EventBus 监听与交互绑定
    }

    private void initComponents() {
        // 声明式纯组件构建，每个控件拥有完全独立的 GridBagConstraints 实例
    }

    private void initData() {
        if (Beans.isDesignTime()) {
            return; // 隔离设计时，提供静态 Mock 数据
        }
        // 生产数据加载与模型绑定
    }

    private void initEvents() {
        if (Beans.isDesignTime()) {
            return; // 隔离设计时，禁止启动后台监听与网络连接
        }
        // 订阅 EventBusManager 事件，并在关闭时注销句柄
    }
}
```

---

## 6. 工程包结构全景索引

```
com.jgl.bovinishell
├── BoviniShellLauncher.java     # 主入口 (注册 JVM 参数、关闭钩子、异常拦截与 EDT 调度)
├── config/                      # 配置与持久化模型 (AppConfig, SessionConfig, CloudSyncConfig, PortForwardRule)
├── core/                        # 微内核层 (AppContext, AppModule, EventBusManager, AppExecutors)
│   ├── event/                   # 跨模块解耦领域事件 (Session, Sync, State, Theme)
│   ├── monitor/                 # 远程性能监控引擎 (CPU, 内存, 磁盘, 网络吞吐采集)
│   └── progress/                # 异步任务进度管理
├── connection/                  # 连接抽象与状态机 (TerminalConnection, ConnectionManager, Local/SshProvider)
├── exception/                   # 统一三级异常体系 (BaseException -> Program / Server / Other)
├── infrastructure/storage/      # 存储基础设施 (JsonFileDataStorageService 本地持久化与备份管理)
├── keymanager/                  # SSH 密钥核心 (Ed25519/RSA 校验, 指纹计算与格式转换)
├── mcp/                         # 原生双模 MCP 2.0 协议总线 (零外部依赖)
│   ├── client/                  # MCP 客户端抽象
│   ├── core/                    # JSON-RPC 2.0 调度器与上下文桥接
│   ├── protocol/                # MCP Schema 协议定义 (Tools, Resources, Prompts)
│   ├── prompts/                 # 故障排查与安全审计提示词模板
│   ├── resources/               # 只读运维资源暴露 (会话列表, 屏幕快照, 监控指标)
│   ├── security/                # McpSecurityGateway 三级安全护栏与高危指令分类器
│   ├── server/                  # EmbeddedMcpHttpServer (Streamable HTTP / SSE 服务端)
│   └── tools/                   # 8 大运维工具实现 (Exec, TerminalSend, Sftp, Metrics 等)
├── model/                       # 核心领域模型 (TerminalTab, CommandItem, AreaType 等)
├── pipeline/                    # 安全指令管道 (DangerousCommandFilter, VariableInterpolation, HistoryAudit)
├── repository/                  # 仓储抽象与本地 JSON 实现 (Session, Project, Command, Key, History)
├── service/                     # 应用层服务 (ConfigImportExportService, SessionHierarchyService)
├── ssh/                         # SSH/SFTP 传输层 (SshClientManager 连接池, SshService, SftpService)
├── sync/                        # 零知识 E2EE 无服务器云同步引擎
│   ├── crypto/                  # SyncVaultCrypto (PBKDF2-HMAC-SHA256 + AES-GCM + AAD)
│   ├── model/                   # 同步信封 (SyncVaultEnvelope), 快照 (SyncPlainSnapshot), 冲突模型
│   ├── provider/                # 6 大后端适配器 (Gist, GitRepo, WebDav, LocalFolder)
│   └── snapshot/                # SyncSnapshotAssembler (确定性快照组装, SSH 私钥 0600 重映射)
├── ui/                          # UI 表现层与控制器
│   ├── components/              # 通用高质感组件 (RoundedCardPanel, GlassButton, Breadcrumb)
│   ├── dialog/                  # 弹窗体系 (NewSessionDialog, PortForwardDialog, SettingsDialog)
│   ├── editor/                  # 远程文件与脚本编辑器
│   ├── sync/                    # 云同步 UI (CloudSyncSidePanel 抽屉, SettingsPanel, ConflictDialog)
│   ├── syntax/                  # 终端补全与着色 (TerminalInlineCompletionProvider, KeywordHighlighter)
│   ├── transfer/                # 传输面板与排队管理器
│   ├── AreaWallpaperRenderer    # 全场景 5 大核心区域独立壁纸渲染管线
│   ├── DialogWallpaperSupport   # 弹窗微透水晶玻璃拟物化样式注入器
│   └── SwingTerminalPanel       # JediTerm 终端面板与平铺/广播/悬浮胶囊封装
├── updater/                     # 基于 GitHub Releases 的应用内无感更新服务
└── utils/                       # 核心工具类 (ThemeUtils, I18nUtils, PasswordCrypto, ToastUtils)
```

---

## 7. 快速开始与跨平台分发构建

### 7.1 开发环境要求
- **Java Development Kit**: JDK 21 LTS (推荐 Eclipse Temurin 或 GraalVM 21)
- **构建工具**: Maven 3.9+（直接使用工程内置的跨平台包装器 `./mvnw`）
- **操作系统**: macOS 12+ (Apple Silicon / Intel)、Windows 10/11 (64-bit)、主流 Linux 发行版

### 7.2 快速编译与运行

```bash
# 1. 克隆代码仓库
git clone https://github.com/your-org/BoviniShell.git
cd BoviniShell

# 2. 编译并执行全套自动化回归测试
./mvnw clean test

# 3. 打包生成可执行 Fat JAR
./mvnw clean package -DskipTests
# 构建产物位于: target/BoviniShell-1.0.0-fat.jar

# 4. 本地启动运行
java -jar target/BoviniShell-1.0.0-fat.jar
```

### 7.3 跨平台原生打包

项目在 `packing/` 目录下提供了全平台轻量化分发打包脚本：

#### macOS 极简分发包 (`build-mac-local-jre.sh`，仅 ~15MB)
针对个人开发与轻量分发场景，脚本将 Fat JAR、标准 macOS Application Bundle 结构、Retina `.icns` 图标与智能环境变量引导脚本组装为应用包。应用启动时将自动按优先级探测用户环境中的 `JAVA_HOME`、Homebrew、SDKMAN 与 ASDF，**体积仅 ~15MB，无额外捆绑百兆 JRE 开销**：
```bash
bash packing/build-mac-local-jre.sh
# 产物:
#   target/dist/mac/BoviniShell-1.0.0-mac-arm64.zip
#   target/dist/mac/BoviniShell-1.0.0-mac-arm64.dmg
```

#### macOS jpackage 全量独立安装包 (`build-mac-app.sh`)
适用于无需用户预装 JDK 的企业生产环境，通过 JDK 21 自带的 `jlink` + `jpackage` 裁切生成完全自包含的独立 DMG 安装包。

#### Windows 可执行安装程序 (`build-win-local-jre.sh` / `setup.iss`)
配合 Inno Setup 生成支持桌面快捷方式、右键关联与开机自启的 Windows 原生安装程序。

---

## 8. 架构师深度思考：技术优化建议与演进路线图

作为一款已具备高并发连接池、端到端加密云同步、内置 AI MCP 协议栈与工业级终端模拟器的现代化客户端，站在系统架构师的高度，未来可从以下五个关键维度进行持续演进与前瞻布局：

```
                             BoviniShell 架构演进中长期路线图
  ┌────────────────────────────────────────────────────────────────────────────────────────┐
  │ 阶段一：异构协议融合与云原生连接矩阵                                                  │
  │ • Serial/COM 串口调试驱动  • Kubernetes Pod / Docker Exec 容器直接终端挂载 [已落地]    │
  │ • 远程图形化通道 (嵌入式 VNC / RDP / Spice 会话支持)                                   │
  ├────────────────────────────────────────────────────────────────────────────────────────┤
  │ 阶段二：底层传输与终端渲染的极致性能调优                                              │
  │ • Project Loom 虚拟线程全链路渗透至 MINA SSHD 传输链路 [已落地]                        │
  │ • 终端回滚缓冲区 (Scrollback Buffer) 堆外零拷贝与内存映射文件 (MMAP) 落地 [已落地]     │
  │ • macOS Metal / Windows Direct3D 原生硬件加速渲染管线 [已落地]                         │
  ├────────────────────────────────────────────────────────────────────────────────────────┤
  │ 阶段三：零信任企业级安全合规与国密标准扩充                                            │
  │ • 硬件安全密钥与免密体系支持 (PKCS#11 / YubiKey 智能卡硬件隔离免密) [已落地]           │
  │ • 可插拔商用密码算法标准 (SM2 / SM3 / SM4-GCM) 与国家合规等保三级适配 [已落地]         │
  │ • 会话全景录像与回放引擎 (Asciinema v2 .cast 录像与时间轴回溯) [已落地]                │
  ├────────────────────────────────────────────────────────────────────────────────────────┤
  │ 阶段四：从 MCP 服务总线向主动式 Autonomous SRE Agent 跃迁                              │
  │ • 终端错误流实时主动诊断 (12+ 故障特征拦截 & AI 双擎诊断气泡) [已落地]                  │
  │ • 交互式自动化运维剧本 (Playbook) 可视化编排执行引擎 [已落地]                          │
  │ • 基于本地向量库 (RAG) 的私有历史命令与运维知识库问答检索                              │
  ├────────────────────────────────────────────────────────────────────────────────────────┤
  │ 阶段五：跨平台交付矩阵与工程现代化演进                                                │
  │ • GraalVM Native Image 毫秒级冷启动与全原生二进制编译探索                             │
  │ • Linux Flatpak / MSIX / macOS Hardened Runtime 官方公证与三平台 CI/CD [已落地]       │
  └────────────────────────────────────────────────────────────────────────────────────────┘
```

### ✅ 架构优化落地全景（0 额外 POM 依赖）

为维持 BoviniShell 极简、清爽且高内聚的工程依赖治理，架构师团队在 **不新增任何一行 Maven 第三方依赖 (`pom.xml` 增量依赖为 0)** 的严苛约束下，深度挖掘 JDK 21 原生能力与现有底层类库，完成了 **10 项生产级核心技术演进**：

| 演进编号 | 所属维度 | 核心演进模块 | 关键技术实现与特性 | 依赖与环境要求 |
| :---: | :---: | :--- | :--- | :--- |
| **演进 1** | 维度二 (性能) | **虚拟线程全链路渗透** (`AppExecutors`) | 扩展有界信号量舱壁执行器 `BoundedVirtualExecutorService`，全面接管 SSH/本地多终端会话、IO 与后台任务调度 | JDK 21 原生 Virtual Threads |
| **演进 2** | 维度二 (性能) | **堆外 MMAP 环形回滚缓冲区** (`MmapScrollbackBuffer`) | 零堆内存开销的文件内存映射环形队列，支持单会话 16MB~128MB 滚动日志直接入盘，彻底杜绝超长日志引发的 Full GC | JDK 原生 `FileChannel.map` |
| **演进 3** | 维度二 (渲染) | **GPU 硬件加速渲染管线** (`GpuRenderPipeline`) | 跨平台自动激活 macOS Metal、Windows Direct3D 与 Linux XRender/OpenGL，支持显存级壁纸纹理缓存加速与无感降级 | JDK 21 原生 Java2D 硬件管线 |
| **演进 4** | 维度三 (安全) | **硬件安全密钥集成** (`Pkcs11HardwareKeyService`) | 基于 JDK 原生 `SunPKCS11` 提供者动态配置，支持 YubiKey、智能卡与硬件 HSM 密钥免密登录 SSH 与私钥隔离 | JDK 原生 `SunPKCS11` |
| **演进 5** | 维度三 (国密) | **国家商用密码套件** (`NationalSmCrypto`) | SM2 非对称密钥签名/验签、SM3 密码杂凑（PBKDF2-HMAC-SM3）与 SM4-128-GCM 工业级认证加密，全面升级云同步 Vault 与密码存储 | 现有 BouncyCastle 1.86 |
| **演进 6** | 维度三 (审计) | **会话全景录像与回放引擎** (`SessionCastRecorder`) | 原生生成 Asciinema v2 标准 `.cast` 格式，支持毫秒级时间戳、终端尺寸变更帧，配套时间轴倍速 (0.5x~4.0x) 回放弹窗 | JDK 原生 Virtual Threads + Swing |
| **演进 7** | 维度四 (AI) | **终端错误流感知与 AI 诊断** (`TerminalErrorInterceptor`) | 纯轻量正则清洗 ANSI 过滤 12 类典型故障（OOM、端口冲突、K8s 容器崩溃等），离线知识图谱 + JDK 21 原生 HttpClient 大模型双擎诊断 | JDK 原生 HttpClient + Gson |
| **演进 8** | 维度四 (剧本) | **自动化运维剧本编排引擎** (`PlaybookExecutionEngine`) | 可视化编排步骤、`${VAR}` 动态变量插值、安全命令护栏、前置检查与正则断言，支持 `ABORT` 与 `CONTINUE` 容错策略 | 现有 Guice + Gson |
| **演进 9** | 维度一 (容器) | **Docker / K8s 直连终端挂载** (`ContainerConnectionProvider`) | 基于现有 `Pty4J` 直接绑定 `docker exec -it` 与 `kubectl exec -it` 为原生交互式 PTY，免引入重量级 Java SDK | 现有 Pty4J 驱动 |
| **演进 10** | 维度五 (交付) | **多平台商店与安全公证流水线** (`packing/`) | Linux Flatpak / AppStream 清单、Windows 10/11 MSIX 清单与打包脚本、macOS Hardened Runtime 签名公证脚本，三平台 CI/CD 自动化构建 | 原生 jpackage / SDK 工具链 |

### 维度一：异构协议融合与云原生连接矩阵 (Protocol & Cloud-Native Matrix)
- **嵌入式串口调试支持 (Serial / COM)**：通过轻量化集成 `jSerialComm`，为嵌入式与物联网硬件工程师提供一站式的波特率、校验位与流控控制，统一 SSH 与串口终端操作体验。
- **Kubernetes Pod / Docker 容器直连**：原生对接 K8s API (`kubectl exec`) 与 Docker Daemon Socket，无需目标容器预先开启 SSH 服务，即可在资源管理器直接浏览 Pod/容器树并一键打开交互式 Shell。
- **图形化远程协议集成 (VNC / RDP)**：在双栏文件系统与文本终端之外，通过轻量级 Java 渲染管道扩展 VNC / RDP 图形化桌面标签页，实现主机全方位运维管理。

### 维度二：底层传输与终端渲染的极致性能调优 (Extreme Performance & I/O)
- **虚拟线程 (Virtual Threads) 深度结合**：利用 Java 21+ 的虚拟线程对 `AppExecutors` 进行重构，将百万级连接与高频 I/O 调度的调度损耗降至物理极限，彻底消除平台线程阻塞的上下文切换损耗。
- **终端回滚缓冲区 (Scrollback Buffer) 堆外存储**：针对数万行超长输出日志导致的 JVM 堆内存压力，探索引入 Off-Heap 堆外内存或基于 Memory-Mapped Files (MMAP) 的环形缓冲区设计，确保无论日志输出多大均能恒定维持极低的 JVM 堆占用。
- **GPU 硬件加速渲染管线**：探索结合 macOS Metal 与 Windows Direct2D 渲染管线，优化超高帧率（120Hz/144Hz）高分屏下字符网格与水晶玻璃模糊着色的 GPU 批处理效率。

### 维度三：零信任企业级安全合规与国密标准扩充 (Zero-Trust & Compliance)
- **硬件安全密钥集成 (Hardware Security Key)**：支持通过 PKCS#11 接口对接 FIDO2 / YubiKey 硬件安全密钥，使 SSH 私钥与同步主密码永远无法被软件内存窃取。
- **国密商用密码套件 (SM2 / SM3 / SM4)**：在现有 AES-GCM / PBKDF2 密码引擎基础上，通过 SPI 插件化架构提供国密算法实现，无缝满足国内企事业单位与金融机构的信创等保合规要求。
- **会话全景录像与回放 (Asciinema / Cast)**：支持终端会话操作过程录制并导出为标准格式，提供带时间轴回溯的播放器，便于运维故障复盘与企业合规审计。

### 维度四：从 MCP 服务总线向主动式 Autonomous SRE Agent 跃迁 (Agentic AI Ops)
- **终端输出主动感知与诊断拦截器**：由被动响应 MCP 工具调用演进为主动诊断引擎——当检测到终端抛出特定错误（如 OOM、Kernel Panic、端口占用、依赖缺失）时，在终端右下角以无侵入半透明气泡提供「AI 一键分析原因与修复建议」。
- **可视化运维剧本 (Playbook) 编排**：将快捷命令编辑器升级为支持变量插值、多节点并发广播执行、前置断言与后置检查的可视化工作流引擎。
- **本地运维知识库 (Local RAG)**：结合轻量级嵌入向量引擎，在本地对用户的常用脚本、历史会话日志与排障备忘进行语义向量化，支持在搜索框进行“自然语言找命令/找机器”。

### 维度五：跨平台交付矩阵与工程现代化演进 (Modern Packaging & Delivery)
- **GraalVM Native Image 原生二进制探索**：利用 GraalVM AOT 编译器，探索将 BoviniShell 编译为纯机器指令原生二进制程序，将冷启动时间从 ~1 秒缩短至 10~50 毫秒以内，分发体积更紧凑。
- **现代化应用商店分发支持**：打通 GitHub Actions CI/CD 流水线，输出符合 Windows Store (MSIX)、macOS Notarization (公证签名)、Linux Flatpak / Flathub 标准的分发包，为终端用户带来最顺畅的开箱即用体验。

---

<div align="center">

**BoviniShell** · 让运维与连接回归极致、优雅与纯粹

*Copyright © 2026 BoviniShell 架构委员会. All Rights Reserved.*

</div>
