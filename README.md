# BoviniShell

<div align="center">

```
  ____             _       _ ____  _          _ _ 
 | __ )  _____   _(_)_ __ (_) ___|| |__   ___| | |
 |  _ \ / _ \ \ / / | '_ \| \___ \| '_ \ / _ \ | |
 | |_) | (_) \ V /| | | | | |___) | | | |  __/ | |
 |____/ \___/ \_/ |_|_| |_|_|____/|_| |_|\___|_|_|
```

**面向云原生与 AI 协同运维时代的现代跨平台桌面终端、深度服务器诊断、原生 Git 协同与自主运维工作台**

[![JDK Version](https://img.shields.io/badge/Java-21%20LTS-orange.svg?style=flat-square&logo=openjdk)](https://openjdk.org/projects/jdk/21/)
[![UI Framework](https://img.shields.io/badge/UI-Swing%20%2B%20FlatLaf%203.7.1-blue.svg?style=flat-square)](https://www.formdev.com/flatlaf/)
[![Terminal Engine](https://img.shields.io/badge/Terminal-JetBrains%20JediTerm%203.73-green.svg?style=flat-square)](https://github.com/JetBrains/jediterm)
[![Pty Engine](https://img.shields.io/badge/Pty-JetBrains%20Pty4J%200.13.13-informational.svg?style=flat-square)](https://github.com/JetBrains/pty4j)
[![SSH Protocol](https://img.shields.io/badge/SSH-Apache%20MINA%20SSHD%202.20.1-red.svg?style=flat-square)](https://mina.apache.org/sshd-project/)
[![Crypto Suite](https://img.shields.io/badge/Crypto-BouncyCastle%201.87%20%2B%20SM2%2FSM3%2FSM4-darkred.svg?style=flat-square)](#58-可视化运维剧本编排国密-sm2sm3sm4-与会话全景录像)
[![E2EE Sync](https://img.shields.io/badge/Sync-Serverless%20E2EE%20%2B%20GitHub%2FGitee%2FGitLab-purple.svg?style=flat-square)](#51-零知识无服务器云同步多平台-git-协同与-idea-级版本控制工作台)
[![AI MCP Bus](https://img.shields.io/badge/AI%20Ops-Built--in%20MCP%202.0%20%2810%20Tools%29-teal.svg?style=flat-square)](#52-零依赖内置双模-mcp-20-服务总线与主动式-ai-双擎诊断)
[![Tests](https://img.shields.io/badge/Tests-114%20Suites%20%2F%20520%2B%20Cases-brightgreen.svg?style=flat-square)](#3-现代化技术栈矩阵)
[![License](https://img.shields.io/badge/License-Apache%202.0-lightgrey.svg?style=flat-square)](LICENSE)

[核心特性](#2-核心特性全景矩阵) • [技术栈矩阵](#3-现代化技术栈矩阵) • [分层架构拓扑](#4-系统总体分层架构拓扑) • [核心子系统剖析](#5-核心子系统架构深度剖析) • [包结构索引](#6-工程包结构全景索引) • [快速开始与打包](#7-快速开始与跨平台分发构建) • [架构审计与演进路线](#8-架构师深度审计代码质量评估优化建议与演进路线图)

</div>

---

## 目录 (Table of Contents)

- [1. 项目定位与核心架构哲学](#1-项目定位与核心架构哲学)
- [2. 核心特性全景矩阵](#2-核心特性全景矩阵)
- [3. 现代化技术栈矩阵](#3-现代化技术栈矩阵)
- [4. 系统总体分层架构拓扑](#4-系统总体分层架构拓扑)
- [5. 核心子系统架构深度剖析](#5-核心子系统架构深度剖析)
  - [5.1 零知识无服务器云同步、多平台 Git 协同与 IDEA 级版本控制工作台](#51-零知识无服务器云同步多平台-git-协同与-idea-级版本控制工作台)
  - [5.2 零依赖内置双模 MCP 2.0 服务总线与主动式 AI 双擎诊断](#52-零依赖内置双模-mcp-20-服务总线与主动式-ai-双擎诊断)
  - [5.3 独立窗口资深运维服务器深度诊断引擎 (6 大排障维度)](#53-独立窗口资深运维服务器深度诊断引擎-6-大排障维度)
  - [5.4 虚拟线程全链路舱壁调度、双模心跳连接池与 TOFU 主机公钥防线](#54-虚拟线程全链路舱壁调度双模心跳连接池与-tofu-主机公钥防线)
  - [5.5 堆外 MMAP 环形回滚缓冲区与 `-Xmx512m` 低内存确定性治理](#55-堆外-mmap-环形回滚缓冲区与--xmx512m-低内存确定性治理)
  - [5.6 光标跟随式三层智能补全、关键字着色与 SFTP 实时 Gutter Diff 编辑器](#56-光标跟随式三层智能补全关键字着色与-sftp-实时-gutter-diff-编辑器)
  - [5.7 GPU 硬件加速管线、7 大区域双级 LRU 壁纸引擎与 macOS 原生窗口自愈架构](#57-gpu-硬件加速管线7-大区域双级-lru-壁纸引擎与-macos-原生窗口自愈架构)
  - [5.8 可视化运维剧本编排、国密 SM2/SM3/SM4 与会话全景录像](#58-可视化运维剧本编排国密-sm2sm3sm4-与会话全景录像)
  - [5.9 动静分离三段式生命周期与 WindowBuilder 双向可视化设计契约](#59-动静分离三段式生命周期与-windowbuilder-双向可视化设计契约)
- [6. 工程包结构全景索引](#6-工程包结构全景索引)
- [7. 快速开始与跨平台分发构建](#7-快速开始与跨平台分发构建)
- [8. 架构师深度审计：代码质量评估、优化建议与演进路线图](#8-架构师深度审计代码质量评估优化建议与演进路线图)

---

## 1. 项目定位与核心架构哲学

`BoviniShell` 是一款面向云原生与 AI 协同运维时代、基于 **Java 21 LTS + Swing + FlatLaf** 构建的跨平台（macOS / Windows / Linux）高性能桌面运维终端与全栈 SRE 协同工作台。

在当今桌面工具被 Electron 与 Web 技术栈广泛占据、动辄吞噬数 GB 内存与高延迟跨进程通信的背景下，BoviniShell 坚持走**极致性能原生桌面架构路线**：深度融合 Java 21 Project Loom 虚拟线程 (Virtual Threads)、堆外内存映射文件 (MMAP)、Apache MINA SSHD 异步 NIO2 网络底座、JetBrains 工业级 JediTerm 终端模拟引擎以及 Java2D Metal/Direct3D 硬件加速渲染管线，在**毫秒级冷启动与 40~90MB 常驻内存开销**下，交付媲美操作系统原生品质的专业运维体验。

### 核心架构六大支柱

```
              ┌─────────────────────────────────────────────────────────┐
              │             BoviniShell 核心架构六大支柱                │
              └─────────────────────────────────────────────────────────┘
                   │                  │                   │
  ┌────────────────┴────────┐ ┌───────┴──────────────┐ ┌──┴─────────────────────────┐
  │ ① 虚拟线程 + NIO2 池化  │ │ ② 零新增依赖纵深安全 │ │ ③ 零知识同步 + 原生 Git    │
  │ 舱壁隔离与双模保活心跳  │ │ 国密/国际双栈与 TOFU │ │ GitHub/Gitee/GitLab/WebDAV │
  └─────────────────────────┘ └──────────────────────┘ └─────────────────────────────┘
                   │                  │                   │
  ┌────────────────┴────────┐ ┌───────┴──────────────┐ ┌──┴─────────────────────────┐
  │ ④ 双模 MCP + SRE 深诊   │ │ ⑤ 堆外 MMAP 低内存   │ │ ⑥ 双级 GPU LRU + Metal自愈 │
  │ 10 大工具与 6 维服务器诊│ │ 环形日志映射与反映射 │ │ 7 大区域壁纸与 Swizzling   │
  └─────────────────────────┘ └──────────────────────┘ └─────────────────────────────┘
```

1. **Project Loom 虚拟线程舱壁隔离与 NIO2 连接池化**：全局 `SshClientManager` 单例共享底层 Apache MINA SSHD 传输通道与双模自适应心跳策略；`AppExecutors` 将虚拟线程（`bovini-vt-transfer` / `bovini-vt-io` / `bovini-vt-sshd`）与防载体固定（Carrier Pinning）的弹性平台线程池结合，辅以 `BoundedVirtualExecutorService` 信号量限流护栏，支撑高并发会话与批量运维剧本执行。
2. **零新增依赖与国密/国际双栈纵深防御**：在不膨胀第三方依赖的前提下，深度整合 JDK 21 JCE、Bouncy Castle 1.87 与 `SunPKCS11`，同时支持国际标准（PBKDF2-HMAC-SHA256 + AES-256-GCM + Ed25519）与国家商用密码标准（SM2 + PBKDF2-HMAC-SM3 + SM4-128-GCM）、YubiKey/HSM 硬件密钥隔离以及 SSH TOFU 主机公钥防篡改校验。
3. **零知识无服务器云同步与 IDEA 级原生 Git 工作台**：全面支持通用本机 Git (`GIT_NATIVE`)、GitHub / Gitee / GitLab（含自建实例与多级子群组）私有仓库 API、WebDAV 与本地云盘目录；所有 Git 仓库模式严格遵循显式提交契约（拒绝后台静默自动提交），内置 1:1 复刻 IntelliJ IDEA 的 `GitLogPanel`（拓扑分支图、提交历史树、工作区变更、内联 Gutter Diff 与可视化拉取进度）。
4. **原生双模 MCP 2.0 协议总线、AI 双擎排障与 6 维 SRE 深度诊断**：基于 JDK 21 原生 `HttpServer` 构建 Streamable HTTP + SSE 双模 MCP 服务端（默认绑定 `127.0.0.1:1997`），向 Claude Desktop / Cursor / Antigravity 等 Agent 暴露 **10 大核心运维 Tools**；内置 `TerminalErrorInterceptor` 实时故障拦截 + AI 双擎诊断，以及完全独立的顶层窗口 `ServerDetailDialog` 覆盖 6 大生产排障维度并与终端反向联动。
5. **堆外 MMAP 环形回滚缓冲与 `-Xmx512m` 严苛内存治理**：通过 `MmapScrollbackBuffer`（直接内存行索引 + `MappedByteBuffer` 环形数据区，支持 2~256MB 动态容量配置）将海量终端滚动日志完全卸载至堆外页缓存，配合 `DirectBufferCleaner` 确定性解除文件映射，彻底消除超长 `tail -f` 日志引发的 Full GC。
6. **GPU 硬件加速、双级 LRU 区域壁纸与 macOS 原生自愈窗口架构**：`GpuRenderPipeline` 自动激活 macOS Metal / Windows Direct3D / Linux OpenGL；`AreaWallpaperRenderer` 覆盖 **7 大独立 UI 区域**并内置双级 LRU 显存缓存；`MacWindowUtils` 基于 Objective-C Runtime Method Swizzling 与熄屏唤醒监听器，实现 34px 红绿灯数学级居中、120Hz 原生零闪烁拖动以及长时间熄屏/锁屏唤醒后的 Metal 透明表面自动恢复。

---

## 2. 核心特性全景矩阵

| 功能维度 | 核心能力清单 | 架构与技术实现亮点 |
| :--- | :--- | :--- |
| **现代终端与容器直连** | • 工业级终端模拟与本地 PTY<br>• Docker / K8s 容器直连终端<br>• 堆外 MMAP 环形回滚缓冲区<br>• 光标跟随式三层内联自动补全<br>• 日志关键字语义着色<br>• 多终端平铺分屏与实时键盘广播<br>• 断线悬浮胶囊一键原地重连 | • JetBrains JediTerm 3.73 + Pty4J 0.13.13（Unix `/dev/ptmx`，Windows `ConPTY`）<br>• `ContainerConnectionProvider` + `ContainerDiscoveryService` 免 SDK 原生挂载 `docker/kubectl exec -it`<br>• `MmapScrollbackBuffer` (12B/行 DirectIndex + 2~256MB MMAP 环形文件) + `DirectBufferCleaner`<br>• 历史库 + 快捷脚本库 + 60+ Linux/K8s/Docker 词典，备用屏幕 (vim/htop/tmux) 自动静默<br>• `TerminalKeywordHighlighter` 256 行线程安全 LRU 缓存，高亮 ERROR/WARN/INFO/URL/IPv4/时间戳<br>• 1x1, 1x2, 2x1, 2x2 网格拖拽互换，`BroadcastAwareTtyConnector` 捕获键盘、IME 与粘贴流广播<br>• 断线保留完整屏幕上下文，Enter/Space 防抖触发原地重连 |
| **网络穿透、TOFU 与 SFTP** | • Apache MINA SSHD 全局连接池<br>• 双模自适应保活心跳与超时分级<br>• 多级 SSH 跳板机 (ProxyJump)<br>• 可视化端口转发隧道 (`-L`/`-R`/`-D`)<br>• SSH 主机公钥 TOFU 与变更拦截<br>• 虚拟线程双栏 SFTP 与传输队列<br>• SFTP/本地在线编辑器与 Gutter Diff | • `SshClientManager` 全局共享 NIO2 Selector 与虚拟线程调度，关闭标签不销毁底层传输引擎<br>• 默认启用 `keepalive@openssh.com` 双向保活且永不空闲强踢；精准区分握手超时与凭据错误<br>• 最高 5 级级联 ProxyJump，内置环路阻断，动态绑定本地回环 `LocalPortForwardingTracker`<br>• 本地转发 (`LOCAL`)、远程转发 (`REMOTE`)、动态 SOCKS5 (`DYNAMIC`) 随会话自动拉起与释放<br>• `BoviniServerKeyVerifier` 支持 `PROMPT` / `AUTO_ACCEPT` / `STRICT` / `OFF` 四级策略与 `HostKeyMismatchDialog`<br>• `TransferManager` 基于 JDK 21 虚拟线程 + 4 路信号量限流，配合底栏进度组件与悬浮卡片<br>• `SftpFileEditorPanel` 集成 `ShellLexer` 语法着色、`ShellCodeFormatter` 与 `GutterDiffComputer` 行号栏实时差异 |
| **资深 SRE 服务器深度诊断** | • 独立顶层 `JFrame` 诊断工作台<br>• 单次 RTT 采集 6 大维度 26 项探针<br>• 14 类生产基线自动告警诊断<br>• 右键一键下发排障命令至终端<br>• Markdown / JSON 巡检报告导出 | • `ServerDetailDialog` 无主窗口层级锁定 (`APPLICATION_EXCLUDE`)，支持多主机并行分屏对比与可选一键「置顶」<br>• `ServerInspectionCollector` 纯 POSIX + `/proc` 单通道合并采集：主机硬件/CPU 细分/内存构成、Top/Z/D 进程、空间/Inode/`lsblk` SSD vs HDD/磁盘 I/O、网卡丢包/路由 DNS/TCP 状态机/监听端口、Systemd/Docker/JVM/GPU/Crontab、内核参数/句柄/OOM/`dmesg`/登录审计<br>• 虚拟挂载 (`overlay/tmpfs/snap`) 一键过滤，右键直连终端执行 `lsof`、`du -shx`、`ss -tnp`、`journalctl`、`jstack` |
| **零知识云同步与原生 Git** | • 无服务器端到端加密 (E2EE)<br>• 多平台 Git 仓库与云存储后端<br>• 严禁静默提交与未初始化仓库自愈<br>• 跨机 SSH 私钥 0600 打包与凭据自愈<br>• IDEA 级 Git Log / Graph / Diff 工作台 | • 支持国际 (PBKDF2-SHA256 + AES-256-GCM) 与国密 (PBKDF2-SM3 + SM4-128-GCM) + GZIP + AAD 防篡改信封<br>• 覆盖通用 Git (`GIT_NATIVE`)、GitHub / Gitee / GitLab（支持自建域名与嵌套子组）私有仓库 API、WebDAV、本地云盘（底层兼容 Gist SPI）<br>• 全部 Git 模式禁用静默自动提交，支持空本地仓库无损拉取对齐、远端默认分支自动探测与底部状态栏进度可视化<br>• `SyncSnapshotAssembler` 自动打包私钥落盘至 `~/.bovinishell/synced-keys` (`0600`) 并支持 Git 历史链加密凭据自愈<br>• `GitLogPanel` + `GitLogPresenter` MVP 架构，`GitGraphSubjectCellRenderer` 拓扑图、分支树、`GitCommitDialog` 与 `GitDiffDialog` |
| **AI 运维协同与主动诊断** | • 零依赖内置双模 MCP 2.0 服务端<br>• 10 大核心运维与 Git 感知 Tools<br>• 工作区只读 Resources 与 Prompts<br>• 三级 AI 安全护栏与高危过滤器<br>• 终端错误流实时拦截与双擎 AI 诊断 | • 基于 JDK 原生 `HttpServer` 绑定 `127.0.0.1:1997`，支持 `/mcp` (Streamable HTTP) 与 `/sse` + `/message` 双传输<br>• 涵盖会话查询/连接、后台静默执行、终端指令注入/抓屏、性能指标、SFTP、远程编辑、Git 状态与 Diff<br>• `McpSecurityGateway` 提供 `READ_ONLY`、`GUARDED`（放行/仅填草稿/拒绝）与 `AUTO_APPROVE` 三态 + `DangerousCommandFilter`<br>• `McpMonitorPanel` 侧边栏抽屉实时流式审计调用参数、耗时与审批记录<br>• `TerminalErrorInterceptor` 毫秒级识别 12 类故障（OOM、端口冲突、K8s 崩溃等），`AiDiagnosticService` 离线规则 + 在线 LLM 双擎会诊 |
| **剧本编排、国密与审计** | • 可视化自动化运维剧本 (Playbook)<br>• 国家商用密码套件 (SM2/SM3/SM4)<br>• PKCS#11 硬件安全密钥免密登录<br>• Asciinema v2 会话全景录像与回放 | • `PlaybookExecutionEngine` 基于有界虚拟线程池，支持 `${VAR}` 插值、前置检查、正则断言与 `ABORT`/`CONTINUE` 策略<br>• `NationalSmCrypto` 基于 BouncyCastle 1.87 原生提供 SM2 签名验签、PBKDF2-HMAC-SM3 与 SM4-128-GCM 认证加密<br>• `Pkcs11HardwareKeyService` 动态桥接 `SunPKCS11`，支持 YubiKey / 智能卡 / HSM 硬件私钥隔离认证<br>• `SessionCastRecorder` 无锁队列虚拟线程异步落盘 `.cast` NDJSON，`SessionCastPlayer` 支持 0.5x~4.0x 倍速时间轴回放 |
| **GPU 渲染与原生窗口自愈** | • 跨平台 GPU 硬件加速渲染管线<br>• 7 大 UI 区域独立壁纸与双级 LRU<br>• macOS 原生红绿灯、零闪烁拖动与熄屏自愈<br>• 全局统一自定义 RGB 选区与主题包 | • `GpuRenderPipeline` 启动引导 Metal / Direct3D / OpenGL，将壁纸转换为 `TYPE_INT_ARGB_PRE` 显存兼容纹理<br>• `AreaWallpaperRenderer` 覆盖 `TERMINAL`/`EXPLORER`/`SYSTEM_INFO`/`SFTP`/`DIALOG`/`POPUP_MENU`/`FLOATING_POPOVER`<br>• L1 源图缓存 (8 项) + L2 离屏合成帧缓存 (16 帧) + 350ms 动态缩放 GPU 直通防抖，消除 Live Resize 掉帧<br>• `MacWindowUtils` 基于 JNA Method Swizzling 实现红绿灯居中、原生 120Hz 标题栏拖动与熄屏/休眠唤醒 Metal 渲染表面三段式脉冲自愈<br>• 支持自定义全局 Tree/Table/List 圆角选中高亮 RGB 与不透明度（`RoundedSelectionTable`），`ThemePackageImporter` 支持一键导入 ZIP 主题包 |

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
| **现代与国密密码学** | **Bouncy Castle** | `1.87` | 为 SSHD 提供 Ed25519 (EdDSA) 支持，并驱动国密 `SM2` / `SM3` / `SM4-128-GCM` 套件。 |
| **端到端加密与硬件密钥** | **JDK JCE & SunPKCS11** | `JDK 21` | 原生提供 PBKDF2-HMAC-SHA256、AES-256-GCM、AAD 认证绑定及 YubiKey / 智能卡 PKCS#11 硬件隔离桥接。 |
| **AI MCP 与大模型通信** | **JDK HttpServer / Client** | `JDK 21` | 零外部依赖实现本地双模 MCP 2.0 JSON-RPC 总线，以及 HTTP/2 虚拟线程异步 OpenAI / DeepSeek / Ollama / GitLab API 客户端。 |
| **数据持久化** | **Google Gson** | `2.10.1` | 驱动原子化 `.tmp` + `ATOMIC_MOVE` JSON 持久化、确定性 SHA256 快照指纹计算与 Asciinema v2 `.cast` 流式序列化。 |
| **原生系统互操作** | **JNA (Java Native Access)** | `5.14.0` | 动态桥接 macOS AppKit / Objective-C Runtime (`libobjc.A.dylib`) 与 Grand Central Dispatch (`_dispatch_main_q`)。 |
| **拼音检索与日志** | **Pinyin4j + Logback** | `2.5.1` / `1.6.6` | 支持会话/命令全拼与首字母检索及多色首字头像生成；Logback 异步滚动日志输出，杜绝 I/O 阻塞 EDT。 |
| **自动化质量门禁** | **JUnit 5 (Jupiter)** | `5.12.1` | 构建 **114 个自动化测试类、519 个测试用例（2.5 万行测试代码）**，覆盖像素级 UI 回归、密码学、并发虚拟线程、MMAP 与协议栈。 |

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
│   SystemInfoPanel · ServerDetailDialog (独立顶层 JFrame 6维诊断台) · KeyManagerPanel          │
│   McpMonitorPanel · NotificationPanel · StatusBarPanel · RoundedSelectionTable               │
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
│   EmbeddedMcpHttpServer (127.0.0.1:1997 · Streamable HTTP / SSE) · McpSecurityGateway        │
│   CommandPipeline (VariableInterpolation -> DangerousCommandFilter -> HistoryAuditFilter)    │
│   TransferManager (虚拟线程 + 信号量限流传输队列) · ProgressManager                          │
└──────────────────────────────────────────────┬───────────────────────────────────────────────┘
                                               │ (领域服务编排与智能拦截)
                                               ▼
┌──────────────────────────────────────────────────────────────────────────────────────────────┐
│                           3. 业务领域与智能服务层 (Domain & AI Ops Layer)                    │
│   ServerInspectionCollector & ServerInspectionSnapshot (26分节单次RTT探针 + 14类基线健康告警)│
│   SessionHierarchyService · ConfigImportExportService (Xshell/FinalShell/MobaXterm/Termius)  │
│   CloudSyncService (三路 SHA256 状态机) · SyncSnapshotAssembler (私钥 0600 打包与历史自愈)   │
│   GitEnvironmentService (原生 Git CLI 探测与无损分支对齐) · AutoUpdateService                │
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
│   SshClientManager (全局单例 NIO2 连接池 + 双模保活心跳) · SshService (5级 ProxyJump · 隧道) │
│   BoviniServerKeyVerifier (TOFU + 4级主机公钥策略) · SftpServiceImpl · SshTtyConnector       │
│   MmapScrollbackBuffer (堆外 Direct 索引 + MMAP 环形文件) · DirectBufferCleaner (Unsafe 释放) │
│   SyncVaultCrypto (AES-256-GCM / SM4-128-GCM + AAD) · NationalSmCrypto (SM2/SM3/SM4)         │
│   PasswordCrypto (.master.key 本机 0600 动态主密钥) · Pkcs11HardwareKeyService (YubiKey/HSM) │
│   CloudSyncProviders (GitNative · GitHub/Gitee/GitLab Repo API · WebDav · LocalFolder · Gist)│
│   JsonFileDataStorageService (.tmp + ATOMIC_MOVE 原子持久化 · sync-backups 滚动还原点)       │
└──────────────────────────────────────────────┬───────────────────────────────────────────────┘
                                               │ (Native 操作系统与硬件管线适配)
                                               ▼
┌──────────────────────────────────────────────────────────────────────────────────────────────┐
│                         5. 操作系统与原生硬件层 (OS & Hardware Layer)                        │
│   JetBrains JediTerm Core · Pty4J (Unix /dev/ptmx, Windows ConPTY) · Apache MINA SSHD (NIO2) │
│   Java2D Hardware Pipelines (macOS Metal / Windows Direct3D / Linux OpenGL & XRender)        │
│   macOS AppKit & Objective-C Runtime (JNA Method Swizzling / GCD / Display Sleep Recovery)   │
└──────────────────────────────────────────────────────────────────────────────────────────────┘
```

---

## 5. 核心子系统架构深度剖析

### 5.1 零知识无服务器云同步、多平台 Git 协同与 IDEA 级版本控制工作台

#### 国际/国密双栈零知识端到端加密 (E2EE) 与多后端协同矩阵
为在不依赖任何中心化自建后端的前提下实现跨设备无损协同，BoviniShell 构建了支持**国际标准 (AES-256-GCM) 与国家商用密码标准 (SM4-128-GCM)** 的零知识加密信封（`SyncVaultEnvelope`）与多模式仓库协同体系：

```
  明文配置快照 (SyncPlainSnapshot: 会话/文件夹/脚本/快捷命令/运维剧本/SSH密钥载荷/终端偏好)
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
  5. 推送至多元无服务器存储后端
     • Git 仓库模式 (显式 Commit 控制): 通用 Git (GIT_NATIVE) / GitHub Repo / Gitee Repo / GitLab Repo (v4 API, 支持自建实例与多级子组)
     • 加密信封模式 (SyncVaultEnvelope): 标准 WebDAV (坚果云/Nextcloud/群晖/Alist) / 本地挂载云盘 (iCloud/OneDrive/Dropbox)
```

- **严禁后台静默提交契约**：在全部 4 种 Git 仓库模式（`GIT_NATIVE` / `GITHUB_REPO` / `GITEE_REPO` / `GITLAB_REPO`）下，启动检查、设置点击「应用/确定」以及常规同步绝不在后台静默生成自动 Commit，所有版本提交均由用户在左侧 Commit 面板显式掌控。
- **未初始化本地仓库无损拉取与底部进度可视化**：当本地配置目录存在未追踪文件且尚未产生首个 Commit 时，自动通过 `fetch + symbolic-ref + update-ref + reset --mixed` 无损对齐远端分支历史（并通过 `git ls-remote --symref` 自动识别远端默认分支），所有后端拉取过程均在底部状态栏实时渲染与 IDEA `Git Update` 一致的动态进度条。
- **跨平台 SSH 私钥 `0600` 重映射与历史凭据自愈**：`SyncSnapshotAssembler` 自动打包私钥落盘至 `~/.bovinishell/synced-keys`（强制 `0600` POSIX 权限）并重写本地路径，同时支持从 Git 历史提交链自动回溯修复异常缺失的加密凭据。
- **本地防丢滚动还原点 (`sync-backups`) 与三路冲突合并**：每次云端拉取前自动生成时间戳 ZIP 滚动备份（保留最近 5 份），三路 SHA256 状态机精准驱动 `CloudSyncConflictDialog`（智能合并 / 保留本地 / 保留云端）。

#### 1:1 复刻 IntelliJ IDEA 的原生 Git 版本控制工作台
- **`GitLogPanel` & `GitLogPresenter` (MVP 架构)**：底部独立工具窗口，左栏提供本地/远端分支与 Tag 检索树（`BranchTreeCellRenderer`），中栏通过 `GitGraphSubjectCellRenderer` 绘制多分支拓扑演进图，右栏展示提交详情与变更文件树（`CommitFileListCellRenderer`），并内置 Git Console 实时命令流水标签页。
- **可视化 Commit / Diff 闭环**：左侧 `CloudSyncSidePanel` 实时追踪工作区变更文件，配合 `GitCommitDialog`、`GitDiffDialog` 与未配置防污拦截守卫，交付纯净的 IDE 级版本控制体验。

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
 │          EmbeddedMcpHttpServer (127.0.0.1:1997 · 双模传输协议栈)         │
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
 │  • bovini_git_status          • bovini_git_diff                          │
 └──────────────────────────────────────────────────────────────────────────┘
```

#### 主动式终端错误流感知与双擎 AI 诊断 (`ai/`)
- **`TerminalErrorInterceptor`**：在终端输出流中实时剥离 ANSI 控制序列，毫秒级匹配 12 类高频运维故障特征（如 `OutOfMemoryError` / Kernel OOM、端口冲突 `Address already in use`、`Permission denied`、Kubernetes `CrashLoopBackOff` / `ImagePullBackOff`、Docker 守护进程异常、磁盘空间耗尽 `No space left on device` 等），并在终端右下角弹出无侵入的 `TerminalAiDiagnosticBadge` 悬浮诊断胶囊。
- **`AiDiagnosticService` 双擎架构**：结合零延迟**离线专家规则引擎**与基于 JDK 21 原生 `HttpClient` 的**在线大模型深度会诊**（兼容 OpenAI / DeepSeek / Ollama），在 `AiDiagnosticDialog` 中生成可直接回填终端执行的修复方案。

---

### 5.3 独立窗口资深运维服务器深度诊断引擎 (6 大排障维度)

点击右侧系统信息面板的「系统信息」按钮，将拉起完全独立的顶层 `JFrame` 诊断工作台（`ServerDetailDialog`）：

- **无主独立窗口架构 (`APPLICATION_EXCLUDE`)**：不绑定主窗口 `owner`，彻底解除层级钉死与模态阻塞，支持自由移至屏幕一侧或副屏对照终端排障、独立最小化、多台服务器并行开启同屏对比，以及顶栏一键切换「置顶」与自动轮询（3s / 5s / 10s）。
- **单次 RTT 合并探针 (`ServerInspectionCollector`)**：仅开启一个只读 SSH Exec 通道，单次往返在亚秒级完成 26 个分节采集：
  1. **总览与健康诊断**：14 类基线告警自动判定（高 Load、高 `iowait`/`steal`、内存/Swap 耗尽、僵尸/D 态进程、空间/Inode >= 85%、`CLOSE_WAIT`/`TIME_WAIT` 堆积、失败服务、OOM Killer、句柄高水位），展示 CPU 细分（`us/sy/wa/st/id`）、内存构成（`Buffers/Cached/Slab`）及完整硬件/内核/虚拟化/NTP 基线。
  2. **进程与资源热点**：Top CPU / Top 内存 / 异常进程（`Z` 僵尸、`D` 不可中断）实时过滤，右键一键向当前 SSH 终端下发 `lsof -p`、`/proc/PID/status`、线程栈或带二次确认的 `kill -15`。
  3. **存储、Inode 与磁盘 I/O**：一键隐藏 `overlay/tmpfs/snap` 虚拟挂载，并列呈现空间与 Inode 水位、`lsblk -P` 物理块设备（自动识别 SSD/NVMe 与 HDD）及 `/proc/diskstats` 读写吞吐，右键支持 `du -shx` 大目录与小文件 Inode 热点定位。
  4. **网络、TCP 状态与监听端口**：`ESTABLISHED / TIME_WAIT / CLOSE_WAIT / LISTEN / SYN_RECV` 状态分布卡片、默认路由与 DNS、`ss -tulnp` 监听端口与进程映射搜索，以及全网卡吞吐与丢包错包统计。
  5. **服务与容器运行时**：Systemd 失败/活跃服务（右键查 `systemctl status` / `journalctl`）、Docker / Podman 容器（右键查 `logs` / `stats`）、JVM 进程（`jps`，右键 `jstat` / `jstack`）、NVIDIA GPU（`nvidia-smi`）与用户 Crontab。
  6. **内核参数、句柄与安全审计**：`fs.file-nr` 全局句柄水位、`ulimit`、`somaxconn`、`swappiness`、`ip_local_port_range`、`tcp_tw_reuse`、`overcommit_memory`、SELinux / 防火墙、SSH 失败登录统计、OOM Killer 历史记录、`dmesg` 严重错误与 `last` 登录审计；支持一键导出 Markdown / JSON 完整巡检报告。

---

### 5.4 虚拟线程全链路舱壁调度、双模心跳连接池与 TOFU 主机公钥防线

- **虚拟线程与弹性平台池舱壁架构 (`AppExecutors`)**：
  - 划分为三大监控型虚拟线程执行器（`bovini-vt-transfer` / `bovini-vt-io` / `bovini-vt-sshd`）、有界信号量虚拟线程执行器（`BoundedVirtualExecutorService`）以及防载体固定平台池（`CONNECTION_EXECUTOR` / `IO_EXECUTOR`）。
  - 将 SSH 核心心跳/超时定时器（`SCHEDULER`）与远程主机监控采样定时器（`MONITOR_SCHEDULER`）彻底物理隔离。
- **双模保活心跳与精准异常分级 (`SshClientManager` & `SshService`)**：
  - 默认禁用客户端 10 分钟空闲强踢，启用 `keepalive@openssh.com` 双向保活心跳；当用户显式开启自定义客户端空闲断开时，自动切换为会话级 `SSH_MSG_IGNORE` 单向保活（维持 NAT 活性且不干扰空闲计时器）。
  - 精准识别认证握手超时（`TimeoutException` -> `SERVER_TIMEOUT`）与凭据错误（`SERVER_SSH_AUTH_FAILED`），自动回收挂起会话并抑制已关闭占位标签页的过期报错弹窗。
- **TOFU 主机公钥校验与中间人防御 (`BoviniServerKeyVerifier`)**：支持 `PROMPT`（默认弹窗对比新旧指纹并原子自愈 `known_hosts`）、`AUTO_ACCEPT`、`STRICT`、`OFF` 四级安全策略。

---

### 5.5 堆外 MMAP 环形回滚缓冲区与 `-Xmx512m` 低内存确定性治理

针对传统 Java 终端在持续运行 `tail -f` 或编译海量输出时因堆内 `char[]` 膨胀引发频繁 Full GC 的痛点，BoviniShell 构建了 `MmapScrollbackBuffer`：

```
 终端实时输出字节流
        │
        ▼ (流式剥离 CSI/OSC ANSI 控制序列，按行切分 UTF-8)
 ┌─────────────────────────────────────────────────────────────────────────┐
 │                 MmapScrollbackBuffer (ReentrantReadWriteLock)           │
 │  1. 堆外直接内存行索引环 (lineIndexRing: 12 Bytes/行 DirectByteBuffer)  │
 │  2. 内存映射环形数据文件 (dataRing: FileChannel.map READ_WRITE, 2~256MB)│
 └─────────────────────────────────────────────────────────────────────────┘
        │
        ▼ (会话关闭 / JVM 退出钩子 / 启动孤儿文件自检)
  DirectBufferCleaner.clean(dataRing & lineIndexRing) ──► 立即解除 OS 文件映射并删除 .mmap
```

- **零 Old Gen 堆内存滞留**：单行索引仅占 12 字节 Direct Memory，日志正文直接落入 OS Page Cache 映射文件（支持 2MB~256MB 动态容量配置，默认 8MB），内置高速全文检索与流式导出。
- **确定性反映射回收 (`DirectBufferCleaner`)**：通过 `Unsafe.invokeCleaner` 在标签页关闭时立即解除文件映射并删除 `.mmap` 文件，并在启动阶段自动清理异常残留文件与执行堆内存瘦身（Post-startup memory trim）。

---

### 5.6 光标跟随式三层智能补全、关键字着色与 SFTP 实时 Gutter Diff 编辑器

- **光标跟随式内联自动补全 (`TerminalAutocompleteController` & `TerminalInlineCompletionProvider`)**：聚合历史记录、快捷命令库与 60+ 条常用运维指令词典；浮窗精准跟随光标像素坐标（触底上翻），进入备用屏幕（vim / htop / tmux）自动静默。
- **零侵入日志关键字语义着色 (`TerminalKeywordHighlighter`)**：在渲染层拦截默认前景色文本，高亮 `ERROR`/`FATAL`/`WARN`/`INFO`/URL/`IPv4:Port`/时间戳，配备 256 条 LRU 行缓存消除重绘开销。
- **SFTP / 本地在线代码编辑器 (`SftpFileEditorPanel`)**：集成 `ShellLexer` 词法着色、`ShellCodeFormatter` 一键格式化与 **实时 Gutter Diff 引擎 (`GutterDiffComputer`)**，点击行号栏差异标记即可通过 `GutterDiffPopup` 预览变更并一键局部回滚（Rollback Chunk）。

---

### 5.7 GPU 硬件加速管线、7 大区域双级 LRU 壁纸引擎与 macOS 原生窗口自愈架构

- **跨平台 GPU 硬件渲染管线 (`GpuRenderPipeline`)**：在 `main()` 首行自动激活 macOS Metal (`sun.java2d.metal=true`)、Windows Direct3D 或 Linux OpenGL/XRender，预转换壁纸为 `TYPE_INT_ARGB_PRE` 显存兼容纹理。
- **7 大区域独立壁纸与双级 LRU 缓存 (`AreaWallpaperRenderer`)**：覆盖 `TERMINAL` / `EXPLORER` / `SYSTEM_INFO` / `SFTP` / `DIALOG` / `POPUP_MENU` / `FLOATING_POPOVER` 7 大区域，结合 L1 共享源图缓存（8 项）、L2 离屏合成帧缓存（16 帧）与 350ms 动态缩放 GPU 直通防抖。
- **macOS 原生窗口控制与熄屏唤醒自愈引擎 (`MacWindowUtils`)**：
  - 通过 JNA + Objective-C Runtime Method Swizzling 统一接管主窗口、`JDialog` 与独立 `JFrame`（`applyStandaloneWindowTrafficLights`）的 34px 透明标题栏红绿灯居中对齐，直接交由 AppKit 原生接管 120Hz 硬件级无闪烁窗口拖动，并深度抑制全屏 `NSToolbarFullScreenWindow` 下拉黑条。
  - 注册 macOS `ScreenSleepListener` / `SystemSleepListener` / `UserSessionListener` 生命周期守护，在长时间熄屏、系统休眠或锁屏唤醒时自动触发三段式脉冲（`RepaintManager` Volatile 缓冲刷新 + AppKit `setNeedsDisplay:YES`），彻底根除透明毛玻璃窗口唤醒后 Metal 纹理丢失空白的问题。

---

### 5.8 可视化运维剧本编排、国密 SM2/SM3/SM4 与会话全景录像

- **自动化运维剧本引擎 (`PlaybookExecutionEngine` & `PlaybookPanel`)**：支持多步骤可视化编排、`${VAR}` 动态插值、前置探测命令、超时控制、正则断言与容错策略，强制通过 `DangerousCommandFilter` 审计，内置 3 套标准生产巡检剧本模板。
- **国家商用密码套件 (`NationalSmCrypto`) 与硬件密钥 (`Pkcs11HardwareKeyService`)**：基于 Bouncy Castle 1.87 提供 `SM2` / `PBKDF2-HMAC-SM3` / `SM4-128-GCM` 全套国密能力，并支持 OpenSC / YubiKey PKCS#11 私钥永不出卡免密认证。
- **Asciinema v2 会话全景录像与回放 (`SessionCastRecorder` & `SessionCastPlayer`)**：无锁队列 + 虚拟线程流式刷盘生成标准 `.cast` 录像（内置密码输入自动脱敏），`SessionReplayDialog` 支持时间轴拖动与 `0.5x ~ 4.0x` 倍速回放。

---

### 5.9 动静分离三段式生命周期与 WindowBuilder 双向可视化设计契约

全工程 Swing 面板遵循三段式生命周期，确保 **Eclipse WindowBuilder Editor** 可视化双向拖拽兼容：

```java
public class FeaturePanel extends JPanel {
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

全工程共包含 **314 个主源码 Java 类**、**114 个自动化测试类（520+ 个测试用例）** 与 **80 项资源文件**，按职责严格划分于 36 个子包中：

```
com.jgl.bovinishell
├── BoviniShellLauncher.java         # 应用主入口 (GPU 管线引导、Guice 初始化、孤儿 MMAP 清理、壁纸预热、内存瘦身、EDT 启动)
├── ai/                              # 终端主动式 AI 故障诊断引擎
│   ├── AiDiagnosticService          # 离线专家规则库 + JDK HttpClient 在线大模型 (OpenAI/DeepSeek/Ollama) 双擎服务
│   ├── TerminalErrorInterceptor     # 终端输出流 ANSI 清洗与 12 类高频故障特征实时正则拦截器
│   └── TerminalErrorMatch           # 故障命中上下文、根因描述与推荐修复命令载体
├── config/                          # 全局配置模型与常量定义
│   ├── AppConfig / TerminalConfig   # 全局外观、7 大区域壁纸、全局选中高亮 RGB/透明度、终端与回滚缓冲配置
│   ├── CloudSyncConfig / McpConfig  # 云同步多后端配置 (含 GitLab 自建实例推导) 与内置 MCP / AI 诊断端点配置
│   ├── SessionConfig / KeyConfig    # 会话连接配置、PortForwardRule 端口转发规则与 SSH 密钥元数据
│   └── AppConstants / I18nKeys / AppIcons / LogDirPropertyDefiner
├── connection/                      # 统一终端连接抽象与状态机
│   ├── ConnectionManager / TerminalConnection / TerminalStateMachine / ConnectionStatus
│   └── impl/                        # SshConnectionProvider, LocalConnectionProvider, ContainerConnectionProvider, PtyProcessTtyConnector
├── container/                       # 云原生容器发现服务
│   └── ContainerDiscoveryService    # 本地 Docker 容器与 Kubernetes Pod 状态自动探测服务
├── core/                            # 微内核容器、并发调度、服务器监控与事件总线
│   ├── AppContext / AppModule       # Guice IoC 容器生命周期与 Multibinder 插件化绑定配置
│   ├── AppExecutors                 # 虚拟线程监控池、有界虚拟线程执行器、防固定平台池与物理隔离监控调度器
│   ├── BoundedVirtualExecutorService# 基于信号量限流护栏的 JDK 21 虚拟线程执行器
│   ├── EventBusManager              # 支持类继承链派发、主线程自动投递与 WeakReference 防泄漏的事件总线
│   ├── event/                       # 25 个跨模块解耦领域事件 (Session, Sync, GitTask, Mcp, Theme, Notification 等)
│   ├── monitor/                     # 服务器监控与资深 SRE 巡检引擎 (SystemMonitorTask, ServerInspectionCollector, ServerInspectionSnapshot)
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
│   ├── server/                      # EmbeddedMcpHttpServer (127.0.0.1:1997 · Streamable HTTP /mcp 与 SSE /sse 双模服务端)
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
│   ├── SshClientManager             # 全局单例 Apache MINA SSHD NIO2 连接池与双模自适应保活心跳
│   ├── BoviniServerKeyVerifier      # TOFU known_hosts 主机公钥校验器 (PROMPT / AUTO_ACCEPT / STRICT / OFF)
│   ├── SshService / SshTtyConnector # 多级 ProxyJump 跳板链、-L/-R/-D 端口转发、超时异常精准分级与 Shell 通道桥接
│   └── SftpService / SftpServiceImpl / SftpBrowserWidget / SftpTransferHandler / BatchDeleteResult
├── sync/                            # 零知识 E2EE 云同步与原生 Git 引擎
│   ├── CloudSyncServiceImpl         # 三路 SHA256 指纹冲突检测、非静默提交守卫、底部拉取进度派发与滚动还原点编排
│   ├── crypto/SyncVaultCrypto       # 国际 AES-256-GCM / 国密 SM4-128-GCM + GZIP + AAD 加密信封引擎
│   ├── snapshot/SyncSnapshotAssembler # 确定性快照组装、SSH 私钥 0600 重映射与 Git 历史提交链凭据自愈
│   ├── git/                         # GitEnvironmentService (原生 Git CLI、空仓库无损拉取对齐与默认分支探测)
│   ├── provider/impl/               # GitNativeSyncProvider, GitRepoContentsSyncProvider (GitHub/Gitee/GitLab),
│   │                                # WebDavCloudSyncProvider, LocalFolderCloudSyncProvider, GistCloudSyncProvider
│   └── model/                       # CloudSyncProviderType, SyncVaultEnvelope, SyncPlainSnapshot, SyncConflictInfo
├── terminal/buffer/                 # 堆外内存映射终端回滚缓冲引擎
│   ├── MmapScrollbackBuffer         # Direct 内存行索引 + MappedByteBuffer 环形日志存储、全文检索与孤儿文件清理
│   └── DirectBufferCleaner          # 基于 Unsafe.invokeCleaner 的确定性堆外内存与文件映射释放器
├── ui/                              # 现代 Swing 视图层与渲染管线
│   ├── render/GpuRenderPipeline     # 跨平台 Metal / Direct3D / OpenGL 硬件加速引导与显存纹理转换
│   ├── AreaWallpaperRenderer        # 7 大区域独立壁纸渲染器 (L1 源图 + L2 离屏帧双级 LRU 缓存 + 350ms 缩放直通)
│   ├── MainWindow / TopBarPanel / FarLeftBarPanel / FarRightBarPanel / StatusBarPanel / ToolWindowManager
│   ├── SwingTerminalPanel / TerminalAreaController / TerminalSessionManager / LocalFileBrowserWidget
│   ├── ExplorerPanel / SftpPanelWrapper / CommandEditorPanel / SystemInfoPanel / KeyManagerPanel / PlaybookPanel / McpMonitorPanel
│   ├── components/                  # RoundedCardPanel, RoundedSelectionTable, FileBrowserTableSupport, TiledTerminalPanel, DropdownSelectButton, MetricBar 等
│   ├── dialog/                      # ServerDetailDialog (独立顶层 JFrame), SettingsDialog, NewSessionDialog, PortForwardDialog,
│   │   │                            # GitCommitDialog, GitDiffDialog, HostKeyMismatchDialog, AiDiagnosticDialog,
│   │   │                            # SessionReplayDialog, DialogTitleBarPanel, DialogWallpaperSupport 等
│   │   └── settings/                # 10 大模块化设置组件 (About, ImportExport, JavaRuntime, Keymap, Mcp, ScriptEditor,
│   │                                #   SystemGeneral, TerminalConnection, ThemePackageImporter, SettingsSection)
│   ├── editor/                      # SftpFileEditorPanel, LineNumberGutter, GutterDiffComputer, GutterDiffPopup
│   ├── sync/                        # CloudSyncSidePanel, CloudSyncSettingsPanel, CloudSyncConflictDialog,
│   │                                # GitLogPanel (MVP), GitLogPresenter, GitGraphSubjectCellRenderer, GitTaskStatusBarWidget
│   ├── syntax/                      # ShellLexer, ShellToken, ShellTokenType, ShellSyntaxTheme
│   ├── terminal/                    # TerminalAutocompleteController, TerminalInlineCompletionProvider, TerminalInputLineTracker,
│   │                                # TerminalKeywordHighlighter, TerminalSelectionColorResolver, TerminalAiDiagnosticBadge
│   └── transfer/                    # TransferStatusBarWidget, TransferProgressPopup, TransferTaskRowPanel, FolderTransferDetailDialog
├── updater/                         # 应用内更新服务 (AutoUpdateService, ReleaseInfo, VersionComparator)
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
git clone https://github.com/hhuangjjingccheng/BoviniShell.git
cd BoviniShell

# 2. 执行全量自动化测试套件 (114 个测试类 / 519 个测试用例)
./mvnw clean test

# 3. 打包生成单一可执行 Shaded Fat JAR
./mvnw clean package -DskipTests
# 构建产物: target/BoviniShell-1.0.0-fat.jar

# 4. 本地直接启动（推荐附加桌面低延迟 GC、低内存护栏与 macOS 外观参数）
java -Xmx512m -XX:+UseG1GC -XX:+UseStringDeduplication \
     -Dapple.awt.application.appearance=system \
     -Dapple.laf.useScreenMenuBar=true \
     -jar target/BoviniShell-1.0.0-fat.jar
```

### 7.3 跨平台原生分发打包 (`packing/` & GitHub Actions)

项目在 [`packing/`](file:///Users/hhuangjjingccheng/Projects/BoviniShell/packing) 与 [`.github/workflows/`](file:///Users/hhuangjjingccheng/Projects/BoviniShell/.github/workflows) 下提供了完整的持续集成（`ci.yml` 双系统矩阵测试门禁）与多平台原生安装包构建流水线（`build-release.yml`）：

| 目标平台 | 打包脚本 / 清单 | 产物形态 | 架构特点 |
| :--- | :--- | :--- | :--- |
| **macOS 极简包 (~15MB)** | `bash packing/build-mac-local-jre.sh` | `.app` / `.zip` / `.dmg` | 复用宿主机 JDK (`JAVA_HOME` / Homebrew / SDKMAN)，免捆绑百兆 JRE，体积仅 ~15MB。 |
| **macOS 全量独立包 + 公证** | `bash packing/build-mac-app.sh`<br>`bash packing/mac/notarize-mac-app.sh` | 自包含 `.dmg` | 通过 `jlink` 精准裁剪 11 个核心 JDK 模块（剔除 `java.sql` 等），支持 Hardened Runtime 与 Apple 官方公证。 |
| **Windows 安装包 / MSIX** | `bash packing/build-win-local-jre.sh`<br>`packing/win/build-win-msix.ps1` | Inno Setup `.exe` / Windows Store `.msix` | 支持桌面快捷方式、开机自启与 Windows 10/11 应用商店 MSIX 标准签名分发。 |
| **Linux 多格式发行包** | `bash packing/linux/build-linux-packages.sh` | `.deb` / `.rpm` / Flatpak (`com.jgl.BoviniShell.yml`) | 符合 Freedesktop Desktop Entry 与 AppStream Metainfo 标准，支持 Flathub 沙箱规范。 |

---

## 8. 架构师深度审计：代码质量评估、优化建议与演进路线图

通过对全工程 **314 个主源码类与 114 个自动化测试类（520+ 个测试用例）** 进行全量静态扫描与架构合规性审计（对照 [`skills/SKILL-zh.md`](file:///Users/hhuangjjingccheng/Projects/BoviniShell/skills/SKILL-zh.md) 15 项核心架构准则），总结当前已落地的架构治理成果与下一阶段长线演进清单。

### 8.1 已落地的核心架构治理成果 (P0 ~ P3 全面闭环)

1. **【P0】状态化服务作用域修正、跨机 PBKDF2 口令派生与版本库净化**：
   - 修正 `AppModule` 中状态化 `SshService` 的误单例绑定为原型作用域，杜绝多会话并发串线风险；
   - 在 `PasswordCrypto` 中新增基于 `PBKDF2-HMAC-SHA256` / `PBKDF2-HMAC-SM3`（210,000 次迭代）的跨设备共享口令三级解密与本机 `.master.key`（`0600` 权限）双轨隔离机制；
   - 解绑历史被追踪日志 `logs/bovinishell.log`、加固 `.gitignore` 并补齐根目录 Apache 2.0 `LICENSE` 与 [`md/用户手册.md`](file:///Users/hhuangjjingccheng/Projects/BoviniShell/md/%E7%94%A8%E6%88%B7%E6%89%8B%E5%86%8C.md)。
2. **【P1】连接保活稳定性、macOS 原生窗口自愈、组件去重与国际化收口**：
   - 修复 SSH 保活心跳与客户端空闲超时冲突（默认永不空闲强踢），精准分离认证握手超时（`SERVER_TIMEOUT`）与凭据错误（`SERVER_SSH_AUTH_FAILED`），并抑制已关闭占位标签页的延迟弹窗；
   - 统一 `DialogTitleBarPanel` 34px 透明标题栏与 AppKit 原生 120Hz 零闪烁拖动，落地独立顶层 `JFrame` 红绿灯居中与熄屏唤醒后的 Metal 透明表面三段式脉冲自动恢复；
   - 提炼 `FileBrowserTableSupport` 与 `RoundedSelectionTable` 消除双栏 SFTP/本地文件浏览器及多处圆角表格近 400 行重复代码；清理 `TerminalAreaController` 全部遗留 `TODO` 空桩，并将新增诊断面板核心词条纳入三套 `messages*.properties` 国际化资源。
3. **【P2】7 个 `@Deprecated` 历史兼容类彻底退役与双工具包合一**：
   - 全量迁移测试中的历史门面调用，物理删除 `AppConfigManager`、`SessionManager`、`HistoryManager`、`ProjectManager`、`ScriptManager`、`TerminalWallpaperRenderer` 与 `KeyManagerDialog` 共 7 个废弃兼容类；
   - 将原分裂的 `com.jgl.bovinishell.util` 包下 4 个终端补全/高亮辅助类统一并入 `com.jgl.bovinishell.ui.terminal`。
4. **【P3】构建智能镜像切换、三端 CI 矩阵与自动化架构合规门禁**：
   - 优化 `pom.xml` 移除冗余属性，并通过 `!env.CI` Profile 实现本地开发自动启用阿里云镜像、GitHub Actions 海外 Runner 自动直连 Maven Central；
   - 升级 `.github/workflows/ci.yml` 覆盖 `macos-latest` / `ubuntu-latest` / `windows-latest` 三大操作系统矩阵；
   - 新增 `ArchitectureComplianceTest` 自动化架构门禁单测，对 `SshService` 原型作用域、废弃类禁回潮、禁 `printStackTrace`/`System.out`/`TODO` 以及 UI 层强制 `subscribeWeak` 进行每次构建自动拦截。

---

### 8.2 下一阶段长线重构方向 (Continuous Evolution)

| 演进阶段 | 涉及模块 | 持续精进方向 |
| :---: | :--- | :--- |
| **Phase A** | `SettingsDialog` | 将 `SettingsDialog` 内联的外观选区、7 大区域壁纸微缩预览、弹框壁纸微缩预览与终端显示进一步拆分为独立 `SettingsSection` 子面板，将宿主窗口精简至 600 行以内。 |
| **Phase B** | `MacWindowUtils` / `GitEnvironmentService` | 按单一职责将 `MacWindowUtils` 拆分为 ObjC 桥接、标题栏、全屏与唤醒守护 4 个协作者类；将 `GitEnvironmentService` 拆分为 CLI 进程执行器与拓扑图解析器。 |
| **Phase C** | `ServerDetailDialog` | 将 6 大运维诊断分类卡片进一步拆分为独立子视图面板组件，支持插件化扩展自定义巡检页签。 |

---

### 8.3 下一代架构演进路线图 (Roadmap)

```
                              BoviniShell 架构演进中长期路线图
  ┌────────────────────────────────────────────────────────────────────────────────────────┐
  │ 阶段一：异构协议融合与云原生连接矩阵                                                   │
  │ • [已落地] Kubernetes Pod / Docker Exec 容器直连终端挂载 (ContainerConnectionProvider) │
  │ • [规划中] Serial / COM 嵌入式硬件串口调试驱动 · 嵌入式 VNC / RDP 远程图形桌面通道     │
  ├────────────────────────────────────────────────────────────────────────────────────────┤
  │ 阶段二：底层传输、深度可观测性与终端渲染极致调优                                       │
  │ • [已落地] Project Loom 虚拟线程全链路渗透与有界信号量舱壁执行器 (AppExecutors)        │
  │ • [已落地] 终端回滚缓冲区堆外 Direct 索引 + MMAP 环形文件与确定性释放 (MmapScrollback) │
  │ • [已落地] 跨平台 Metal / Direct3D / OpenGL 硬件加速、双级 LRU 壁纸与 macOS 熄屏自愈   │
  │ • [已落地] 独立顶层窗口 6 大维度资深 SRE 服务器深度诊断台与终端排障闭环                │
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
  │ • [已落地] 可视化自动化运维剧本 (Playbook) 编排与 GitHub/Gitee/GitLab 原生版本控制工作台│
  │ • [规划中] 基于本地轻量向量索引 (Local RAG) 的历史排障日志与私有运维知识库自然语言检索 │
  ├────────────────────────────────────────────────────────────────────────────────────────┤
  │ 阶段五：跨平台交付矩阵与工程现代化演进                                                 │
  │ • [已落地] jlink 模块化极致裁剪、macOS 公证签名、Windows MSIX 与 Linux Flatpak 流水线  │
  │ • [规划中] GraalVM Native Image AOT 原生二进制编译探索，冲击 30ms 级冷启动极限         │
  └────────────────────────────────────────────────────────────────────────────────────────┘
```

---

<div align="center">

**BoviniShell** · 让运维、可观测性、版本控制与 AI 协同回归极致、优雅与纯粹

*Copyright © 2026 BoviniShell Architecture Committee. All Rights Reserved.*

</div>
