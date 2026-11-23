# BoviniShell

<div align="center">

```
  ____             _       _ ____  _          _ _ 
 | __ )  _____   _(_)_ __ (_) ___|| |__   ___| | |
 |  _ \ / _ \ \ / / | '_ \| \___ \| '_ \ / _ \ | |
 | |_) | (_) \ V /| | | | | |___) | | | |  __/ | |
 |____/ \___/ \_/ |_|_| |_|_|____/|_| |_|\___|_|_|
```

**面向未来与云原生时代的现代跨平台桌面运维终端、原生 Git 协同与 AI 自主运维工作台**

[![JDK Version](https://img.shields.io/badge/Java-21%20LTS-orange.svg?style=flat-square&logo=openjdk)](https://openjdk.org/projects/jdk/21/)
[![UI Framework](https://img.shields.io/badge/UI-Swing%20%2B%20FlatLaf%203.7.1-blue.svg?style=flat-square)](https://www.formdev.com/flatlaf/)
[![Terminal Engine](https://img.shields.io/badge/Terminal-JetBrains%20JediTerm%203.73-green.svg?style=flat-square)](https://github.com/JetBrains/jediterm)
[![Pty Engine](https://img.shields.io/badge/Pty-JetBrains%20Pty4J%200.13.13-informational.svg?style=flat-square)](https://github.com/JetBrains/pty4j)
[![SSH Protocol](https://img.shields.io/badge/SSH-Apache%20MINA%20SSHD%202.20.1-red.svg?style=flat-square)](https://mina.apache.org/sshd-project/)
[![Crypto Suite](https://img.shields.io/badge/Crypto-BouncyCastle%201.87%20%2B%20SM2%2FSM3%2FSM4-darkred.svg?style=flat-square)](#57-可视化运维剧本编排国密-sm2sm3sm4-与会话全景录像)
[![E2EE Sync](https://img.shields.io/badge/Sync-Serverless%20E2EE%20%2B%20Native%20Git-purple.svg?style=flat-square)](#51-零知识端到端加密云同步与-idea-级原生-git-工作台)
[![AI MCP Bus](https://img.shields.io/badge/AI%20Ops-Built--in%20MCP%202.0%20%2810%20Tools%29-teal.svg?style=flat-square)](#52-零依赖内置双模-mcp-20-服务总线与主动式-ai-双擎诊断)
[![License](https://img.shields.io/badge/License-Apache%202.0-lightgrey.svg?style=flat-square)](LICENSE)

[核心特性](#2-核心特性全景矩阵) • [技术栈矩阵](#3-现代化技术栈矩阵) • [分层架构拓扑](#4-系统总体分层架构拓扑) • [核心子系统剖析](#5-核心子系统架构深度剖析) • [包结构索引](#6-工程包结构全景索引) • [快速开始](#7-快速开始与跨平台分发构建) • [架构审计与重构指南](#8-架构师深度审计代码质量评估重构建议与演进路线图)

</div>

---

## 目录 (Table of Contents)

- [1. 项目定位与核心架构哲学](#1-项目定位与核心架构哲学)
- [2. 核心特性全景矩阵](#2-核心特性全景矩阵)
- [3. 现代化技术栈矩阵](#3-现代化技术栈矩阵)
- [4. 系统总体分层架构拓扑](#4-系统总体分层架构拓扑)
- [5. 核心子系统架构深度剖析](#5-核心子系统架构深度剖析)
  - [5.1 零知识端到端加密云同步与 IDEA 级原生 Git 工作台](#51-零知识端到端加密云同步与-idea-级原生-git-工作台)
  - [5.2 零依赖内置双模 MCP 2.0 服务总线与主动式 AI 双擎诊断](#52-零依赖内置双模-mcp-20-服务总线与主动式-ai-双擎诊断)
  - [5.3 虚拟线程全链路舱壁调度、高并发连接池与 TOFU 主机公钥防线](#53-虚拟线程全链路舱壁调度高并发连接池与-tofu-主机公钥防线)
  - [5.4 堆外 MMAP 环形回滚缓冲区与确定性 DirectBuffer 释放体系](#54-堆外-mmap-环形回滚缓冲区与确定性-directbuffer-释放体系)
  - [5.5 光标跟随式三层智能补全、关键字着色与 SFTP 实时 Gutter Diff 编辑器](#55-光标跟随式三层智能补全关键字着色与-sftp-实时-gutter-diff-编辑器)
  - [5.6 GPU 硬件加速管线、7 大区域双级 LRU 壁纸引擎与 macOS 原生窗口架构](#56-gpu-硬件加速管线7-大区域双级-lru-壁纸引擎与-macos-原生窗口架构)
  - [5.7 可视化运维剧本编排、国密 SM2/SM3/SM4 与会话全景录像](#57-可视化运维剧本编排国密-sm2sm3sm4-与会话全景录像)
  - [5.8 动静分离三段式生命周期与 WindowBuilder 双向可视化设计契约](#58-动静分离三段式生命周期与-windowbuilder-双向可视化设计契约)
- [6. 工程包结构全景索引](#6-工程包结构全景索引)
- [7. 快速开始与跨平台分发构建](#7-快速开始与跨平台分发构建)
- [8. 架构师深度审计：代码质量评估、重构建议与演进路线图](#8-架构师深度审计代码质量评估重构建议与演进路线图)

---

## 1. 项目定位与核心架构哲学

`BoviniShell` 是一款面向云原生与 AI 协同运维时代、基于 **Java 21 LTS + Swing + FlatLaf** 构建的跨平台（macOS / Windows / Linux）高性能桌面运维终端与全栈 SRE 协同工作台。

在当今桌面工具被 Electron 与 Web 技术栈广泛占据、动辄吞噬数 GB 内存与高延迟跨进程通信的背景下，BoviniShell 坚持走**极致性能原生桌面架构路线**：深度融合 Java 21 Project Loom 虚拟线程 (Virtual Threads)、堆外内存映射文件 (MMAP)、Apache MINA SSHD 异步 NIO2 网络底座、JetBrains 工业级 JediTerm 终端模拟引擎以及 Java2D Metal/Direct3D 硬件加速渲染管线，在**毫秒级冷启动与 60~90MB 基础内存开销**下，交付媲美操作系统原生品质的交互体验。

### 核心架构六大支柱

```
              ┌─────────────────────────────────────────────────────────┐
              │             BoviniShell 核心架构六大支柱                │
              └─────────────────────────────────────────────────────────┘
                   │                  │                   │
  ┌────────────────┴────────┐ ┌───────┴──────────────┐ ┌──┴─────────────────────────┐
  │ ① 虚拟线程 + NIO2 池化  │ │ ② 零新增依赖纵深安全 │ │ ③ 零知识同步 + 原生 Git    │
  │ 舱壁隔离与单例传输复用  │ │ 国密/国际双栈与 TOFU │ │ 7 大后端与 IDEA 级版本控制 │
  └─────────────────────────┘ └──────────────────────┘ └─────────────────────────────┘
                   │                  │                   │
  ┌────────────────┴────────┐ ┌───────┴──────────────┐ ┌──┴─────────────────────────┐
  │ ④ 双模 MCP + AI 诊断    │ │ ⑤ 堆外 MMAP 零 GC    │ │ ⑥ 双级 GPU LRU 水晶玻璃    │
  │ 10 大工具与实时错误拦截 │ │ 环形日志映射与反映射 │ │ 7 大区域壁纸与 Swizzling   │
  └─────────────────────────┘ └──────────────────────┘ └─────────────────────────────┘
```

1. **Project Loom 虚拟线程舱壁隔离与 NIO2 连接池化**：全局 `SshClientManager` 单例共享底层 Apache MINA SSHD 传输通道；`AppExecutors` 将虚拟线程（`bovini-vt-transfer` / `bovini-vt-io` / `bovini-vt-sshd`）与防载体固定（Carrier Pinning）的弹性平台线程池结合，辅以 `BoundedVirtualExecutorService` 信号量限流护栏，支撑高并发会话与批量运维剧本执行。
2. **零新增依赖与国密/国际双栈纵深防御**：在不膨胀第三方依赖的前提下，深度整合 JDK 21 JCE、Bouncy Castle 1.87 与 `SunPKCS11`，同时支持国际标准（PBKDF2-HMAC-SHA256 + AES-256-GCM + Ed25519）与国家商用密码标准（SM2 + PBKDF2-HMAC-SM3 + SM4-128-GCM）、YubiKey/HSM 硬件密钥隔离以及 SSH TOFU 主机公钥防篡改校验。
3. **零知识无服务器云同步与 IDEA 级原生 Git 工作台**：支持 GitHub/Gitee Gist、GitHub/Gitee Repo REST API、本机原生 Git (`GIT_NATIVE`)、WebDAV 与本地云盘 7 大后端；内置 1:1 复刻 IntelliJ IDEA 的 `GitLogPanel`（拓扑分支图、提交历史树、工作区变更、内联 Gutter Diff 与一键 Commit/Push）。
4. **原生双模 MCP 2.0 协议总线与主动式 AI 双擎排障**：基于 JDK 21 原生 `HttpServer` 与 `HttpClient` 构建 Streamable HTTP + SSE 双模 MCP 服务端，向 Claude Desktop / Cursor / Antigravity 等 Agent 暴露 **10 大核心运维 Tools**、只读工作区 Resources 与排障 Prompts；内置 `TerminalErrorInterceptor` 实时捕获 12 类终端故障并提供离线专家库 + 在线大模型双擎诊断。
5. **堆外 MMAP 环形回滚缓冲与确定性内存治理**：通过 `MmapScrollbackBuffer`（直接内存行索引 + `MappedByteBuffer` 环形数据区，支持 2~256MB 动态容量配置）将海量终端滚动日志完全卸载至堆外页缓存，配合 `DirectBufferCleaner` 确定性解除文件映射，彻底消除超长 `tail -f` 日志引发的 Full GC。
6. **GPU 硬件加速、双级 LRU 区域壁纸与 WindowBuilder 动静分离规范**：`GpuRenderPipeline` 自动激活 macOS Metal / Windows Direct3D / Linux OpenGL；`AreaWallpaperRenderer` 覆盖 **7 大独立 UI 区域**并内置 L1 显存源图纹理 + L2 离屏合成帧双级 LRU 缓存；全量 UI 面板严格遵循 `initComponents()` / `initData()` / `initEvents()` 三段式生命周期。

---

## 2. 核心特性全景矩阵

| 功能维度 | 核心能力清单 | 架构与技术实现亮点 |
| :--- | :--- | :--- |
| **现代终端与容器直连** | • 工业级终端模拟与本地 PTY<br>• Docker / K8s 容器直连终端<br>• 堆外 MMAP 环形回滚缓冲区<br>• 光标跟随式三层内联自动补全<br>• 日志关键字语义着色<br>• 多终端平铺分屏与实时键盘广播<br>• 断线悬浮胶囊一键原地重连 | • JetBrains JediTerm 3.73 + Pty4J 0.13.13（Unix `/dev/ptmx`，Windows `ConPTY`）<br>• `ContainerConnectionProvider` + `ContainerDiscoveryService` 免 SDK 原生挂载 `docker/kubectl exec -it`<br>• `MmapScrollbackBuffer` (12B/行 DirectIndex + 2~256MB MMAP 环形文件) + `DirectBufferCleaner`<br>• 历史库 + 快捷脚本库 + 60+ Linux/K8s/Docker 词典，备用屏幕 (vim/htop/tmux) 自动静默<br>• `TerminalKeywordHighlighter` 256 行线程安全 LRU 缓存，高亮 ERROR/WARN/INFO/URL/IPv4/时间戳<br>• 1x1, 1x2, 2x1, 2x2 网格拖拽互换，`BroadcastAwareTtyConnector` 捕获键盘、IME 与粘贴流广播<br>• 断线保留完整屏幕上下文，Enter/Space 防抖触发原地重连 |
| **网络穿透、TOFU 与 SFTP** | • Apache MINA SSHD 全局连接池<br>• 多级 SSH 跳板机 (ProxyJump)<br>• 可视化端口转发隧道 (`-L`/`-R`/`-D`)<br>• SSH 主机公钥 TOFU 与变更拦截<br>• 虚拟线程双栏 SFTP 与传输队列<br>• SFTP/本地在线编辑器与 Gutter Diff | • `SshClientManager` 全局共享 NIO2 Selector 与虚拟线程调度，关闭标签不销毁底层传输引擎<br>• 最高 5 级级联 ProxyJump，内置环路阻断，动态绑定本地回环 `LocalPortForwardingTracker`<br>• 本地转发 (`LOCAL`)、远程转发 (`REMOTE`)、动态 SOCKS5 (`DYNAMIC`) 随会话自动拉起与释放<br>• `BoviniServerKeyVerifier` 支持 `PROMPT` / `AUTO_ACCEPT` / `STRICT` / `OFF` 四级策略与 `HostKeyMismatchDialog`<br>• `TransferManager` 基于 JDK 21 虚拟线程 + 4 路信号量限流，配合底栏进度组件与悬浮卡片<br>• `SftpFileEditorPanel` 集成 `ShellLexer` 语法着色、`ShellCodeFormatter` 与 `GutterDiffComputer` 行号栏实时差异 |
| **零知识云同步与原生 Git** | • 无服务器端到端加密 (E2EE)<br>• 7 大云同步存储后端驱动<br>• 跨机 SSH 私钥 0600 打包重映射<br>• 本地滚动还原点与三路冲突合并<br>• IDEA 级 Git Log / Graph / Diff 工作台 | • 支持国际 (PBKDF2-SHA256 + AES-256-GCM) 与国密 (PBKDF2-SM3 + SM4-128-GCM) + GZIP + AAD 防篡改信封<br>• GitHub Gist、Gitee Gist、GitHub Repo、Gitee Repo、原生 Git (`GIT_NATIVE`)、WebDAV、本地云盘目录<br>• `SyncSnapshotAssembler` 自动打包私钥落盘至 `~/.bovinishell/synced-keys` (强制 `0600` 权限) 并重写路径<br>• 同步前自动生成 `sync-backups` 滚动 ZIP 备份（保留最近 5 份），三路 SHA256 状态机驱动 `CloudSyncConflictDialog`<br>• `GitLogPanel` + `GitLogPresenter` MVP 架构，`GitGraphSubjectCellRenderer` 拓扑图、分支树、`GitCommitDialog` 与 `GitDiffDialog` |
| **AI 运维协同与主动诊断** | • 零依赖内置双模 MCP 2.0 服务端<br>• 10 大核心运维与 Git 感知 Tools<br>• 工作区只读 Resources 与 Prompts<br>• 三级 AI 安全护栏与高危过滤器<br>• 终端错误流实时拦截与双擎 AI 诊断 | • 基于 JDK 原生 `HttpServer` 绑定 `127.0.0.1`，支持 `/mcp` (Streamable HTTP) 与 `/sse` + `/message` 双传输<br>• 涵盖会话查询/连接、后台静默执行、终端指令注入/抓屏、性能指标、SFTP、远程编辑、Git 状态与 Diff<br>• `McpSecurityGateway` 提供 `READ_ONLY`、`GUARDED`（放行/仅填草稿/拒绝）与 `AUTO_APPROVE` 三态 + `DangerousCommandFilter`<br>• `McpMonitorPanel` 侧边栏抽屉实时流式审计调用参数、耗时与审批记录<br>• `TerminalErrorInterceptor` 毫秒级识别 12 类故障（OOM、端口冲突、K8s 崩溃等），`AiDiagnosticService` 离线规则 + 在线 LLM 双擎会诊 |
| **剧本编排、国密与审计** | • 可视化自动化运维剧本 (Playbook)<br>• 国家商用密码套件 (SM2/SM3/SM4)<br>• PKCS#11 硬件安全密钥免密登录<br>• Asciinema v2 会话全景录像与回放 | • `PlaybookExecutionEngine` 基于有界虚拟线程池，支持 `${VAR}` 插值、前置检查、正则断言与 `ABORT`/`CONTINUE` 策略<br>• `NationalSmCrypto` 基于 BouncyCastle 1.87 原生提供 SM2 签名验签、PBKDF2-HMAC-SM3 与 SM4-128-GCM 认证加密<br>• `Pkcs11HardwareKeyService` 动态桥接 `SunPKCS11`，支持 YubiKey / 智能卡 / HSM 硬件私钥隔离认证<br>• `SessionCastRecorder` 无锁队列虚拟线程异步落盘 `.cast` NDJSON，`SessionCastPlayer` 支持 0.5x~4.0x 倍速时间轴回放 |
| **GPU 渲染与视觉拟物** | • 跨平台 GPU 硬件加速渲染管线<br>• 7 大 UI 区域独立壁纸与双级 LRU<br>• macOS AppKit Swizzling 原生窗口<br>• 全局统一自定义 RGB 选区与主题包 | • `GpuRenderPipeline` 启动引导 Metal / Direct3D / OpenGL，将壁纸转换为 `TYPE_INT_ARGB_PRE` 显存兼容纹理<br>• `AreaWallpaperRenderer` 覆盖 `TERMINAL`/`EXPLORER`/`SYSTEM_INFO`/`SFTP`/`DIALOG`/`POPUP_MENU`/`FLOATING_POPOVER`<br>• L1 源图缓存 (8 项) + L2 离屏合成帧缓存 (16 帧) + 350ms 动态缩放 GPU 直通防抖，消除 Live Resize 掉帧<br>• `MacWindowUtils` 基于 JNA + Objective-C Runtime Method Swizzling 实现红绿灯像素级居中与原生全屏黑条抑制<br>• 支持外观设置自定义全局 Tree/Table/List 选中高亮 RGB 与不透明度，`ThemePackageImporter` 支持一键导入 ZIP 主题包 |

---

## 3. 现代化技术栈矩阵

项目严格奉行**零冗余依赖治理原则**，全工程仅引入经过严格安全审计的工业级核心构件：

```
                          ┌────────────────────────────┐
                          │   BoviniShell 技术全景栈   │
                          └─────────────┬──────────────┘
                                        │
     ┌──────────────────┬───────────────┴──────────────┬──────────────────┐
     ▼                  ▼                              ▼                  ▼
【运行时与微核底座】    【UI 渲染与终端体系】          【通信传输与网络】    【密码学与持久化】
• Java 21 LTS          • Swing + Java2D GPU Pipeline  • Apache MINA SSHD • JDK 21 JCE + SunPKCS11
• Google Guice 7.0.0   • FlatLaf 3.7.1 + Extras (SVG) • Pty4J 0.13.13    • BouncyCastle 1.87 (国密/EdDSA)
• Guava 33.8.0-jre     • JetBrains JediTerm 3.73      • JDK HttpClient   • Google Gson 2.10.1
• JDK Virtual Threads  • JNA 5.14.0 (macOS AppKit)    • JDK HttpServer   • Logback 1.6.6 + Pinyin4j 2.5.1
```

| 层次 / 领域 | 核心组件 / 技术选型 | 版本 | 架构选型理由与技术价值 |
| :--- | :--- | :--- | :--- |
| **核心运行时** | **OpenJDK (Temurin)** | `21 LTS` | 全面采用虚拟线程 (Project Loom)、Record、模式匹配 Switch、`Math.clamp`、DirectBuffer Cleaner 与 NIO2。 |
| **依赖注入容器** | **Google Guice** | `7.0.0` | 轻量级 IoC 容器，通过 `Multibinder` 实现连接提供者、指令管道过滤器、云同步后端与 10 大 MCP 工具插件化装配。 |
| **基础核心类库** | **Google Guava** | `33.8.0-jre` | 统一锁定安全版本，彻底消除传递性依赖历史 CVE 隐患。 |
| **UI 表现层** | **Swing + FlatLaf** | `3.7.1` | 现代跨平台 Look & Feel，深度集成 macOS 沉浸式透明标题栏、微透水晶玻璃态与自定义圆角设计令牌。 |
| **SVG 矢量渲染** | **FlatLaf Extras** | `3.7.1` | 原生矢量 SVG 图标实时栅格化渲染，在 Retina / 4K 多倍屏下保持像素级锐利，杜绝纯文本字符模拟图标。 |
| **终端渲染引擎** | **JetBrains JediTerm** | `3.73` | JetBrains IDE 同款工业级 Swing 终端模拟器，支持完备的 VT100 / Xterm 转义序列、备用屏幕缓冲与文本缓冲锁。 |
| **本地伪终端驱动** | **JetBrains Pty4J** | `0.13.13` | 封装 macOS/Linux `/dev/ptmx` 与 Windows `ConPTY`，同时驱动本地 Shell 与 `docker/kubectl exec -it` 容器直连。 |
| **SSH / SFTP 通信** | **Apache MINA SSHD** | `2.20.1` | 基于 Java NIO2 的高吞吐异步 SSH 协议栈 (`sshd-common`/`sshd-core`/`sshd-sftp`)，支撑全局连接池、多级跳板与端口转发。 |
| **现代与国密密码学** | **Bouncy Castle** | `1.87` | 为 SSHD 提供 Ed25519 (EdDSA) 支持，并驱动国密 `SM2` / `SM3` / `SM4-128-GCM` 套件，修复 CVE-2026-103605 等系列漏洞。 |
| **端到端加密与硬件密钥** | **JDK JCE & SunPKCS11** | `JDK 21` | 原生提供 PBKDF2-HMAC-SHA256、AES-256-GCM、AAD 认证绑定及 YubiKey / 智能卡 PKCS#11 硬件隔离桥接。 |
| **AI MCP 与大模型通信** | **JDK HttpServer / Client** | `JDK 21` | 零外部依赖实现本地双模 MCP 2.0 JSON-RPC 总线，以及 HTTP/2 虚拟线程异步 OpenAI / DeepSeek / Ollama 诊断客户端。 |
| **数据持久化** | **Google Gson** | `2.10.1` | 驱动原子化 `.tmp` + `ATOMIC_MOVE` JSON 持久化、确定性 SHA256 快照指纹计算与 Asciinema v2 `.cast` 流式序列化。 |
| **原生系统互操作** | **JNA (Java Native Access)** | `5.14.0` | 动态桥接 macOS AppKit / Objective-C Runtime (`libobjc.A.dylib`) 与 Grand Central Dispatch (`_dispatch_main_q`)。 |
| **拼音检索与日志** | **Pinyin4j + Logback** | `2.5.1` / `1.6.6` | 支持会话/命令全拼与首字母检索及多色首字头像生成；Logback 异步滚动日志输出，杜绝 I/O 阻塞 EDT。 |
| **自动化质量门禁** | **JUnit 5 (Jupiter)** | `5.12.1` | 构建 98 个自动化测试类、451+ 测试用例，覆盖像素级 UI 回归、密码学、并发虚拟线程、MMAP 与协议栈。 |

---

## 4. 系统总体分层架构拓扑

BoviniShell 采用严谨的五层单向依赖架构，跨组件解耦通信通过支持继承链派发与弱引用防泄漏的 `EventBusManager` 以及 Guice 依赖注入契约驱动：

```
┌──────────────────────────────────────────────────────────────────────────────────────────────┐
│                               1. 视图与交互层 (Presentation Layer)                           │
│   MainWindow · TopBarPanel · FarLeftBarPanel · FarRightBarPanel · ProjectTabBarPanel         │
│   ExplorerPanel · CloudSyncSidePanel · GitLogPanel (MVP) · SftpPanelWrapper · PlaybookPanel  │
│   SwingTerminalPanel · TiledTerminalPanel · TerminalAreaController · TerminalSessionManager  │
│   SftpFileEditorPanel (LineNumberGutter + GutterDiffPopup) · CommandEditorPanel              │
│   SystemInfoPanel · KeyManagerPanel · McpMonitorPanel · NotificationPanel · StatusBarPanel   │
│   Dialogs (SettingsDialog + 9 SettingsSections, NewSession, PortForward, GitCommit, GitDiff, │
│            CloudSyncConflict, HostKeyMismatch, AiDiagnostic, SessionReplay, KeyEdit, etc.)   │
│   Renderers: GpuRenderPipeline · AreaWallpaperRenderer (7大区域 L1/L2 LRU) · DialogWallpaper  │
└──────────────────────────────────────────────┬───────────────────────────────────────────────┘
                                               │ (弱引用 EventBus 订阅 / MVP & Controller 调度)
                                               ▼
┌──────────────────────────────────────────────────────────────────────────────────────────────┐
│                          2. 协作与微核总线层 (Microkernel & Bus Layer)                       │
│   AppContext (Guice IoC) · AppModule (Multibinder SPI) · AppLifecycleManager                 │
│   AppExecutors (Monitored Virtual Threads + BoundedVirtualExecutorService + Scaling IO Pool) │
│   EventBusManager (无反射主线程自动投递, 支持类继承链匹配与 WeakReference 自动防泄漏清理)     │
│   EmbeddedMcpHttpServer (Streamable HTTP / SSE) · McpJsonRpcDispatcher · McpSecurityGateway  │
│   CommandPipeline (VariableInterpolation -> DangerousCommandFilter -> HistoryAuditFilter)    │
│   TransferManager (虚拟线程 + 信号量限流传输队列) · ProgressManager                          │
└──────────────────────────────────────────────┬───────────────────────────────────────────────┘
                                               │ (领域服务编排与智能拦截)
                                               ▼
┌──────────────────────────────────────────────────────────────────────────────────────────────┐
│                           3. 业务领域与智能服务层 (Domain & AI Ops Layer)                    │
│   SessionHierarchyService · ConfigImportExportService (Xshell/FinalShell/MobaXterm/Termius)  │
│   CloudSyncService (三路 SHA256 状态机) · SyncSnapshotAssembler (私钥 0600 打包与路径重映射) │
│   GitEnvironmentService (原生 Git CLI 探测与指令编排) · AutoUpdateService (GitHub Releases)  │
│   PlaybookExecutionEngine (有界虚拟线程剧本编排) · AiDiagnosticService (离线+LLM 双擎诊断)   │
│   TerminalErrorInterceptor (12+ 故障特征拦截) · ContainerDiscoveryService (Docker/K8s 探测)  │
│   SessionCastRecorder & SessionCastPlayer (Asciinema v2 录像回放) · KeyManagerService        │
│   Repositories: Config · Session · Project · Command · Script · Key · History · Playbook     │
└──────────────────────────────────────────────┬───────────────────────────────────────────────┘
                                               │ (传输连接池、堆外缓冲与密码学引擎)
                                               ▼
┌──────────────────────────────────────────────────────────────────────────────────────────────┐
│                       4. 基础设施与安全传输层 (Infrastructure & Security)                    │
│   ConnectionManager · Providers (SshConnectionProvider, LocalConnectionProvider, Container)  │
│   SshClientManager (全局单例 NIO2 连接池) · SshService (5级 ProxyJump · -L/-R/-D 隧道)       │
│   BoviniServerKeyVerifier (TOFU + 4级主机公钥策略) · SftpServiceImpl · SshTtyConnector       │
│   MmapScrollbackBuffer (堆外 Direct 索引 + MMAP 环形文件) · DirectBufferCleaner (Unsafe 释放) │
│   SyncVaultCrypto (AES-256-GCM / SM4-128-GCM + AAD) · NationalSmCrypto (SM2/SM3/SM4)         │
│   PasswordCrypto (动态派生根密钥) · Pkcs11HardwareKeyService (YubiKey / HSM SunPKCS11)       │
│   CloudSyncProviders (Gist · GitRepoContents · GitNative · WebDav · LocalFolder)             │
│   JsonFileDataStorageService (.tmp + ATOMIC_MOVE 原子持久化 · sync-backups 滚动还原点)       │
└──────────────────────────────────────────────┬───────────────────────────────────────────────┘
                                               │ (Native 操作系统与硬件管线适配)
                                               ▼
┌──────────────────────────────────────────────────────────────────────────────────────────────┐
│                         5. 操作系统与原生硬件层 (OS & Hardware Layer)                        │
│   JetBrains JediTerm Core · Pty4J (Unix /dev/ptmx, Windows ConPTY) · Apache MINA SSHD (NIO2) │
│   Java2D Hardware Pipelines (macOS Metal / Windows Direct3D / Linux OpenGL & XRender)        │
│   macOS AppKit & Objective-C Runtime (JNA Method Swizzling / Grand Central Dispatch)         │
└──────────────────────────────────────────────────────────────────────────────────────────────┘
```

---

## 5. 核心子系统架构深度剖析

### 5.1 零知识端到端加密云同步与 IDEA 级原生 Git 工作台

#### 国际/国密双栈零知识端到端加密 (E2EE) 信封体系
为在不依赖任何中心化自建后端的前提下实现跨设备无损协同，BoviniShell 构建了支持**国际标准 (AES-256-GCM) 与国家商用密码标准 (SM4-128-GCM)** 的零知识加密信封（`SyncVaultEnvelope`）：

```
 明文配置快照 (SyncPlainSnapshot: 会话/文件夹/脚本/快捷命令/SSH密钥载荷/终端偏好)
       │
       ▼
 1. 规范化字段排序与确定性过滤 ─────────► 计算 canonicalSha256 指纹
       │
       ▼
 2. GZIP 流式高速压缩 (大幅压降 JSON 与私钥载荷体积)
       │
       ▼
 3. 密钥派生 (KDF) ◄──────────────────── 用户同步主密码 + 16-byte CSPRNG 盐 (210,000次迭代)
       │  • 国际标准: PBKDF2-HMAC-SHA256 (导出 256-bit AES Key)
       │  • 国密标准: PBKDF2-HMAC-SM3    (导出 128-bit SM4 Key)
       ▼
 4. 认证加密 (AEAD) ◄─────────────────── 12-byte CSPRNG 随机 IV
       │  • 国际标准: AES-256-GCM (128-bit Auth Tag)
       │  • 国密标准: SM4-128-GCM (128-bit Auth Tag)
       ├─► 附加认证数据 (AAD 强绑定): 协议版本(version) + 修订号(revision) + plainSha256
       ▼
 5. 封装 SyncVaultEnvelope 并推送至 7 大无服务器后端
    (GitHub Gist / Gitee Gist / GitHub Repo / Gitee Repo / Git Native / WebDAV / Local Cloud Folder)
```

- **AAD 防降级与防篡改绑定**：将协议版本、单调递增修订号（`revision`）与明文 SHA256 绑定至 GCM 附加认证数据（AAD）。任何针对密文头部元数据或修订号的篡改均会在解密阶段触发 `AEADBadTagException`。
- **跨平台 SSH 私钥 `0600` 自适应重映射**：`SyncSnapshotAssembler` 自动提取会话引用的本地私钥及 `.pub` 公钥内容随加密快照打包；异机恢复时自动落盘至受管目录 `~/.bovinishell/synced-keys`（在 macOS/Linux 下强制设置 `0600` POSIX 权限），并将会话配置中的私钥路径无感重写为当前机器绝对路径。
- **本地防丢滚动还原点 (`sync-backups`)**：每次云端拉取覆盖或合并前，自动将当前本地全套 JSON 数据打包为时间戳 ZIP 备份（默认保留最近 5 份），支持在云同步抽屉中一键回滚。
- **三路指纹冲突状态机**：对比基准指纹（`baseSha256`）、本地当前指纹（`localSha256`）与远端指纹（`remoteSha256`），精确判定 `IDLE`、`LOCAL_AHEAD`、`REMOTE_AHEAD` 与 `CONFLICT`，冲突时唤起 `CloudSyncConflictDialog`（支持 `SMART_MERGE` 智能合并、保留本地或保留云端）。

#### 1:1 复刻 IntelliJ IDEA 的原生 Git 版本控制工作台
针对选择 `GIT_NATIVE`（本机原生 Git 引擎）或本地 Git 工作区的用户，BoviniShell 内置了完整的图形化 Git 协同套件：
- **`GitEnvironmentService`**：跨平台自动探测系统 PATH 与常见安装路径下的 `git` 可执行程序，解析 `user.name`/`user.email`，以虚拟线程异步编排 `init`、`pull --rebase`、`status`、`diff`、`log`、`branch`、`commit`、`push` 与 `reset`。
- **`GitLogPanel` & `GitLogPresenter` (MVP 架构)**：底部独立工具窗口，左栏提供本地/远端分支与 Tag 检索树（`BranchTreeCellRenderer`），中栏通过 `GitGraphSubjectCellRenderer` 绘制多分支拓扑演进图，右栏展示提交详情与变更文件树（`CommitFileListCellRenderer`），并内置 T 字分割线无缝桥接渲染与 Git Console 实时命令流水标签页。
- **可视化 Commit / Diff 闭环**：左侧 `CloudSyncSidePanel` 实时追踪工作区 Modified / Added / Deleted / Untracked 变更文件，配合 `GitCommitDialog`、`GitDiffDialog` 与底栏 `GitTaskStatusBarWidget` 实现专业 IDE 级版本控制体验。

---

### 5.2 零依赖内置双模 MCP 2.0 服务总线与主动式 AI 双擎诊断

BoviniShell 原生实现了 **Model Context Protocol (MCP 2.0)** 双模服务端，并配备主动式终端错误流拦截与双擎 AI 诊断系统：

```
 ┌──────────────────────────┐         HTTP (Streamable / SSE)
 │    External AI Agent     │ ◄─────────────────────────────────────────┐
 │ (Claude / Cursor / Agy)  │ ─────────────────────────────────────┐    │
 └──────────────────────────┘       JSON-RPC 2.0 (Bearer Auth)     │    │
                                                                   ▼    │
 ┌──────────────────────────────────────────────────────────────────────┴───┐
 │          EmbeddedMcpHttpServer (127.0.0.1:18080 · 双模传输协议栈)        │
 │   • /mcp (Streamable HTTP: POST JSON-RPC / DELETE Session)               │
 │   • /sse + /message (HTTP Server-Sent Events 长连接流)                   │
 └────────────────────────────────────┬─────────────────────────────────────┘
                                      │
                                      ▼
 ┌──────────────────────────────────────────────────────────────────────────┐
 │               McpSecurityGateway (三级 AI 安全护栏与风险分级网关)        │
 │   • 模式 1: READ_ONLY    (仅开放只读查询、抓屏、指标与 Git 状态/Diff)    │
 │   • 模式 2: GUARDED      (高危/写操作弹窗审批: 允许执行 / 仅填草稿 / 拒绝)│
 │   • 模式 3: AUTO_APPROVE (受信环境自动放行，仍受前置高危硬防线约束)      │
 │   • 硬防线: CommandRiskClassifier + DangerousCommandFilter 无条件阻断高危│
 └────────────────────────────────────┬─────────────────────────────────────┘
                                      │ (Guice Multibinder 自动路由)
                                      ▼
 ┌──────────────────────────────────────────────────────────────────────────┐
 │                      10 大内置 MCP 核心运维 Tools                        │
 │  • bovini_list_sessions       • bovini_open_session                      │
 │  • bovini_ssh_exec            • bovini_terminal_send                     │
 │  • bovini_terminal_read       • bovini_get_metrics                       │
 │  • bovini_sftp_operation      • bovini_open_remote_editor                │
 │  • bovini_git_status [新增]   • bovini_git_diff [新增]                   │
 └──────────────────────────────────────────────────────────────────────────┘
```

#### 主动式终端错误流感知与双擎 AI 诊断 (`ai/`)
- **`TerminalErrorInterceptor`**：在终端输出流中以轻量级正则实时剥离 ANSI 控制序列，毫秒级匹配 12 类高频运维故障特征（如 `OutOfMemoryError` / Kernel OOM、端口占用 `Address already in use`、`Permission denied`、Kubernetes `CrashLoopBackOff` / `ImagePullBackOff`、Docker 守护进程异常、磁盘空间耗尽 `No space left on device`、SSH 认证失败等），并在终端右下角弹出无侵入的 `TerminalAiDiagnosticBadge` 悬浮诊断胶囊。
- **`AiDiagnosticService` 双擎架构**：
  1. **离线专家规则引擎**：零网络延迟，立即输出结构化 Markdown 根因分析与推荐修复命令；
  2. **在线大模型深度会诊**：基于 JDK 21 原生 `HttpClient`（HTTP/2 + 虚拟线程执行器）直连 OpenAI / DeepSeek / Ollama `/chat/completions` 接口，结合终端报错上下文生成可执行排障方案，并在 `AiDiagnosticDialog` 中展示。

---

### 5.3 虚拟线程全链路舱壁调度、高并发连接池与 TOFU 主机公钥防线

#### 虚拟线程与弹性平台池舱壁架构 (`AppExecutors`)
- **三大监控型虚拟线程执行器**：通过 `MonitoredExecutorService` 包装 `Thread.ofVirtual()`，无锁原子追踪在途任务（`activeVirtualTasks`）与累计完成数（`completedVirtualTasks`），划分为通用传输池（`bovini-vt-transfer`）、高并发非阻塞 IO 池（`bovini-vt-io`）与 SSHD 通道恢复专用池（`bovini-vt-sshd`）。
- **有界信号量虚拟线程执行器 (`BoundedVirtualExecutorService`)**：结合虚拟线程轻量特性与 `Semaphore` 并发度护栏，防止批量剧本广播或大规模探测打满远端目标主机句柄。
- **防载体固定 (Pinning) 平台舱壁池**：针对 Pty4J 本地进程孵化与 JNA 原生调用，独立配置 `CONNECTION_EXECUTOR`（0 核心常驻、按需弹性扩容至 16 路，超限自动平滑溢出至 `SSH_VIRTUAL_EXECUTOR`）以及采用 Tomcat 线程优先扩容模型的 `ScalingThreadPoolExecutor` (`IO_EXECUTOR`)。
- **双定时调度器物理隔离**：将 SSH 核心心跳/超时定时器（`SCHEDULER`）与远程主机 CPU/内存/磁盘采样定时器（`MONITOR_SCHEDULER`）彻底物理隔离，杜绝慢速指标采集干扰 SSH 保活心跳。

#### TOFU 主机公钥校验与中间人防御 (`BoviniServerKeyVerifier`)
- 基于 `DefaultKnownHostsServerKeyVerifier` 实现标准 **TOFU (Trust On First Use)** 机制，首次连接未知主机时自动将公钥持久化至 `~/.ssh/known_hosts`。
- 当检测到远端服务器公钥指纹与本地 `known_hosts` 历史记录不匹配时，按全局四级策略响应：
  - `PROMPT`（默认）：在 GUI 环境下调起 `HostKeyMismatchDialog`，对比展示主机地址、历史公钥指纹与当前服务器公钥指纹，警示服务器重装或 MITM 中间人劫持风险；用户确认后原子更新 `known_hosts` 实现自愈（Headless 环境自动安全阻断）；
  - `AUTO_ACCEPT`：自动接受并更新变更公钥（适用于容器/测试环境高频重建场景）；
  - `STRICT`：严格零容忍阻断一切公钥变更；
  - `OFF`：完全跳过公钥校验（等效于 `StrictHostKeyChecking=no`）。

---

### 5.4 堆外 MMAP 环形回滚缓冲区与确定性 DirectBuffer 释放体系

针对传统 Java 终端在持续运行 `tail -f` 或编译海量输出时因 JVM 堆内 `char[]` 膨胀引发频繁 Full GC 的痛点，BoviniShell 构建了 `MmapScrollbackBuffer`：

```
 终端实时输出字节流
        │
        ▼ (流式剥离 CSI/OSC ANSI 控制序列，按行切分 UTF-8)
 ┌─────────────────────────────────────────────────────────────────────────┐
 │                 MmapScrollbackBuffer (ReentrantReadWriteLock)           │
 │                                                                         │
 │  1. 堆外直接内存行索引环 (lineIndexRing: ByteBuffer.allocateDirect)     │
 │     ┌───────────────────────┬───────────────────────┬───────────────┐   │
 │     │ Entry 0 (12 Bytes)    │ Entry 1 (12 Bytes)    │ ... (200,000) │   │
 │     │ [8B Offset][4B Length]│ [8B Offset][4B Length]│               │   │
 │     └───────────┬───────────┴───────────────────────┴───────────────┘   │
 │                 │ (O(1) 逻辑行号寻址 & 环形驱逐最旧重叠行)              │
 │                 ▼                                                       │
 │  2. 内存映射环形数据文件 (dataRing: FileChannel.map READ_WRITE, 2~256MB)│
 │     ┌───────────────────────────────────────────────────────────────┐   │
 │     │ ~/.bovinishell/cache/scrollback/<session>-<uuid>.mmap         │   │
 │     └───────────────────────────────────────────────────────────────┘   │
 └─────────────────────────────────────────────────────────────────────────┘
        │
        ▼ (会话关闭 / JVM 退出钩子 / 启动孤儿文件自检)
  DirectBufferCleaner.clean(dataRing & lineIndexRing) ──► 立即解除 OS 文件映射并删除 .mmap
```

- **零 Old Gen 堆内存滞留**：单行索引仅占 12 字节堆外 Direct Memory（8 字节单调逻辑偏移 + 4 字节长度），日志正文直接落入操作系统 Page Cache 映射文件（支持在设置中配置 2MB~256MB 容量，默认 8MB）。
- **环形覆盖一致性**：当字节写指针追上最旧未驱逐行时，自动推进 `headLineSeq` 游标，杜绝半行 UTF-8 截断乱码；内置高速全文检索（`SearchHit`）与全量日志流式导出。
- **确定性反映射回收 (`DirectBufferCleaner`)**：优先通过 `sun.misc.Unsafe.invokeCleaner`（次选反射 Cleaner 链）在标签页关闭时立即解除 `MappedByteBuffer` 句柄并删除底层 `.mmap` 文件，同时在 `BoviniShellLauncher` 启动阶段自动调用 `cleanupOrphanBackingFiles()` 清理历史异常退出残留文件。

---

### 5.5 光标跟随式三层智能补全、关键字着色与 SFTP 实时 Gutter Diff 编辑器

- **光标跟随式内联自动补全 (`TerminalAutocompleteController` & `TerminalInlineCompletionProvider`)**：
  - 聚合本地历史记录（`HistoryRepository`）、快捷命令库（`CommandRepository`）与 60+ 条 Linux / Docker / K8s / Git 常用指令词典；
  - 浮窗精准跟随光标网格像素坐标（触底自动上翻），在进入备用屏幕缓冲区（Alternate Screen Buffer，如 vim / htop / less / tmux）时自动静默；支持精确前缀补齐与模糊匹配 `0x7F` (DEL) 差量替换。
- **零侵入日志关键字语义着色 (`TerminalKeywordHighlighter`)**：
  - 在 `Graphics2D.drawChars` 渲染层拦截默认前景色文本，对 `ERROR`/`FATAL`/`Exception`、`WARN`、`INFO`/`SUCCESS`、URL、`IPv4:Port` 及日期时间戳进行语义着色，配备 256 条 LRU 行缓存消除光标闪烁重绘开销。
- **SFTP / 本地在线代码编辑器 (`SftpFileEditorPanel`)**：
  - 集成 `ShellLexer` 词法着色、`ShellCodeFormatter` 一键格式化、行号边栏（`LineNumberGutter`）、`UndoManager` 撤销重做与 `Ctrl+F` 搜索栏；
  - **实时 Gutter Diff 引擎 (`GutterDiffComputer`)**：编辑远程配置文件或本地 Git 仓库文件时，经过 150ms 防抖自动比对基准版本（原始下载内容或 `git show HEAD:<file>`），在行号栏绘制新增（翡翠绿）、修改（海蓝）与删除（珊瑚红三角）标记；点击标记即可弹出 `GutterDiffPopup` 预览差异详情并支持一键局部回滚（Rollback Chunk）。

---

### 5.6 GPU 硬件加速管线、7 大区域双级 LRU 壁纸引擎与 macOS 原生窗口架构

- **跨平台 GPU 硬件渲染管线 (`GpuRenderPipeline`)**：
  - 在 `BoviniShellLauncher.main()` 首行（早于任何 AWT/Swing 初始化）自动探测操作系统并激活 macOS Metal (`sun.java2d.metal=true`)、Windows Direct3D (`sun.java2d.d3d=true`) 或 Linux OpenGL/XRender，将解码后的壁纸预转换为与 GPU 显存纹理对齐的 `TYPE_INT_ARGB_PRE` 格式。
- **7 大区域独立壁纸与双级 LRU 缓存 (`AreaWallpaperRenderer`)**：
  - 将全局界面划分为 7 大独立壁纸区域：`TERMINAL`（终端工作区）、`EXPLORER`（左侧资源管理器与云同步区）、`SYSTEM_INFO`（右侧系统信息、密钥与剧本区）、`SFTP`（底部 SFTP 与命令编辑区）、`DIALOG`（模态对话框）、`POPUP_MENU`（右键与下拉菜单）与 `FLOATING_POPOVER`（传输进度悬浮窗与 Toast 气泡）；
  - **L1 共享源图缓存 (容量 8)**：跨区域共享已解码并按区域最大分辨率裁剪的 GPU 加速源图，避免同一张 4K 壁纸重复磁盘解码；
  - **L2 离屏合成帧缓存 (容量 16)**：按 `(AreaType, path, pixelW, pixelH, arc, isDark, opacity, style, baseBgRgb)` 复合键缓存合成帧；
  - **350ms 动态缩放直通防抖**：在窗口拖拽缩放或分割条拉伸的 350ms 滑动窗口内，自动绕过 L2 离屏缓冲分配，100% 走 GPU 纹理直通绘制，彻底消灭 Live Resize 期间每帧分配大图像引发的 GC 停顿。
- **macOS 原生 AppKit Method Swizzling (`MacWindowUtils`)**：
  - 通过 JNA 调用 Objective-C Runtime 动态拦截 `-[NSTitlebarView layout]`，实现主窗口与 `DialogTitleBarPanel` (34px) 原生红绿灯的数学级垂直居中与 120ms 防抖；
  - 在 macOS 原生全屏模式下深度抑制 `NSToolbarFullScreenWindow` 下拉黑条，并在顶栏嵌入高保真矢量全屏控制按钮；所有投递至 `_dispatch_main_q` 的 JNA 回调均由静态保活集合 `ACTIVE_DISPATCH_CALLBACKS` 强引用持有直至执行完毕，彻底根除匿名闭包被 GC 提前回收导致的 `SIGSEGV` 原生崩溃。

---

### 5.7 可视化运维剧本编排、国密 SM2/SM3/SM4 与会话全景录像

- **自动化运维剧本引擎 (`PlaybookExecutionEngine` & `PlaybookPanel`)**：
  - 支持多步骤可视化编排、`${VAR}` 动态变量插值、前置探测命令（`preCheck`）、超时控制、输出正则断言（`expectedRegex`）、步骤级容错（`ignoreFailure`）与剧本级阻断策略（`ABORT` / `CONTINUE`）；
  - 每个步骤与前置检查均强制通过 `DangerousCommandFilter` 安全审计；首次启动自动初始化植入「Linux 服务器基准健康巡检」「Nginx 紧急配置校验与热重载」「Docker 容器存储修剪与健康体检」3 套标准生产剧本模板。
- **国家商用密码套件 (`NationalSmCrypto`) 与硬件密钥 (`Pkcs11HardwareKeyService`)**：
  - 基于 Bouncy Castle 1.87 实现 `SM3` 杂凑、`PBKDF2-HMAC-SM3` 密钥派生、`SM4-128-GCM` 认证加密与 `SM2 (sm2p256v1)` 非对称签名验签，全面适配国密信创合规需求；
  - `Pkcs11HardwareKeyService` 动态加载 OpenSC / YubiKey PKCS#11 原生驱动库（`.dylib` / `.dll` / `.so`），实现私钥永不出卡的高安全 SSH 免密认证。
- **Asciinema v2 会话全景录像与回放 (`SessionCastRecorder` & `SessionCastPlayer`)**：
  - 录制器采用 `LinkedBlockingQueue(10_000)` 无锁队列 + 后台虚拟线程流式刷盘，生成标准 Asciinema v2 `.cast` NDJSON 录像文件（支持输出帧 `"o"`、输入帧 `"i"` 与终端尺寸变更帧 `"r"`，内置密码输入提示自动脱敏）；
  - `SessionReplayDialog` 提供可视化时间轴拖动、暂停/继续与 `0.5x ~ 4.0x` 倍速高精度回放。

---

### 5.8 动静分离三段式生命周期与 WindowBuilder 双向可视化设计契约

全工程所有 Swing 面板与对话框严格遵循三段式生命周期，确保 **Eclipse WindowBuilder Editor** 100% 可视化双向拖拽兼容：

```java
public class FeaturePanel extends JPanel {
    // 1. 提供无参构造器以支持 WindowBuilder 反射实例化
    public FeaturePanel() {
        initComponents(); // 纯声明式静态组件树构建（每个控件独立 GridBagConstraints 实例）
        if (!Beans.isDesignTime()) {
            initData();   // 生产环境数据加载与仓储绑定（隔离设计时）
            initEvents(); // 响应式 EventBus 弱引用订阅与交互监听（隔离设计时）
        }
    }
}
```

---

## 6. 工程包结构全景索引

全工程共包含 **313 个主源码 Java 类** 与 **98 个自动化测试类**，按职责严格划分于 37 个子包中：

```
com.jgl.bovinishell
├── BoviniShellLauncher.java         # 应用主入口 (GPU 管线引导、Guice 初始化、孤儿 MMAP 清理、壁纸预热、EDT 启动)
├── ai/                              # 终端主动式 AI 故障诊断引擎
│   ├── AiDiagnosticService          # 离线专家规则库 + JDK HttpClient 在线大模型 (OpenAI/DeepSeek/Ollama) 双擎服务
│   ├── TerminalErrorInterceptor     # 终端输出流 ANSI 清洗与 12 类高频故障特征实时正则拦截器
│   └── TerminalErrorMatch           # 故障命中上下文、根因描述与推荐修复命令载体
├── config/                          # 全局配置模型与常量定义
│   ├── AppConfig / TerminalConfig   # 全局外观、7 大区域壁纸、全局选中高亮 RGB/透明度、终端与回滚缓冲配置
│   ├── CloudSyncConfig / McpConfig  # 云同步 7 大后端配置与内置 MCP / AI 诊断端点配置
│   ├── SessionConfig / KeyConfig    # 会话连接配置、PortForwardRule 端口转发规则与 SSH 密钥元数据
│   └── AppConstants / I18nKeys / AppIcons / LogDirPropertyDefiner
├── connection/                      # 统一终端连接抽象与状态机
│   ├── ConnectionManager / TerminalConnection / TerminalStateMachine / ConnectionStatus
│   └── impl/                        # SshConnectionProvider, LocalConnectionProvider, ContainerConnectionProvider, PtyProcessTtyConnector
├── container/                       # 云原生容器发现服务
│   └── ContainerDiscoveryService    # 本地 Docker 容器与 Kubernetes Pod 状态自动探测服务
├── core/                            # 微内核容器、并发调度与事件总线
│   ├── AppContext / AppModule       # Guice IoC 容器生命周期与 Multibinder 插件化绑定配置
│   ├── AppExecutors                 # 虚拟线程监控池、有界虚拟线程执行器与防固定平台舱壁线程池
│   ├── BoundedVirtualExecutorService# 基于信号量限流护栏的 JDK 21 虚拟线程执行器
│   ├── EventBusManager              # 支持类继承链派发、主线程自动投递与 WeakReference 防泄漏的事件总线
│   ├── event/                       # 25 个跨模块解耦领域事件 (Session, Sync, GitTask, Mcp, Theme, Notification 等)
│   ├── monitor/                     # 远程服务器性能监控引擎 (SystemMonitorTask, SystemMetrics, DiskMountInfo)
│   ├── progress/                    # 异步任务进度管理器 (ProgressManager, ProgressTask)
│   └── transfer/                    # 虚拟线程 + 信号量限流 SFTP 文件传输管理器 (TransferManager, TransferTask)
├── crypto/                          # 国家商用密码算法套件
│   └── NationalSmCrypto             # 基于 BouncyCastle 1.87 的 SM2 签名验签、PBKDF2-HMAC-SM3 与 SM4-128-GCM 实现
├── exception/                       # 统一三级异常体系 (BaseException -> ProgramException / ServerException / OtherException, ErrorCode)
├── infrastructure/storage/          # 原子化本地持久化基础设施
│   └── JsonFileDataStorageService   # .tmp 临时文件 + ATOMIC_MOVE 原子替换写盘与模板自动释放
├── keymanager/                      # SSH 密钥与硬件智能卡核心
│   ├── KeyManagerService            # Ed25519 (EdDSA) / RSA / ECDSA 密钥生成、校验与指纹提取
│   └── Pkcs11HardwareKeyService     # 基于 SunPKCS11 的 YubiKey / 智能卡 / HSM 硬件密钥认证服务
├── mcp/                             # 零依赖内置双模 MCP 2.0 协议总线
│   ├── server/                      # EmbeddedMcpHttpServer (Streamable HTTP /mcp 与 SSE /sse 双模服务端)
│   ├── core/                        # McpJsonRpcDispatcher, McpCapabilityRegistry, McpSessionBridge, Context
│   ├── security/                    # McpSecurityGateway (READ_ONLY / GUARDED / AUTO_APPROVE), CommandRiskClassifier
│   ├── protocol/                    # JsonRpcMessage, McpToolSchema, McpResourceSchema, McpPromptSchema
│   ├── tools/                       # 10 大内置 MCP 工具 (SessionList, SessionConnect, SshBackgroundExec, TerminalSendCommand,
│   │                                #   TerminalReadScreen, ServerMetrics, SftpFile, OpenRemoteEditor, GitStatus, GitDiff)
│   ├── resources/                   # BoviniWorkspaceResourceProvider (只读暴露活动会话、屏幕快照、监控指标与历史)
│   ├── prompts/                     # ServerDiagnosePromptProvider, TerminalErrorExplainPromptProvider
│   └── client/                      # McpClientConnection (外部 MCP 扩展客户端连接器)
├── model/                           # 核心领域模型 (AreaType 7大区域, TerminalTab, TerminalModel, CommandItem, domain/tree/*)
├── pipeline/                        # 安全指令执行责任链管道
│   ├── DefaultCommandPipeline       # 责任链编排器 (CommandPipeline, CommandFilterChain, CommandExecutionContext)
│   └── filter/                      # VariableInterpolationFilter -> DangerousCommandFilter -> HistoryAuditFilter
├── playbook/                        # 自动化运维剧本编排子系统
│   ├── Playbook / PlaybookStep      # 剧本实体与步骤模型 (变量字典、前置检查、超时、正则断言、容错策略)
│   ├── PlaybookExecutionEngine      # 有界虚拟线程异步剧本执行与高危命令拦截引擎
│   └── PlaybookRepository / JsonPlaybookRepository (内置 3 套工业标准巡检剧本自动初始化)
├── recording/                       # Asciinema v2 会话全景录像与回放子系统
│   └── SessionCastRecorder / SessionCastPlayer / SessionCastHeader / SessionCastEvent
├── repository/                      # 8 大领域仓储接口与 JSON 实现 (Config, Session, Project, Command, Script, Key, History, Notification)
├── service/                         # 应用层服务 (SessionHierarchyService 树形编排, ConfigImportExportService 多端配置迁移)
├── ssh/                             # SSH / SFTP 核心传输层
│   ├── SshClientManager             # 全局单例 Apache MINA SSHD NIO2 连接池
│   ├── BoviniServerKeyVerifier      # TOFU known_hosts 主机公钥校验器 (PROMPT / AUTO_ACCEPT / STRICT / OFF)
│   ├── SshService / SshTtyConnector # 多级 ProxyJump 跳板链、-L/-R/-D 端口转发隧道与 Shell 通道桥接
│   └── SftpService / SftpServiceImpl / SftpBrowserWidget / SftpTransferHandler / BatchDeleteResult
├── sync/                            # 零知识 E2EE 云同步与原生 Git 引擎
│   ├── CloudSyncServiceImpl         # 三路 SHA256 指纹冲突检测、自动防抖同步与滚动还原点编排
│   ├── crypto/SyncVaultCrypto       # 国际 AES-256-GCM / 国密 SM4-128-GCM + GZIP + AAD 加密信封引擎
│   ├── snapshot/SyncSnapshotAssembler # 确定性快照组装与跨平台 SSH 私钥 0600 自动重映射
│   ├── git/                         # GitEnvironmentService (原生 Git CLI 引擎), GitTaskContext
│   ├── provider/impl/               # GistCloudSyncProvider, GitRepoContentsSyncProvider, GitNativeSyncProvider,
│   │                                # WebDavCloudSyncProvider, LocalFolderCloudSyncProvider
│   └── model/                       # CloudSyncProviderType (7 类), SyncVaultEnvelope, SyncPlainSnapshot, SyncConflictInfo
├── terminal/buffer/                 # 堆外内存映射终端回滚缓冲引擎
│   ├── MmapScrollbackBuffer         # Direct 内存行索引 + MappedByteBuffer 环形日志存储、全文检索与孤儿文件清理
│   └── DirectBufferCleaner          # 基于 Unsafe.invokeCleaner 的确定性堆外内存与文件映射释放器
├── ui/                              # 现代 Swing 视图层与渲染管线
│   ├── render/GpuRenderPipeline     # 跨平台 Metal / Direct3D / OpenGL 硬件加速引导与显存纹理转换
│   ├── AreaWallpaperRenderer        # 7 大区域独立壁纸渲染器 (L1 源图 + L2 离屏帧双级 LRU 缓存 + 350ms 缩放直通)
│   ├── MainWindow / TopBarPanel / FarLeftBarPanel / FarRightBarPanel / StatusBarPanel / ToolWindowManager
│   ├── SwingTerminalPanel / TerminalAreaController / TerminalSessionManager / LocalFileBrowserWidget
│   ├── ExplorerPanel / SftpPanelWrapper / CommandEditorPanel / SystemInfoPanel / KeyManagerPanel / PlaybookPanel / McpMonitorPanel
│   ├── components/                  # RoundedCardPanel, TiledTerminalPanel, TerminalTileCard, DropdownSelectButton, MetricBar 等
│   ├── dialog/                      # SettingsDialog, NewSessionDialog, PortForwardDialog, GitCommitDialog, GitDiffDialog,
│   │   │                            # HostKeyMismatchDialog, AiDiagnosticDialog, SessionReplayDialog, DialogWallpaperSupport 等
│   │   └── settings/                # 10 大模块化设置组件 (About, ImportExport, JavaRuntime, Keymap, Mcp, ScriptEditor,
│   │                                #   SystemGeneral, TerminalConnection, ThemePackageImporter, SettingsSection)
│   ├── editor/                      # SftpFileEditorPanel, LineNumberGutter, GutterDiffComputer, GutterDiffPopup
│   ├── sync/                        # CloudSyncSidePanel, CloudSyncSettingsPanel, CloudSyncConflictDialog,
│   │                                # GitLogPanel (MVP), GitLogPresenter, GitGraphSubjectCellRenderer, GitTaskStatusBarWidget
│   ├── syntax/                      # ShellLexer, ShellToken, ShellTokenType, ShellSyntaxTheme
│   ├── terminal/                    # TerminalAutocompleteController, TerminalAiDiagnosticBadge
│   └── transfer/                    # TransferStatusBarWidget, TransferProgressPopup, TransferTaskRowPanel, FolderTransferDetailDialog
├── updater/                         # 应用内更新服务 (AutoUpdateService, ReleaseInfo, VersionComparator)
├── util/                            # 终端内联补全、输入追踪、关键字高亮与自适应选区色彩解析器
└── utils/                           # 全局核心工具集 (MacWindowUtils, ThemeUtils, I18nUtils, PasswordCrypto, FontUtils,
                                     #   IconUtils, ToastUtils, ShellCodeFormatter, PinyinUtils, IdeaScrollBarUI 等)
```

---

## 7. 快速开始与跨平台分发构建

### 7.1 开发环境要求
- **JDK 版本**: OpenJDK 21 LTS（推荐 Eclipse Temurin 21 或 GraalVM 21）
- **构建工具**: Maven 3.9+（工程已内置跨平台 Wrapper `./mvnw` 与 `mvnw.cmd`）
- **支持系统**: macOS 12+ (Apple Silicon `arm64` / Intel `x86_64`)、Windows 10/11 (64-bit)、主流 Linux 发行版

### 7.2 快速编译、测试与本地运行

```bash
# 1. 克隆代码仓库
git clone https://github.com/your-org/BoviniShell.git
cd BoviniShell

# 2. 执行全量自动化测试套件 (98 个测试类 / 451+ 测试用例)
./mvnw clean test

# 3. 打包生成单一可执行 Shaded Fat JAR
./mvnw clean package -DskipTests
# 构建产物: target/BoviniShell-1.0.0-fat.jar

# 4. 本地直接启动（推荐附加桌面低延迟 GC 与 macOS 外观参数）
java -XX:+UseG1GC -XX:+UseStringDeduplication \
     -Dapple.awt.application.appearance=system \
     -Dapple.laf.useScreenMenuBar=true \
     -jar target/BoviniShell-1.0.0-fat.jar
```

### 7.3 跨平台原生分发打包 (`packing/`)

项目在 [`packing/`](file:///Users/hhuangjjingccheng/Projects/BoviniShell/packing) 目录下提供了针对三大操作系统的轻量化与自包含打包流水线：

| 目标平台 | 打包脚本 / 清单 | 产物形态 | 架构特点 |
| :--- | :--- | :--- | :--- |
| **macOS 极简包 (~15MB)** | `bash packing/build-mac-local-jre.sh` | `.app` / `.zip` / `.dmg` | 复用宿主机 JDK (`JAVA_HOME` / Homebrew / SDKMAN)，免捆绑百兆 JRE，体积仅 ~15MB。 |
| **macOS 全量独立包 + 公证** | `bash packing/build-mac-app.sh`<br>`bash packing/mac/notarize-mac-app.sh` | 自包含 `.dmg` | 通过 `jlink` 精准裁剪 11 个核心 JDK 模块（剔除 `java.sql` 等），支持 Hardened Runtime 与 Apple 官方公证。 |
| **Windows 安装包 / MSIX** | `bash packing/build-win-local-jre.sh`<br>`packing/win/build-win-msix.ps1` | Inno Setup `.exe` / Windows Store `.msix` | 支持桌面快捷方式、开机自启与 Windows 10/11 应用商店 MSIX 标准签名分发。 |
| **Linux 多格式发行包** | `bash packing/linux/build-linux-packages.sh` | `.deb` / `.rpm` / Flatpak (`com.jgl.BoviniShell.yml`) | 符合 Freedesktop Desktop Entry 与 AppStream Metainfo 标准，支持 Flathub 沙箱规范。 |

---

## 8. 架构师深度审计：代码质量评估、重构建议与演进路线图

作为高级开发架构师，通过对全工程 **315 个主源码类（约 8.2 万行代码）与 98 个测试类** 进行全量静态扫描与架构合规性审计（对照 [`skills/SKILL-zh.md`](file:///Users/hhuangjjingccheng/Projects/BoviniShell/skills/SKILL-zh.md) 15 项核心架构准则），现给出系统架构健康度评估、已执行的即时重构优化以及后续结构化演进建议。

### 8.1 全量代码扫描健康度评估与已落地深度重构成果

通过对全工程 **313 个主源码类（约 8.2 万行代码）与 98 个测试类** 进行全量静态扫描与架构合规性审计（对照 [`skills/SKILL-zh.md`](file:///Users/hhuangjjingccheng/Projects/BoviniShell/skills/SKILL-zh.md) 15 项核心架构准则），工程已完成从 **P0 到 P2 的全面架构治理与深度重构**：

1. **【P0】SettingsDialog 模块化拆分与死代码清理**：
   - 将原内嵌在 `SettingsDialog` 中的「常规与系统设置」抽离为独立的 [`SystemGeneralSettingsPanel.java`](file:///Users/hhuangjjingccheng/Projects/BoviniShell/src/main/java/com/jgl/bovinishell/ui/dialog/settings/SystemGeneralSettingsPanel.java)（实现 `SettingsSection` 接口，统一接管 `loadFromConfig`、`applyToConfig` 与 `resetDefaults` 生命周期），并清理 `SettingsDialog` 中未使用的历史私有委托包装方法。
2. **【P1】遗留静态门面 100% 退役与冗余兼容类清理**：
   - **静态门面调用清零（24 处 → 0 处）**：将 `ExplorerPanel`、`TerminalAreaController`、`NewSessionDialog`、`PortForwardDialog`、`SshService`、`AreaWallpaperRenderer`、`AppConfig` 中残留的 24 处 `@Deprecated` 静态门面调用（`SessionManager`、`HistoryManager`、`ProjectManager`、`AppConfigManager`）全部重构为基于 Guice 的 `SessionRepository`、`HistoryRepository`、`ProjectRepository` 与 `ConfigRepository` 标准仓储调用。
   - **壁纸渲染器统一收敛**：将 `SwingTerminalPanel`、`TerminalAreaController`、`TerminalTileCard`、`LineNumberGutter`、`SftpFileEditorPanel` 中的 `TerminalWallpaperRenderer.getInstance()` 全部统一收敛至 `AreaWallpaperRenderer.forArea(AreaType.TERMINAL)`。
   - **废弃与零引用类清理**：安全移除零引用的 `LocalDataManager`、`AppException` 以及废弃分裂包 `com.jgl.bovinishell.event.CommandExecutedEvent`。
3. **【P1】MCP Git 工具 DRY 公共下沉**：
   - 将 [`GitStatusTool.java`](file:///Users/hhuangjjingccheng/Projects/BoviniShell/src/main/java/com/jgl/bovinishell/mcp/tools/GitStatusTool.java) 与 [`GitDiffTool.java`](file:///Users/hhuangjjingccheng/Projects/BoviniShell/src/main/java/com/jgl/bovinishell/mcp/tools/GitDiffTool.java) 中重复的仓库工作区目录解析逻辑统一提炼下沉至 [`GitEnvironmentService.resolveWorkspaceRepoDir(...)`](file:///Users/hhuangjjingccheng/Projects/BoviniShell/src/main/java/com/jgl/bovinishell/sync/git/GitEnvironmentService.java#L1389-L1411)。
4. **【P1】事件总线多态派发、弱引用防泄漏全覆盖与监听器泄漏修复**：
   - **多态继承链派发**：升级 [`EventBusManager.doPost()`](file:///Users/hhuangjjingccheng/Projects/BoviniShell/src/main/java/com/jgl/bovinishell/core/EventBusManager.java#L113-L139) 支持沿 `getSuperclass()` 继承链向上多态匹配。
   - **UI 弱引用订阅 100% 覆盖**：将全部 19 个 UI 面板、窗口与控制器中的 `EventBusManager.subscribe(...)` 全面升级为 `EventBusManager.subscribeWeak(this, ...)`（严格遵循 [`SKILL-zh.md §6`](file:///Users/hhuangjjingccheng/Projects/BoviniShell/skills/SKILL-zh.md#L79-L85)），彻底杜绝面板销毁后的 EventBus 强引用堆内存泄漏。
   - **悬浮窗壁纸监听器泄漏修复**：修复 [`TransferProgressPopup.dispose()`](file:///Users/hhuangjjingccheng/Projects/BoviniShell/src/main/java/com/jgl/bovinishell/ui/transfer/TransferProgressPopup.java#L611-L617) 中注册在 `AreaType.FLOATING_POPOVER` 却仅在 `AreaType.DIALOG` 上反注册的监听器泄漏缺陷。
5. **【P2】全工程正文全限定名 (No FQN) 清零、虚拟线程防固定与沙箱隔离**：
   - **正文 FQN 清零（123 处 → 0 处）**：全量清理 32 个源码文件中的正文全限定类名（严格遵循 [`SKILL-zh.md §2`](file:///Users/hhuangjjingccheng/Projects/BoviniShell/skills/SKILL-zh.md#L24-L27)）。
   - **虚拟线程防固定与现代 API**：将 `MacWindowUtils` 中的 `synchronized (RESIZE_LOCK)` 升级为 `ReentrantLock`；将 `SessionCastPlayer` 升级为 `Math.clamp`；将 `MmapScrollbackBuffer.main` 升级为 SLF4J 日志输出。
   - **单测沙箱隔离与工作区净化**：为 `JsonPlaybookRepository` 增加单元测试态 `java.io.tmpdir` 自动沙箱隔离；清理工程根目录历史 `hs_err_pid*.log`、`cp.txt`、`extensions.idx` 并加固 `.gitignore`。

---

### 8.2 后续演进方向与持续优化建议 (Continuous Architecture Evolution)

在完成上述 P0~P2 核心代码治理后，未来迭代可继续围绕以下长线方向深化：

| 演进方向 | 涉及模块 | 持续演进建议 |
| :--- | :--- | :--- |
| **壁纸与选区预览面板进一步组件化** | `SettingsDialog` | 将 `SettingsDialog` 内联的「区域背景微缩交互图」「弹框背景微缩交互图」与「终端显示预览卡片」进一步封装为独立 `SettingsSection` 子组件，使 `SettingsDialog` 纯粹承担导航树与生命周期编排职责。 |
| **双栏文件浏览器泛型骨架抽象** | `SftpBrowserWidget` / `LocalFileBrowserWidget` | 提炼泛型基类 `AbstractFileBrowserWidget<T>`，统一复用顶部路径面包屑、排序表格模型与水晶玻璃滚动视口。 |
| **终端辅助工具包命名空间融合** | `com.jgl.bovinishell.util` | 在大版本演进窗口将 `com.jgl.bovinishell.util` 下的 4 个终端渲染/补全辅助类迁入 `com.jgl.bovinishell.ui.terminal`，进一步收拢顶层包数量。 |

---

### 8.3 架构演进落地全景与下一代路线图

在不新增任何一行第三方 Maven 依赖的前提下，BoviniShell 已圆满完成第一阶段 **10 大生产级架构演进**，并正向下一代 **Autonomous SRE Agent** 迈进：

```
                              BoviniShell 架构演进中长期路线图
  ┌────────────────────────────────────────────────────────────────────────────────────────┐
  │ 阶段一：异构协议融合与云原生连接矩阵                                                   │
  │ • [已落地] Kubernetes Pod / Docker Exec 容器直连终端挂载 (ContainerConnectionProvider) │
  │ • [规划中] Serial / COM 嵌入式硬件串口调试驱动 · 嵌入式 VNC / RDP 远程图形桌面通道     │
  ├────────────────────────────────────────────────────────────────────────────────────────┤
  │ 阶段二：底层传输与终端渲染的极致性能调优                                               │
  │ • [已落地] Project Loom 虚拟线程全链路渗透与有界信号量舱壁执行器 (AppExecutors)        │
  │ • [已落地] 终端回滚缓冲区堆外 Direct 索引 + MMAP 环形文件与确定性释放 (MmapScrollback) │
  │ • [已落地] 跨平台 Metal / Direct3D / OpenGL 硬件加速管线与双级 LRU 壁纸缓存            │
  ├────────────────────────────────────────────────────────────────────────────────────────┤
  │ 阶段三：零信任企业级安全合规与国密标准扩充                                             │
  │ • [已落地] PKCS#11 硬件安全密钥 (YubiKey / HSM) 免密认证集成 (Pkcs11HardwareKeyService)│
  │ • [已落地] 国家商用密码算法套件 (SM2 / SM3 / SM4-128-GCM) 与云同步信封双栈适配         │
  │ • [已落地] SSH 主机公钥 TOFU 校验、四级安全策略与变更交互确认 (BoviniServerKeyVerifier)│
  │ • [已落地] Asciinema v2 (.cast) 会话全景无锁录制与倍速时间轴回放引擎                   │
  ├────────────────────────────────────────────────────────────────────────────────────────┤
  │ 阶段四：从内置 MCP 2.0 总线向主动式 Autonomous SRE Agent 跃迁                          │
  │ • [已落地] 内置 10 大 MCP 工具 (含原生 Git 状态与 Diff 感知) 与三级 AI 安全审批护栏    │
  │ • [已落地] 终端错误流 12 类故障特征实时拦截 + 离线专家与在线 LLM 双擎诊断              │
  │ • [已落地] 可视化自动化运维剧本 (Playbook) 编排引擎与 IDEA 级原生 Git 版本控制工作台   │
  │ • [规划中] 基于本地轻量向量索引 (Local RAG) 的历史排障日志与私有运维知识库自然语言检索 │
  ├────────────────────────────────────────────────────────────────────────────────────────┤
  │ 阶段五：跨平台交付矩阵与工程现代化演进                                                 │
  │ • [已落地] jlink 模块化极致裁剪、macOS 公证签名、Windows MSIX 与 Linux Flatpak 流水线  │
  │ • [规划中] GraalVM Native Image AOT 原生二进制编译探索，冲击 30ms 级冷启动极限         │
  └────────────────────────────────────────────────────────────────────────────────────────┘
```

---

<div align="center">

**BoviniShell** · 让运维、版本控制与 AI 协同回归极致、优雅与纯粹

*Copyright © 2026 BoviniShell Architecture Committee. All Rights Reserved.*

</div>
