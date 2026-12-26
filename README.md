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

[![JDK Version](https://img.shields.io/badge/Java-25%20LTS%20%2B%20Leyden%20AOT-orange.svg?style=flat-square&logo=openjdk)](https://openjdk.org/projects/jdk/25/)
[![UI Framework](https://img.shields.io/badge/UI-Swing%20%2B%20FlatLaf%203.7.1-blue.svg?style=flat-square)](https://www.formdev.com/flatlaf/)
[![Terminal Engine](https://img.shields.io/badge/Terminal-JetBrains%20JediTerm%203.73-green.svg?style=flat-square)](https://github.com/JetBrains/jediterm)
[![Pty Engine](https://img.shields.io/badge/Pty-JetBrains%20Pty4J%200.13.13-informational.svg?style=flat-square)](https://github.com/JetBrains/pty4j)
[![SSH Protocol](https://img.shields.io/badge/SSH-Apache%20MINA%20SSHD%202.20.1-red.svg?style=flat-square)](https://mina.apache.org/sshd-project/)
[![Protocols](https://img.shields.io/badge/Protocols-SSH%20%C2%B7%20Serial%20%C2%B7%20VNC%20%C2%B7%20RDP%20%C2%B7%20K8s-blueviolet.svg?style=flat-square)](#2-核心特性全景矩阵)
[![Crypto Suite](https://img.shields.io/badge/Crypto-BouncyCastle%201.87%20%2B%20SM2%2FSM3%2FSM4-darkred.svg?style=flat-square)](#58-可视化运维剧本编排国密-sm2sm3sm4-与会话全景录像)
[![E2EE Sync](https://img.shields.io/badge/Sync-Serverless%20E2EE%20%2B%20GitHub%2FGitee%2FGitLab-purple.svg?style=flat-square)](#51-零知识无服务器云同步多平台-git-协同与-idea-级版本控制工作台)
[![AI MCP Bus](https://img.shields.io/badge/AI%20Ops-MCP%202.0%20%2B%20Local%20RAG%20%2824%20Tools%29-teal.svg?style=flat-square)](#52-零依赖内置双模-mcp-20-服务总线四级安全网关与主动式-ai-双擎诊断)
[![Tests](https://img.shields.io/badge/Tests-148%20Suites%20%2F%20727%20Cases-brightgreen.svg?style=flat-square)](#3-现代化技术栈矩阵)
[![License](https://img.shields.io/badge/License-Apache%202.0-lightgrey.svg?style=flat-square)](LICENSE)

[核心特性](#2-核心特性全景矩阵) • [技术栈矩阵](#3-现代化技术栈矩阵) • [分层架构拓扑](#4-系统总体分层架构拓扑) • [核心子系统剖析](#5-核心子系统架构深度剖析) • [包结构索引](#6-工程包结构全景索引) • [快速开始与打包](#7-快速开始与跨平台分发构建) • [架构审计与演进路线](#8-架构师深度审计全量完成度矩阵治理闭环与演进路线图) • [用户手册](md/用户手册.md) • [架构规范](skills/SKILL-zh.md)

</div>

---

## 目录 (Table of Contents)

- [1. 项目定位与核心架构哲学](#1-项目定位与核心架构哲学)
- [2. 核心特性全景矩阵](#2-核心特性全景矩阵)
- [3. 现代化技术栈矩阵](#3-现代化技术栈矩阵)
- [4. 系统总体分层架构拓扑](#4-系统总体分层架构拓扑)
- [5. 核心子系统架构深度剖析](#5-核心子系统架构深度剖析)
  - [5.1 零知识无服务器云同步、多平台 Git 协同与 IDEA 级版本控制工作台](#51-零知识无服务器云同步多平台-git-协同与-idea-级版本控制工作台)
  - [5.2 零依赖内置双模 MCP 2.0 服务总线、四级安全网关与主动式 AI 双擎诊断](#52-零依赖内置双模-mcp-20-服务总线四级安全网关与主动式-ai-双擎诊断)
  - [5.3 独立窗口资深运维服务器深度诊断引擎 (6 大排障维度)](#53-独立窗口资深运维服务器深度诊断引擎-6-大排障维度)
  - [5.4 虚拟线程全链路舱壁调度、异步落盘排空、双模心跳连接池与 TOFU 防线](#54-虚拟线程全链路舱壁调度异步落盘排空双模心跳连接池与-tofu-防线)
  - [5.5 堆外 MMAP 环形回滚缓冲区与 `-Xmx512m` 低内存确定性治理](#55-堆外-mmap-环形回滚缓冲区与--xmx512m-低内存确定性治理)
  - [5.6 智能终端增强、双栏原位模糊检索与 SFTP 实时 Gutter Diff 编辑器](#56-智能终端增强双栏原位模糊检索与-sftp-实时-gutter-diff-编辑器)
  - [5.7 GPU 硬件加速管线、无重启实时主题切换、SVG 图标配色与 macOS 原生自愈窗口](#57-gpu-硬件加速管线无重启实时主题切换svg-图标配色与-macos-原生自愈窗口)
  - [5.8 可视化运维剧本编排、国密 SM2/SM3/SM4 与会话全景录像](#58-可视化运维剧本编排国密-sm2sm3sm4-与会话全景录像)
  - [5.9 动静分离三段式生命周期与 WindowBuilder 双向可视化设计契约](#59-动静分离三段式生命周期与-windowbuilder-双向可视化设计契约)
- [6. 工程包结构全景索引](#6-工程包结构全景索引)
- [7. 快速开始与跨平台分发构建](#7-快速开始与跨平台分发构建)
- [8. 架构师深度审计：全量完成度矩阵、治理闭环与演进路线图](#8-架构师深度审计全量完成度矩阵治理闭环与演进路线图)
  - [8.1 全工程核心模块完成度审计总表](#81-全工程核心模块完成度审计总表)
  - [8.2 已落地的核心架构治理成果 (P0 ~ P4 全面闭环)](#82-已落地的核心架构治理成果-p0--p4-全面闭环)
  - [8.3 长线模块化重构演进追踪 (Phase A ~ Phase C)](#83-长线模块化重构演进追踪-phase-a--phase-c)
  - [8.4 下一代架构演进路线图 (Roadmap)](#84-下一代架构演进路线图-roadmap)

---

## 1. 项目定位与核心架构哲学

`BoviniShell` 是一款面向云原生与 AI 协同运维时代、基于 **Java 25 LTS + Project Leyden AOT + Swing + FlatLaf** 构建的跨平台（macOS / Windows / Linux）高性能桌面运维终端与全栈 SRE 协同工作台。全平台安装包均内置 `jlink` 11 模块精简 JDK 25 运行时与预训练 Leyden AOT 缓存，**零本机 JDK 依赖、开箱即用**。

在当今桌面工具被 Electron 与 Web 技术栈广泛占据、动辄吞噬数 GB 内存与高延迟跨进程通信的背景下，BoviniShell 坚持走**极致性能原生桌面架构路线**：深度融合 Java 25 Project Loom 虚拟线程 (Virtual Threads)、Project Leyden AOT Cache（JEP 483/514/515 类预链接与方法 Profile 缓存）、紧凑对象头（JEP 519）、首屏懒加载与异步预热、堆外内存映射文件 (MMAP)、Apache MINA SSHD 异步 NIO2 网络底座、JetBrains 工业级 JediTerm 终端模拟引擎以及 Java2D Metal/Direct3D 硬件加速渲染管线，在**极速冷启动与 40~90MB 常驻内存开销**下，交付媲美操作系统原生品质的专业运维体验。

### 核心架构六大支柱

```
              ┌─────────────────────────────────────────────────────────┐
              │             BoviniShell 核心架构六大支柱                │
              └─────────────────────────────────────────────────────────┘
                   │                  │                   │
  ┌────────────────┴────────┐ ┌───────┴──────────────┐ ┌──┴─────────────────────────┐
  │ ① 虚拟线程 + NIO2 池化  │ │ ② 零新增依赖纵深安全 │ │ ③ 零知识同步 + 原生 Git    │
  │ 舱壁隔离与异步落盘排空  │ │ 国密/国际双栈与 TOFU │ │ GitHub/Gitee/GitLab/WebDAV │
  └─────────────────────────┘ └──────────────────────┘ └─────────────────────────────┘
                   │                  │                   │
  ┌────────────────┴────────┐ ┌───────┴──────────────┐ ┌──┴─────────────────────────┐
  │ ④ 四级安全 MCP + 本地RAG│ │ ⑤ 堆外 MMAP 低内存   │ │ ⑥ 实时主题热切 + Metal自愈 │
  │ 13工具/三擎会诊/全量审计│ │ 环形日志与向量库映射 │ │ 7区域双级LRU与62图标着色  │
  └─────────────────────────┘ └──────────────────────┘ └─────────────────────────────┘
```

1. **Project Loom 虚拟线程舱壁隔离、异步 I/O 排空与全协议连接池化**：全局 `SshClientManager` 单例共享底层 Apache MINA SSHD 传输通道与双模自适应心跳策略，统一覆盖 SSH、本地 PTY、Docker/K8s 容器、Serial/COM 硬件串口以及 VNC/RDP 远程图形桌面；`AppExecutors` 将监控型虚拟线程（`bovini-vt-transfer` / `bovini-vt-io` / `bovini-vt-sshd`）、有界信号量虚拟线程执行器（`BoundedVirtualExecutorService`）、防载体固定（Carrier Pinning）弹性平台池以及全局在途异步 I/O 追踪与停机排空机制深度结合。
2. **零新增冗余依赖与国密/国际双栈纵深防御**：深度整合 JDK 25 JCE、Bouncy Castle 1.87 与 `SunPKCS11`，同时支持国际标准（PBKDF2-HMAC-SHA256 + AES-256-GCM + Ed25519）与国家商用密码标准（SM2 + PBKDF2-HMAC-SM3 + SM4-128-GCM）、跨机共享口令与本机 `.master.key`（`0600`）双轨加密、YubiKey/HSM 硬件密钥隔离以及 SSH TOFU 主机公钥防篡改校验。
3. **零知识无服务器云同步与 IDEA 级原生 Git 工作台**：全面支持通用本机 Git (`GIT_NATIVE`)、GitHub / Gitee / GitLab（含自建实例与多级子群组）私有仓库 API、WebDAV 与本地云盘目录；支持同步轻量 Markdown 私有运维 Runbook（`runbooks/*.md`）并自动隔离堆外派生向量索引（`rag/*.mmap`）；所有 Git 仓库模式严格遵循显式提交契约，内置 1:1 复刻 IntelliJ IDEA 的 `GitLogPanel`。
4. **原生双模 MCP 2.0 协议总线、本地混合向量检索 (Local RAG)、四级安全护栏与 6 维 SRE 深度诊断**：基于 JDK 25 原生 `HttpServer` 构建 Streamable HTTP + SSE 双模 MCP 服务端（默认绑定 `127.0.0.1:1997`），暴露 **24 大核心运维 Tools（含可在设置页热开关的 `bovini_lan_ping_scan` 局域网发现工具）、工作区 Resources 与 2 套诊断 Prompts**；配备企业级**四级安全审批网关**、堆外 Int8 量化向量 + BM25F RRF 双路混合本地知识库（`HybridRagQueryEngine`）、14 类终端实时错误拦截与三擎 AI 诊断（离线规则 + 本地 RAG + 在线 LLM），辅以独立顶层窗口 `ServerDetailDialog` 6 大维度深度诊断与 `LanScannerDialog` Ping Test 局域网快速扫描工作台。
5. **堆外 MMAP 环形回滚缓冲与 `-Xmx512m` 严苛内存治理**：通过 `MmapScrollbackBuffer`（直接内存行索引 + `MappedByteBuffer` 环形数据区，支持 2~256MB 动态容量配置）将海量终端滚动日志完全卸载至堆外页缓存，配合 `DirectBufferCleaner` 确定性解除文件映射，彻底消除超长 `tail -f` 日志引发的 Full GC。
6. **GPU 硬件加速、无重启实时主题切换、SVG 图标自定义配色与 macOS 原生自愈窗口架构**：`GpuRenderPipeline` 自动激活 macOS Metal / Windows Direct3D / Linux OpenGL；`AreaWallpaperRenderer` 覆盖 **7 大独立 UI 区域**并内置双级 LRU 显存缓存；`ThemeUtils.switchThemeLive` 驱动深浅主题无重启平滑热切换并实时同步全工作区与 macOS 原生 `NSAppearance`；支持全量 **60+ 矢量 SVG 图标**全局与单图标独立 RGB 着色；`MacWindowUtils` 基于 Objective-C Method Swizzling 与熄屏唤醒监听器实现 34px 红绿灯居中、120Hz 零闪烁拖动与休眠唤醒 Metal 表面自愈。

---

## 2. 核心特性全景矩阵

| 功能维度 | 状态 | 核心能力清单 | 架构与技术实现亮点 |
| :--- | :---: | :--- | :--- |
| **现代终端与容器直连** | ✅ 已完成 | • 工业级终端模拟与跨平台本地 PTY<br>• Docker / K8s 容器免 SDK 直连终端<br>• 双击标签/标签栏沉浸最大化切换<br>• 堆外 Memory Map 环形回滚缓冲区<br>• 光标跟随式三层内联自动补全<br>• 日志关键字语义着色<br>• 多终端平铺分屏与实时键盘广播<br>• 断线悬浮胶囊一键原地重连 | • JetBrains JediTerm 3.73 + Pty4J 0.13.13（Unix `/dev/ptmx`，Windows `ConPTY` `\r\n` 自适应）<br>• `ContainerConnectionProvider` + `ContainerDiscoveryService` 异步流解耦 + 4s 硬超时看门狗与进程树清理<br>• `ToggleTerminalMaximizeEvent` + `ToolWindowManager` 一键收起/按快照原样恢复左/右/下全部工具窗口<br>• `MmapScrollbackBuffer` (12B/行 DirectIndex + 2~256MB MMAP 环形文件) + `DirectBufferCleaner`<br>• 历史库 + 快捷脚本库 + 60+ Linux/K8s/Docker/Cisco/Huawei 词典，备用屏幕 (vim/htop/tmux) 自动静默<br>• `TerminalKeywordHighlighter` 256 行线程安全 LRU 缓存，高亮 ERROR/WARN/INFO/URL/IPv4/时间戳<br>• `1x1`/`1x2`/`2x1`/`2x2` 网格拖拽互换，`BroadcastAwareTtyConnector` 捕获键盘、IME 与粘贴流广播 |
| **硬件串口与远程桌面** | ✅ 已完成 | • Serial / COM 嵌入式与交换机串口直连<br>• DTR / RTS 电平切换与硬件 Break 注入<br>• 交换机防丢字符流控与 Hex/ASCII 监视窗<br>• 纯 Java 嵌入式 RFB 3.8 VNC 图形桌面<br>• 自动 SSH 隧道穿透受管原生 RDP 通道 | • `jSerialComm` 2.11.0 跨平台免驱接入 UART / USB-TTL / Cisco IOS / Huawei VRP Console，支持 9600~921600 波特率在线热切<br>• `SerialControlStripPanel` 28px 控制条实时指示 `CTS/DSR/DCD/RI` 引脚状态、250ms ROM Monitor `Break` 信号与双工 `SerialHexTapBuffer`<br>• `SerialTtyConnector` 内置可调行间延时节流 (`lineDelayMs`) 与 `XON/XOFF` / `RTS/CTS` 硬件流控，杜绝批量粘贴配置刷爆交换机 UART FIFO<br>• `RfbVncClient` 零外部依赖支持 DES 位翻转鉴权、`Raw`/`CopyRect`/`RRE`/`Hextile`/`ZRLE`/`DesktopSize` 与单张 `TYPE_INT_ARGB_PRE` 零重分配缓冲<br>• `NativeRdpSessionLauncher` 自动建立前置 SSH 跳板本地隧道、生成 `0600` 零明文口令临时 `.rdp` 并受管调度 `mstsc` / `Windows App` / `xfreerdp`，关标签确定性销毁 |
| **网络穿透、TOFU 与 SFTP** | ✅ 已完成 | • Apache MINA SSHD 全局连接池<br>• 双模自适应保活心跳与超时分级<br>• 多级 SSH 跳板机 (ProxyJump)<br>• 可视化端口转发隧道 (`-L`/`-R`/`-D`)<br>• SSH 主机公钥 TOFU 与变更拦截<br>• 双栏文件浏览器双击表头原位模糊搜索<br>• 虚拟线程双栏 SFTP 与传输队列<br>• 在线代码编辑器、Gutter Diff 与重连热绑 | • `SshClientManager` 全局共享 NIO2 Selector 与虚拟线程调度，关闭标签不销毁底层传输引擎<br>• 默认启用 `keepalive@openssh.com` 双向保活且永不空闲强踢；精准区分握手超时与凭据错误<br>• 最高 5 级级联 ProxyJump，内置环路阻断，同时赋能 SSH / SFTP / VNC / RDP 透明跳板穿透<br>• 本地转发 (`LOCAL`)、远程转发 (`REMOTE`)、动态 SOCKS5 (`DYNAMIC`) 随会话自动拉起与释放<br>• `BoviniServerKeyVerifier` 支持 `PROMPT` / `AUTO_ACCEPT` / `STRICT` / `OFF` 四级策略与 `HostKeyMismatchDialog`<br>• `FileNameFuzzySearchSupport` 支持双击「名称」表头或 `Cmd/Ctrl+F` 唤醒 24px 原位搜索、多维相关性排序与高亮<br>• `SftpFileEditorPanel` 集成语法高亮、一键格式化、`GutterDiffComputer` 局部回滚、关闭编辑标签不断共享 SSH 及断线重连 `rebindSshService` 自动热绑；默认下载收敛至 `~/Desktop/BoviniShellDownload` |
| **资深 SRE 服务器深度诊断** | ✅ 已完成 | • 独立顶层 `JFrame` 诊断工作台<br>• 单次 RTT 采集 6 大维度 26 项探针<br>• 14 类生产基线自动告警诊断<br>• 10 行自适应视口与折行日志防裁切<br>• 右键一键下发排障命令至终端<br>• Markdown / JSON 巡检报告导出 | • `ServerDetailDialog` 无主窗口层级锁定 (`APPLICATION_EXCLUDE`)，支持多主机并行分屏对比与一键「置顶」<br>• `ServerInspectionCollector` 纯 POSIX + `/proc` 单通道合并采集：硬件/CPU 细分/内存构成、Top/Z/D 进程、空间/Inode/`lsblk` SSD vs HDD/磁盘 I/O、网卡丢包/路由 DNS/TCP 状态机/监听端口、Systemd/Docker/JVM/GPU/Crontab、内核参数/句柄/OOM/`dmesg`/登录审计<br>• 表格遵循 `MAX_DEFAULT_VISIBLE_ROWS=10` 动态高度与滚轮转发，日志区按真实折行视觉行数自适应高度<br>• 虚拟挂载 (`overlay/tmpfs/snap`) 一键过滤，右键直连终端执行 `lsof`、`du -shx`、`ss -tnp`、`journalctl`、`jstack` |
| **Ping Test 局域网快速扫描** | ✅ 已完成 | • 顶栏直达独立顶层 `JFrame`（打开自动扫描 + 按需「置顶」）<br>• 零新增依赖跨平台免提权高精度 ICMP<br>• 本机默认路由与网卡多维评分探测<br>• 80ms 批绘 1–255 双缓冲高 DPI 矩阵<br>• 零依赖 ARP MAC + 常见运维端口快扫<br>• 已纳管会话角标高亮与一键建连/直连<br>• 单机持续 Ping 监控与 CSV/JSON 原子导出 | • `LanScannerDialog`（`APPLICATION_EXCLUDE` 不遮挡主界面）+ `IpMatrixCanvas` 扁平数组零 GC 渲染，支持 `F5` 开始/重扫、`Esc` 停止/关闭与「仅看在线」筛选<br>• 复用既有 `jna:5.14.0` 隔离封装 Windows `IPHLPAPI.DLL`（`IcmpSendEcho` 显式偏移防 x64 对齐坑 + `GetIpNetTable`）与 macOS/Linux 非特权 `SOCK_DGRAM + IPPROTO_ICMP`，受限环境自动降级系统 `ping`<br>• `LanScanCoordinator` 1 平台工作线程 = 1 独占句柄 + 单调 `generationId` 防竞态；`PortProbeService` 基于 JDK 25 虚拟线程并发探测 `22/80/443/3389/5900`<br>• 右键一键预填 IP 新建 SSH 或直连已纳管会话，同时暴露为可热开关的只读 MCP 工具 `bovini_lan_ping_scan` |
| **零知识云同步与原生 Git** | ✅ 已完成 | • 无服务器端到端加密 (E2EE)<br>• 多平台 Git 仓库与云存储后端<br>• 私有 Runbook 同步与本地向量库隔离<br>• 严禁静默提交与未初始化仓库自愈<br>• 跨机口令派生与 SSH 私钥 `0600` 重映射<br>• IDEA 级 Git Log / Graph / Diff 工作台 | • 支持国际 (PBKDF2-SHA256 + AES-256-GCM) 与国密 (PBKDF2-SM3 + SM4-128-GCM) + GZIP + AAD 防篡改信封<br>• 覆盖通用 Git (`GIT_NATIVE`)、GitHub / Gitee / GitLab（支持自建域名与嵌套子组）私有仓库 API、WebDAV、本地云盘<br>• 自动将脱敏后的 `runbooks/*.md` 纳入 E2EE 快照与 Git 版本追踪，同时通过 `.gitignore` 严格隔离 `rag/*.mmap` 本地派生索引<br>• 全部 Git 模式禁用静默自动提交，支持空本地仓库无损拉取对齐、远端默认分支自动探测与底栏进度可视化<br>• `PasswordCrypto` 支持跨设备共享口令派生与本机 `.master.key` 双轨隔离；`SyncSnapshotAssembler` 自动打包私钥落盘至 `~/.bovinishell/synced-keys` (`0600`) 并支持 Git 历史链凭据自愈<br>• `GitLogPanel` + `GitLogPresenter` MVP 架构，`GitGraphSubjectCellRenderer` 拓扑图、`GitCommitDialog` 与 `GitDiffDialog` |
| **AI 运维协同、Local RAG 与诊断** | ✅ 已完成 | • 零依赖内置双模 MCP 2.0 服务端<br>• 13 大核心运维、Git、RAG 与局域网扫描 Tools<br>• 5 项工作区 Resources 与 2 套 Prompts<br>• 堆外 Int8 量化 + BM25F 本地混合 RAG<br>• 四级 AI 安全策略、Diff 审批与凭据脱敏<br>• 问答级多步调用聚合与按天全量日志跳转<br>• 终端 14 类故障拦截与三擎 AI 诊断 | • 基于 JDK 原生 `HttpServer` 绑定 `127.0.0.1:1997`，支持 `/mcp` (Streamable HTTP) 与 `/sse` + `/message` 双传输<br>• `HybridRagQueryEngine` 融合 `SreBm25InvertedIndex` 与 `MmapQuantizedVectorStore` (`vectors.mmap` + `DirectBufferCleaner`)，入库强制经 `McpSecretRedactor` 脱敏，右侧 `KnowledgeBaseSidePanel` 支持命令草稿回填与源码跳转<br>• `McpSecurityGateway` 提供 `READ_ONLY`、`DRAFT_ONLY`（草稿审阅）、`GUARDED`（`McpApprovalDialog` Unified Diff 预览、最小作用域临时租约、60s 超时自拒）与 `AUTO_APPROVE` 四档策略 + 一键只读止血熔断<br>• 120s 窗口内单轮多步调用按 `turnId` 聚合至 `mcp.json`；`McpOperationFileLogger` 按天零截断落盘 `mcp-yyyy-MM-dd.log`，双击审计卡片自动打开并高亮选中整轮日志区间；内置 `McpUsageGuideDialog` 场景模板<br>• `TerminalErrorInterceptor` 毫秒级识别 14 类故障（含 `Kernel Panic` 与交换机环路/端口错包），`AiDiagnosticService` 离线规则 + 本地 RAG Top-3 + 在线 LLM 三擎会诊 |
| **剧本编排、国密与审计** | ✅ 已完成 | • 可视化自动化运维脚本 (Playbook)<br>• 国家商用密码套件 (SM2/SM3/SM4)<br>• PKCS#11 硬件安全密钥免密登录<br>• Asciinema v2 会话全景录像与回放 | • `PlaybookExecutionEngine` 基于有界虚拟线程池，支持 `${VAR}` 插值、前置检查、正则断言与 `ABORT`/`CONTINUE` 策略<br>• `NationalSmCrypto` 基于 BouncyCastle 1.87 原生提供 SM2 签名验签、PBKDF2-HMAC-SM3 与 SM4-128-GCM 认证加密<br>• `Pkcs11HardwareKeyService` 动态桥接 `SunPKCS11`，支持 YubiKey / 智能卡 / HSM 硬件私钥隔离认证<br>• `SessionCastRecorder` 无锁队列虚拟线程异步落盘 `.cast` NDJSON，`SessionCastPlayer` 支持 `0.5x~4.0x` 倍速时间轴回放 |
| **GPU 渲染、实时主题与窗口自愈** | ✅ 已完成 | • 跨平台 GPU 硬件加速渲染管线<br>• 深浅主题无重启实时平滑热切换<br>• 全局与 60+ 单 SVG 矢量图标独立配色<br>• 7 大 UI 区域独立壁纸与双级 LRU<br>• macOS 原生红绿灯、零闪烁拖动与熄屏自愈<br>• 应用内 SHA-256 校验热替换自动更新 | • `GpuRenderPipeline` 启动引导 Metal / Direct3D / OpenGL，将壁纸转换为 `TYPE_INT_ARGB_PRE` 显存兼容纹理<br>• `ThemeUtils.switchThemeLive` 集成 `FlatAnimatedLafChange` 过渡动画、`ThemeRefreshable` 全工作区联动与 `MacWindowUtils.syncAllWindowsAppearance` GCD 原生毛玻璃深浅实时同步（仅切换语言需重启）<br>• `IconColorSettingsSection` 支持全局图标 RGB 着色与全量 60+ 矢量 SVG 图标检索、分类筛选及单图标覆盖配色<br>• `AreaWallpaperRenderer` L1 源图缓存 (8 项) + L2 离屏合成帧缓存 (16 帧) + 350ms 动态缩放 GPU 直通防抖<br>• `MacWindowUtils` 基于 JNA Method Swizzling 实现 34px 红绿灯居中、120Hz 原生拖动与休眠唤醒 Metal 三段脉冲自愈<br>• `AutoUpdateService` + `AotCacheManager` 基于 GitHub Releases 实现流式下载、SHA-256 校验、`BoviniShell-fat.jar` 热替换与 Leyden AOT 缓存自动失效/后台重建闭环 |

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
• Java 25 LTS + Leyden • Swing + Java2D GPU Pipeline  • Apache MINA SSHD • JDK 25 JCE + SunPKCS11
• Google Guice 7.0.0   • FlatLaf 3.7.1 + Extras (SVG) • Pty4J 0.13.13    • BouncyCastle 1.87 (国密/EdDSA)
• Guava 33.8.0-jre     • JetBrains JediTerm 3.73      • JDK HttpClient   • Google Gson 2.10.1
• JDK Virtual Threads  • JNA 5.14.0 (macOS AppKit)    • JDK HttpServer   • Logback 1.6.6 + Pinyin4j 2.5.1
```

| 层次 / 领域 | 核心组件 / 技术选型 | 版本 | 架构选型理由与技术价值 |
| :--- | :--- | :--- | :--- |
| **核心运行时** | **OpenJDK (Temurin)** | `25 LTS` | 全面采用 Project Leyden AOT Cache（JEP 483/514/515）、紧凑对象头（JEP 519）、虚拟线程 (Project Loom)、Record、`Math.clamp`、DirectBuffer Cleaner 与 NIO2；全平台安装包内置 `jlink` 11 模块精简运行时。 |
| **依赖注入容器** | **Google Guice** | `7.0.0` | 轻量级 IoC 容器，通过 `Multibinder` 实现连接提供者、指令管道过滤器、云同步后端与 MCP 能力集插件化装配。 |
| **基础核心类库** | **Google Guava** | `33.8.0-jre` | 统一锁定安全版本，彻底消除传递性依赖历史 CVE（CVE-2023-2976 / CVE-2020-8908）隐患。 |
| **UI 表现层** | **Swing + FlatLaf** | `3.7.1` | 现代跨平台 Look & Feel，支持无重启实时深浅主题过渡动画、macOS 沉浸式透明标题栏与微透水晶玻璃态。 |
| **SVG 矢量渲染** | **FlatLaf Extras** | `3.7.1` | 原生矢量 SVG 图标实时栅格化与动态 ColorFilter 滤镜重着色，在 Retina / 4K 屏下保持像素级锐利。 |
| **终端渲染引擎** | **JetBrains JediTerm** | `3.73` | JetBrains IDE 同款工业级 Swing 终端模拟器，支持完备的 VT100 / Xterm 转义序列、备用屏幕缓冲与文本缓冲锁。 |
| **本地伪终端驱动** | **JetBrains Pty4J** | `0.13.13` | 封装 macOS/Linux `/dev/ptmx` 与 Windows `ConPTY`，同时驱动本地 Shell 与 `docker/kubectl exec -it` 容器直连。 |
| **硬件串口调试驱动** | **jSerialComm** | `2.11.0` | 免安装跨平台单库原生驱动（macOS `arm64`/`x86_64`、Windows、Linux），支撑嵌入式 UART、网络交换机 Console 与 DTR/RTS/Break 信号控制。 |
| **SSH / SFTP / 远程桌面** | **Apache MINA SSHD + JDK RFB 3.8** | `2.20.1` / `JDK 25` | 基于 Java NIO2 的高吞吐异步 SSH 协议栈，叠加纯 Java 25 零依赖 RFB 3.8 VNC 图形引擎与自动 SSH 隧道受管 RDP 调度器。 |
| **现代与国密密码学** | **Bouncy Castle** | `1.87` | 为 SSHD 提供 Ed25519 (EdDSA) 支持，并驱动国密 `SM2` / `SM3` / `SM4-128-GCM` 套件；首帧后虚拟线程异步预热零阻塞。 |
| **端到端加密与硬件密钥** | **JDK JCE & SunPKCS11** | `JDK 25` | 原生提供 PBKDF2-HMAC-SHA256、AES-256-GCM、AAD 认证绑定及 YubiKey / 智能卡 PKCS#11 硬件隔离桥接。 |
| **AI MCP、RAG 与大模型通信** | **JDK HttpServer / Client + MMAP** | `JDK 25` | 零外部依赖实现双模 MCP 2.0 总线、堆外 Int8 量化向量 + BM25F 混合检索引擎，以及 HTTP/2 异步 LLM / Embedding 客户端。 |
| **数据持久化** | **Google Gson** | `2.10.1` | 驱动原子化 `.tmp` + `ATOMIC_MOVE` 串行异步 JSON 持久化、确定性 SHA256 快照指纹计算与 Asciinema v2 `.cast` 流式序列化。 |
| **原生系统互操作** | **JNA (Java Native Access)** | `5.14.0` | 动态桥接 macOS AppKit / Objective-C Runtime (`libobjc.A.dylib`)、GCD (`_dispatch_main_q`)，并零新增依赖支撑 Windows `IPHLPAPI.DLL` 与 POSIX `libc` 非特权 ICMP / ARP。 |
| **拼音检索与日志** | **Pinyin4j + Logback** | `2.5.1` / `1.6.6` | 支持会话/命令全拼与首字母检索及多色首字头像生成；Logback 异步滚动日志输出，杜绝 I/O 阻塞 EDT。 |
| **自动化质量门禁** | **JUnit 5 (Jupiter)** | `5.12.1` | 构建 **148 个自动化测试套件 + 1 个全局生命周期守卫扩展、727 个测试用例**，全量护航三端 CI。 |

---

## 4. 系统总体分层架构拓扑

BoviniShell 采用严谨的五层单向依赖架构，跨组件解耦通信通过支持继承链派发与弱引用防泄漏的 `EventBusManager`、实时主题协议 `ThemeRefreshable` 以及 Guice 依赖注入契约驱动：

```
┌──────────────────────────────────────────────────────────────────────────────────────────────┐
│                               1. 视图与交互层 (Presentation Layer)                           │
│   MainWindow · TopBarPanel · FarLeftBarPanel · FarRightBarPanel · ProjectTabBarPanel         │
│   ExplorerPanel · CloudSyncSidePanel · GitLogPanel (MVP) · SftpPanelWrapper · PlaybookPanel  │
│   SwingTerminalPanel · RemoteDesktopPanel · SerialControlStripPanel · TerminalSessionManager │
│   SftpFileEditorPanel (LineNumberGutter + GutterDiffPopup + RangeJump) · CommandEditorPanel  │
│   SystemInfoPanel · ServerDetailDialog (独立顶层 JFrame 6维诊断台) · LanScannerDialog (Ping Test)│
│   McpMonitorPanel · NotificationPanel · StatusBarPanel · SideBarBadgePainter · ToolWindowMgr │
│   Components: RoundedSelectionTable · FileBrowserTableSupport · FileNameFuzzySearchSupport   │
│               IpMatrixCanvas (双缓冲 255 格矩阵) · TiledTerminalPanel · DropdownSelectButton │
│   Dialogs (SettingsDialog + 10 SettingsSections [含 IconColorSettingsSection], NewSession,   │
│            PortForward, GitCommit, GitDiff, CloudSyncConflict, HostKeyMismatch, McpApproval, │
│            McpUsageGuide, AiDiagnostic, SessionReplay, KeyEdit, SftpBatchDelete, etc.)       │
│   Renderers: GpuRenderPipeline · AreaWallpaperRenderer (7大区域 L1/L2 LRU) · ThemeRefreshable│
└──────────────────────────────────────────────┬───────────────────────────────────────────────┘
                                               │ (弱引用 EventBus 订阅 / MVP & Controller 调度)
                                               ▼
┌──────────────────────────────────────────────────────────────────────────────────────────────┐
│                          2. 协作与微核总线层 (Microkernel & Bus Layer)                       │
│   AppContext (Guice IoC + 停机异步写排空) · AppModule (Multibinder SPI) · AppLifecycleManager│
│   AppExecutors (Monitored Virtual Threads + BoundedVirtualExecutorService + 在途 IO 追踪器)  │
│   EventBusManager (无反射主线程自动投递, 支持类继承链匹配与 WeakReference 自动防泄漏清理)     │
│   EmbeddedMcpHttpServer (127.0.0.1:1997 · Streamable HTTP / SSE) · McpSecurityGateway (4档)  │
│   McpSensitivePathGuard · McpSecretRedactor · McpOperationFileLogger (按天全量审计双向锚定)  │
│   CommandPipeline (VariableInterpolation -> DangerousCommandFilter -> HistoryAuditFilter)    │
│   TransferManager (虚拟线程 + 信号量限流传输队列) · ProgressManager                          │
└──────────────────────────────────────────────┬───────────────────────────────────────────────┘
                                               │ (领域服务编排与智能拦截)
                                               ▼
┌──────────────────────────────────────────────────────────────────────────────────────────────┐
│                           3. 业务领域与智能服务层 (Domain & AI Ops Layer)                    │
│   ServerInspectionCollector & ServerInspectionSnapshot (26分节单次RTT探针 + 14类基线健康告警)│
│   LanScanCoordinator · SubnetDiscoveryService · ArpTableResolver · PortProbeService (Ping Test)│
│   SessionHierarchyService · ConfigImportExportService (多端配置迁移与 manifest 归档导入导出) │
│   CloudSyncService (三路 SHA256 状态机) · SyncSnapshotAssembler (私钥 0600 打包与历史自愈)   │
│   GitEnvironmentService (原生 Git CLI 探测、防中文劫持与无损分支对齐) · AutoUpdateService    │
│   PlaybookExecutionEngine (有界虚拟线程剧本编排) · AiDiagnosticService (规则+RAG+LLM 三擎)   │
│   HybridRagQueryEngine (堆外 Int8 vectors.mmap + BM25F RRF 本地知识库) · SshTunnelEndpoint   │
│   TerminalErrorInterceptor (14 类故障特征拦截) · ContainerDiscoveryService (Docker/K8s 看门狗)│
│   SessionCastRecorder & SessionCastPlayer (Asciinema v2 录像回放) · KeyManagerService        │
│   10 Repositories: Config · Session · Project · Command · Script · Key · History ·           │
│                    Notification · McpAudit · Playbook (含串行 CompletableFuture 落盘链)      │
└──────────────────────────────────────────────┬───────────────────────────────────────────────┘
                                               │ (传输连接池、堆外缓冲与密码学引擎)
                                               ▼
┌──────────────────────────────────────────────────────────────────────────────────────────────┐
│                       4. 基础设施与安全传输层 (Infrastructure & Security)                    │
│   ConnectionManager · Providers (SSH, Local, Container, SerialConnectionProvider)            │
│   RfbVncClient (纯 Java RFB 3.8 零重分配帧缓冲) · NativeRdpSessionLauncher (SSH 隧道托管 RDP)│
│   JSerialCommBackend (UART/Console 流控、DTR/RTS 与 Break 注入) · SerialHexTapBuffer         │
│   SshClientManager (全局单例 NIO2 连接池 + 双模保活心跳) · SshService (原型作用域 · 5级跳板) │
│   BoviniServerKeyVerifier (TOFU + 4级主机公钥策略) · SftpServiceImpl · SshTtyConnector       │
│   MmapScrollbackBuffer (堆外 Direct 索引 + MMAP 环形文件) · DirectBufferCleaner (Unsafe 释放) │
│   SyncVaultCrypto (AES-256-GCM / SM4-128-GCM + AAD) · NationalSmCrypto (SM2/SM3/SM4)         │
│   PasswordCrypto (PBKDF2 跨机共享口令 + 本机 .master.key 0600 双轨加密) · Pkcs11HardwareKey  │
│   CloudSyncProviders (GitNative · GitHub/Gitee/GitLab Repo API · WebDav · LocalFolder · Gist)│
│   JsonFileDataStorageService (.tmp + ATOMIC_MOVE 原子持久化 · sync-backups 滚动还原点)       │
└──────────────────────────────────────────────┬───────────────────────────────────────────────┘
                                               │ (Native 操作系统与硬件管线适配)
                                               ▼
┌──────────────────────────────────────────────────────────────────────────────────────────────┐
│                         5. 操作系统与原生硬件层 (OS & Hardware Layer)                        │
│   JetBrains JediTerm Core · Pty4J (Unix /dev/ptmx, Windows ConPTY) · Apache MINA SSHD (NIO2) │
│   Java2D Hardware Pipelines (macOS Metal / Windows Direct3D / Linux OpenGL & XRender)        │
│   macOS AppKit & Objective-C Runtime (JNA Method Swizzling / GCD 外观同步 / 熄屏唤醒自愈)    │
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
- **未初始化本地仓库无损拉取与底部进度可视化**：当本地配置目录存在未追踪文件且尚未产生首个 Commit 时，自动通过 `fetch + symbolic-ref + update-ref + reset --mixed` 无损对齐远端分支历史（并通过 `git ls-remote --symref` 自动识别远端默认分支），所有后端拉取过程均在底部状态栏实时渲染与 IDEA `Git Update` 一致的动态进度条（`GitTaskStatusBarWidget`），测试连接结果同步推送至右侧通知中心。
- **跨机口令派生与 SSH 私钥 `0600` 重映射自愈**：`PasswordCrypto` 同时支持跨设备 PBKDF2 共享口令派生与本机 `.master.key`（`0600`）隔离加密；`SyncSnapshotAssembler` 自动打包私钥落盘至 `~/.bovinishell/synced-keys`（强制 `0600` POSIX 权限）并重写本地路径，支持从 Git 历史提交链自动回溯修复缺失的加密凭据。
- **本地防丢滚动还原点 (`sync-backups`) 与三路冲突合并**：每次云端拉取前自动生成时间戳 ZIP 滚动备份（保留最近 5 份），三路 SHA256 状态机精准驱动 `CloudSyncConflictDialog`（智能合并 / 保留本地 / 保留云端）。

#### 1:1 复刻 IntelliJ IDEA 的原生 Git 版本控制工作台
- **`GitLogPanel` & `GitLogPresenter` (MVP 架构)**：底部独立工具窗口，左栏提供本地/远端分支与 Tag 检索树（`BranchTreeCellRenderer`），中栏通过 `GitGraphSubjectCellRenderer` 绘制多分支拓扑演进图，右栏展示提交详情与变更文件树（`CommitFileListCellRenderer`），并内置 Git Console 实时命令流水标签页。
- **可视化 Commit / Diff 闭环**：左侧 `CloudSyncSidePanel` 实时追踪工作区变更文件，配合 `GitCommitDialog`、`GitDiffDialog` 与未配置防污拦截守卫，交付纯净的 IDE 级版本控制体验。

---

### 5.2 零依赖内置双模 MCP 2.0 服务总线、四级安全网关与主动式 AI 双擎诊断

BoviniShell 原生实现了企业级 **Model Context Protocol (MCP 2.0)** 双模服务端、四级纵深安全审批网关、全量按天操作日志双向锚定，以及主动式终端错误流拦截与双擎 AI 诊断系统：

```
 ┌──────────────────────────┐         HTTP (Streamable / SSE)
 │    External AI Agent     │ ◄─────────────────────────────────────────┐
 │ (Claude / Cursor / Agy)  │ ─────────────────────────────────────┐    │
 └──────────────────────────┘       JSON-RPC 2.0 (Bearer Auth)     │    │
                                                                   ▼    │
 ┌──────────────────────────────────────────────────────────────────────┴───┐
 │          EmbeddedMcpHttpServer (127.0.0.1:1997 · 双模传输协议栈)         │
 │   • /mcp (Streamable HTTP: POST JSON-RPC / DELETE Session 轮次封存)      │
 │   • /sse + /message (HTTP Server-Sent Events 长连接流)                   │
 └────────────────────────────────────┬─────────────────────────────────────┘
                                      │
                                      ▼
 ┌──────────────────────────────────────────────────────────────────────────┐
 │          McpSecurityGateway (四级 AI 安全护栏、路径守卫与脱敏网关)       │
 │   • 策略 1: READ_ONLY    (仅开放非敏感只读探测与查询，拦截一切写操作)    │
 │   • 策略 2: DRAFT_ONLY   (草稿审阅: 修改指令自动填入终端草稿区不按回车)  │
 │   • 策略 3: GUARDED      (McpApprovalDialog: Diff预览/临时租约/60s倒计时)│
 │   • 策略 4: AUTO_APPROVE (常规变更放行，生产与高敏路径强制降级人工审批)  │
 │   • 硬防线: 引号感知分词 CommandRiskClassifier + DangerousCommandFilter  │
 │   • 纵深盾: McpSensitivePathGuard (高敏读写守卫) + McpSecretRedactor 脱敏│
 │   • 审计链: 120s 轮次聚合 (mcp.json) ◄─► McpOperationFileLogger 按天日志 │
 └────────────────────────────────────┬─────────────────────────────────────┘
                                      │ (Guice Multibinder 自动路由)
                                      ▼
 ┌──────────────────────────────────────────────────────────────────────────┐
 │           13 Tools · 5 Workspace Resources · 2 Diagnostic Prompts        │
 │  Tools: bovini_list_sessions · bovini_open_session · bovini_ssh_exec     │
 │         bovini_terminal_send · bovini_terminal_read · bovini_get_metrics │
 │         bovini_sftp_operation · bovini_open_remote_editor                │
 │         bovini_git_status · bovini_git_diff                              │
 │         bovini_rag_search · bovini_rag_save_runbook                      │
 │         bovini_lan_ping_scan (只读 /24 Ping Test，受设置页开关热控制)    │
 │  Resources: bovini://sessions/active · bovini://terminal/current/screen  │
 │             bovini://library/scripts · bovini://library/commands         │
 │             bovini://knowledge/runbooks                                  │
 └──────────────────────────────────────────────────────────────────────────┘
```

#### 企业级 MCP 纵深防御与可观测审计闭环
- **四档精细化策略与一键止血**：支持全局及单会话级策略覆盖（`READ_ONLY` / `DRAFT_ONLY` / `GUARDED` / `AUTO_APPROVE`）、每分钟写操作速率限制与连续拦截熔断器；`McpMonitorPanel` 顶栏内置安全策略快捷切换与**一键只读止血开关**（切换即刻吊销全部临时租约 `ALLOW_SESSION_LEASE` 并重置熔断器）。
- **语法感知风控、敏感路径防渗透与输出凭据脱敏**：
  - `CommandRiskClassifier` 支持引号感知分词、嵌套 `$(...)` 检测与绝对路径包装器识别，精准拦截后台通道阻塞型追踪命令（`tail -f` / `docker logs -f`）；`DangerousCommandFilter` 无条件拦截系统毁灭、裸盘擦除、`curl|sh` 管道 RCE、清库与集群误删等高危指令。
  - `McpSensitivePathGuard` 双向守护高敏写入路径（`/etc/sudoers`、`authorized_keys`、`/etc/ssh/`、定时任务、Shell Profile）与高敏读取路径（`/etc/shadow`、SSH 私钥、`.env*`、`.aws/credentials`、`kubeconfig`）；SFTP 覆盖写入前自动生成 `.bovini.bak` 快照并在 `McpApprovalDialog` 呈现 Unified Diff。
  - `McpSecretRedactor` 在工具输出返回外部大模型或写入本地知识库前自动将 PEM 私钥块、云厂商 `AKIA`/`ASIA`、各类 API Key / PAT、`Bearer` 令牌与数据库连接串密码脱敏为 `[REDACTED_BY_BOVINISHELL]`。
- **问答级多步调用聚合、按天零截断日志与内置提问模板库**：
  - 同一轮 AI 提问在静默窗口（120s）内触发的多步工具调用按 `turnId` 自动聚合为单张实时刷新卡片并持久化至 `mcp.json`（`McpAuditRepository`），同时由 `McpOperationFileLogger` 将完整未截断输入输出报文按天落盘至 `logs/mcp/mcp-yyyy-MM-dd.log`。双击任意审计卡片即可在编辑器中打开当天日志并**精准高亮选中整轮起止行区间**。
  - 面板顶栏内置双语 `McpUsageGuideDialog`（含 `AGENTS.md` 规范、万能提问模板、5 大 SRE 场景模板与已注册能力速查表，支持一键复制）。

#### 本地轻量混合向量检索 (Local RAG) 与三擎 AI 诊断 (`rag/` & `ai/`)
- **`HybridRagQueryEngine` 双路混合检索引擎**：零重量级框架依赖，结合 `SreBm25InvertedIndex`（针对错误码、内核参数、中英文双字切分与主机标签优化的 BM25F 倒排索引）与 `MmapQuantizedVectorStore`（堆外 `vectors.mmap` Int8 标量量化余弦检索引擎，停机由 `DirectBufferCleaner` 确定性反映射），通过倒数排序融合（RRF）实现纯离线亚毫秒级语义召回；支持无缝切换 `OfflineFeatureHashEmbeddingProvider`（512 维零网络特征哈希）与 `HttpApiEmbeddingProvider`（Ollama / OpenAI 兼容向量模型），并在右侧提供可视化 `KnowledgeBaseSidePanel`。
- **`TerminalErrorInterceptor` + `AiDiagnosticService` 三擎会诊**：实时剥离 ANSI 序列匹配 14 类高频运维与硬件故障特征（含 `OutOfMemoryError`、端口冲突、K8s `CrashLoopBackOff`、嵌入式 `Kernel Panic`、交换机环路/端口错包等），联合**离线专家规则 + 本地 Local RAG Top-3 私有历史手册 + 在线大模型深度推理**输出可一键回填草稿区的修复方案，并支持排障记录自动脱敏归档至 `runbooks/incidents/`。

---

### 5.3 独立窗口资深运维服务器深度诊断引擎 (6 大排障维度)

点击右侧系统信息面板的「系统信息」按钮，将拉起完全独立的顶层 `JFrame` 诊断工作台（`ServerDetailDialog`）：

- **无主独立窗口与自适应视口架构 (`APPLICATION_EXCLUDE`)**：不绑定主窗口 `owner`，彻底解除层级钉死与模态阻塞，支持自由移至副屏对照终端排障、独立最小化、多台服务器并行开启同屏对比，以及顶栏一键切换「置顶」与自动轮询（3s / 5s / 10s）。全部诊断表格遵循 **10 行上限自适应高度**（超过 10 条支持内部滚动与嵌套滚轮转发，不足 10 条紧凑全量展示），日志文本区按**自动折行后的真实视觉行数**动态伸缩，彻底杜绝标题压缩与末行裁切。
- **单次 RTT 合并探针 (`ServerInspectionCollector`)**：仅开启一个只读 SSH Exec 通道，单次往返在亚秒级完成 26 个分节采集：
  1. **总览与健康诊断**：14 类基线告警自动判定（高 Load、高 `iowait`/`steal`、内存/Swap 耗尽、僵尸/D 态进程、空间/Inode >= 85%、`CLOSE_WAIT`/`TIME_WAIT` 堆积、失败服务、OOM Killer、句柄高水位），展示 CPU 细分（`us/sy/wa/st/id`）、内存构成（`Buffers/Cached/Slab`）及完整硬件/内核/虚拟化/NTP 基线。
  2. **进程与资源热点**：Top CPU / Top 内存 / 异常进程（`Z` 僵尸、`D` 不可中断）实时过滤，右键一键向当前 SSH 终端下发 `lsof -p`、`/proc/PID/status`、线程栈或带二次确认的 `kill -15`。
  3. **存储、Inode 与磁盘 I/O**：一键隐藏 `overlay/tmpfs/snap` 虚拟挂载，并列呈现空间与 Inode 水位、`lsblk -P` 物理块设备（自动识别 SSD/NVMe 与 HDD）及 `/proc/diskstats` 读写吞吐，右键支持 `du -shx` 大目录与小文件 Inode 热点定位。
  4. **网络、TCP 状态与监听端口**：`ESTABLISHED / TIME_WAIT / CLOSE_WAIT / LISTEN / SYN_RECV` 状态分布卡片、默认路由与 DNS、`ss -tulnp` 监听端口与进程映射搜索，以及全网卡吞吐与丢包错包统计。
  5. **服务与容器运行时**：Systemd 失败/活跃服务（右键查 `systemctl status` / `journalctl`）、Docker / Podman 容器（右键查 `logs` / `stats`）、JVM 进程（`jps`，右键 `jstat` / `jstack`）、NVIDIA GPU（`nvidia-smi`）与用户 Crontab。
  6. **内核参数、句柄与安全审计**：`fs.file-nr` 全局句柄水位、`ulimit`、`somaxconn`、`swappiness`、`ip_local_port_range`、`tcp_tw_reuse`、`overcommit_memory`、SELinux / 防火墙、SSH 失败登录统计、OOM Killer 历史记录、`dmesg` 严重错误与 `last` 登录审计；支持一键导出 Markdown / JSON 巡检报告（默认归档至 `~/Desktop/BoviniShellDownload`）。

---

### 5.4 虚拟线程全链路舱壁调度、异步落盘排空、双模心跳连接池与 TOFU 防线

- **虚拟线程舱壁与异步 I/O 确定性排空 (`AppExecutors` & `AppContext`)**：
  - 划分为三大监控型虚拟线程执行器（`bovini-vt-transfer` / `bovini-vt-io` / `bovini-vt-sshd`）、覆写 `newTaskFor` 消除完成态竞态的有界信号量执行器（`BoundedVirtualExecutorService`）以及防载体固定平台池（`CONNECTION_EXECUTOR` / `IO_EXECUTOR`），并将 SSH 心跳定时器（`SCHEDULER`）与远程主机采样定时器（`MONITOR_SCHEDULER`）物理隔离。
  - 全局追踪在途异步 I/O，并将历史、密钥、项目、通知等高频 JSON 仓储升级为串行 `CompletableFuture` 落盘链，在 `AppContext.shutdown()` 时统一 `awaitPendingWrites` 确定性排空，杜绝并发截断与跨平台句柄残留。
- **双模保活心跳与精准异常分级 (`SshClientManager` & `SshService`)**：
  - 状态化 `SshService` 严格采用非单例原型作用域杜绝串线；默认禁用客户端 10 分钟空闲强踢，启用 `keepalive@openssh.com` 双向保活心跳；当开启自定义客户端空闲断开时，自动切换为会话级 `SSH_MSG_IGNORE` 单向保活。
  - 精准识别认证握手超时（`TimeoutException` -> `SERVER_TIMEOUT`）与凭据错误（`SERVER_SSH_AUTH_FAILED`），抑制已关闭占位标签页的过期报错弹窗。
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

### 5.6 智能终端增强、双栏原位模糊检索与 SFTP 实时 Gutter Diff 编辑器

- **双击标签沉浸最大化与记忆恢复 (`ToolWindowManager` & `ToggleTerminalMaximizeEvent`)**：双击任意终端标签、标签栏空白区或平铺分屏顶栏，即可一键折叠左/右/下全部外围工具窗口进入沉浸全屏终端模式；再次双击按快照像素级恢复原有面板与用户拖拽分割比例（自动排除关闭按钮与正文区防误触）。
- **光标跟随式内联自动补全与日志关键字语义着色**：`TerminalAutocompleteController` 聚合历史记录、快捷命令库与 60+ 条常用运维词典，浮窗精准跟随光标像素坐标（备用屏幕 vim/htop/tmux 自动静默）；`TerminalKeywordHighlighter` 以 256 条 LRU 行缓存零侵入高亮 `ERROR`/`FATAL`/`WARN`/`INFO`/URL/`IPv4:Port`/时间戳。
- **双栏文件浏览器原位表头模糊搜索 (`FileNameFuzzySearchSupport`)**：在本地与远程 SFTP 双栏表格中，双击「名称」表头或按下 `Cmd/Ctrl + F` 即刻原位唤醒 24px 紧凑搜索框（与双栏中轴分割线像素级对齐），内置五级相关性排序（精确 > 前缀 > 词边界子串 > 有序子序列 > 多词空格 AND）、命中字符着色与实时 `命中/总数` 计数，双栏过滤态独立维护（刷新保留、切目录自动清空）。
- **SFTP / 本地在线代码编辑器 (`SftpFileEditorPanel`)**：集成 `ShellLexer` 词法着色、`ShellCodeFormatter` 一键格式化、**实时 Gutter Diff 引擎 (`GutterDiffComputer` / `GutterDiffPopup` 局部回滚)**、日志行区间跳转高亮 (`navigateToRange`)，以及共享 SSH 生命周期保护（关闭远程编辑标签绝不断开宿主终端 SSH 连接，终端重连后自动 `rebindSshService` 热切换句柄）。

---

### 5.7 GPU 硬件加速管线、无重启实时主题切换、SVG 图标配色与 macOS 原生自愈窗口

- **跨平台 GPU 硬件渲染管线 (`GpuRenderPipeline`) 与 7 大区域双级 LRU 壁纸 (`AreaWallpaperRenderer`)**：启动首行自动激活 macOS Metal (`sun.java2d.metal=true`)、Windows Direct3D 或 Linux OpenGL/XRender，预转换壁纸为 `TYPE_INT_ARGB_PRE` 显存兼容纹理；覆盖 `TERMINAL` / `EXPLORER` / `SYSTEM_INFO` / `SFTP` / `DIALOG` / `POPUP_MENU` / `FLOATING_POPOVER` 7 大区域，结合 L1 共享源图缓存（8 项）、L2 离屏合成帧缓存（16 帧）与 350ms 动态缩放 GPU 直通防抖。
- **深浅主题无重启实时平滑热切换 (`ThemeUtils.switchThemeLive` & `ThemeRefreshable`)**：集成 `FlatAnimatedLafChange` 淡入淡出过渡动画、绘制期动态求值边框、`UIManager` 全量设计令牌与 SVG 滤镜重注册，全工作区 20+ 核心面板、弹窗及活跃 JediTerm 终端实现 `ThemeRefreshable` 实时换肤，并通过 `MacWindowUtils.syncAllWindowsAppearance` 在 GCD 主队列实时同步所有活跃 `NSWindow` 与毛玻璃 `NSVisualEffectView` 的深浅 `NSAppearance`（仅界面语言变更提示重启）。
- **两级矢量 SVG 图标自定义配色 (`IconColorSettingsSection`)**：浅色主题默认呈现纯净高对比黑色图标，并在「设置 -> 外观」提供全局图标 RGB 着色与全量 **60+ 独立 SVG 矢量图标**实时检索、分类筛选及单图标独立覆盖着色。
- **macOS 原生窗口控制与熄屏唤醒自愈引擎 (`MacWindowUtils`)**：通过 JNA + Objective-C Runtime Method Swizzling 统一接管主窗口、`JDialog` 与独立 `JFrame` 的 34px 透明标题栏红绿灯居中对齐与 AppKit 原生 120Hz 零闪烁拖动，抑制全屏下拉黑条；注册 `ScreenSleepListener` / `SystemSleepListener` / `UserSessionListener`，在长时间熄屏或休眠唤醒时触发三段式脉冲自动恢复 Metal 透明渲染表面。

---

### 5.8 可视化运维剧本编排、国密 SM2/SM3/SM4 与会话全景录像

- **自动化运维脚本引擎 (`PlaybookExecutionEngine` & `PlaybookPanel`)**：支持多步骤可视化编排、`${VAR}` 动态插值、前置探测命令、超时控制、正则断言与容错策略，强制通过 `DangerousCommandFilter` 审计，内置 3 套标准生产巡检剧本模板。
- **国家商用密码套件 (`NationalSmCrypto`) 与硬件密钥 (`Pkcs11HardwareKeyService`)**：基于 Bouncy Castle 1.87 提供 `SM2` / `PBKDF2-HMAC-SM3` / `SM4-128-GCM` 全套国密能力，并支持 OpenSC / YubiKey PKCS#11 私钥永不出卡免密认证。
- **Asciinema v2 会话全景录像与回放 (`SessionCastRecorder` & `SessionCastPlayer`)**：无锁队列 + 虚拟线程流式刷盘生成标准 `.cast` 录像（内置密码输入自动脱敏），`SessionReplayDialog` 基于原子事件游标支持时间轴拖动与 `0.5x ~ 4.0x` 倍速回放。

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

经全量扫描统计，当前工程共包含 **421 个主源码 Java 类**、**149 个测试 Java 类（148 个测试套件 + 1 个全局 CI 生命周期守卫扩展，共 727 个测试用例）** 与 **83 项打包资源文件**，按单一职责分布于 **78 个 Java 包** 中：

```
com.jgl.bovinishell
├── BoviniShellLauncher.java         # 应用主入口 (GPU 管线引导、Guice 初始化、孤儿 MMAP 清理、壁纸预热、内存瘦身、自动更新与云同步自检)
├── ai/                              # 终端主动式 AI 三擎故障诊断引擎
│   ├── AiDiagnosticService          # 离线专家规则 + 本地 Local RAG Top-3 知识库 + JDK HttpClient 在线大模型三擎服务
│   ├── TerminalErrorInterceptor     # 终端输出流 ANSI 清洗与 14 类高频运维及硬件故障特征实时正则拦截器
│   └── TerminalErrorMatch           # 故障命中上下文、根因描述与推荐修复命令载体
├── config/                          # 全局配置模型与强类型常量定义
│   ├── AppConfig / TerminalConfig   # 全局外观、7 大区域壁纸、全局/单图标 RGB 配色、选中高亮 RGB、终端与 Memory Map 回滚配置
│   ├── CloudSyncConfig / McpConfig / RagConfig # 云同步、MCP 四级安全网关与本地混合向量检索配置
│   ├── SessionConfig / KeyConfig    # 全协议会话连接配置 (SSH / Local / Docker / K8s / Serial / VNC / RDP)、PortForwardRule 与密钥元数据
│   └── AppConstants / I18nKeys / AppIcons (60+ 矢量图标注册表) / LogDirPropertyDefiner
├── connection/                      # 统一终端连接抽象与状态机
│   ├── ConnectionManager / ConnectionProvider / TerminalConnection / TerminalStateMachine / ConnectionStatus
│   └── impl/                        # SshConnectionProvider, LocalConnectionProvider, ContainerConnectionProvider,
│                                    #   SerialConnectionProvider, SerialConnection, SerialTtyConnector, PtyProcessTtyConnector
├── container/                       # 云原生容器发现服务
│   └── ContainerDiscoveryService    # 本地 Docker 容器与 Kubernetes Pod 异步探测服务 (读流解耦 + 4s 超时看门狗 + 子进程树清理)
├── core/                            # 微内核容器、并发调度、Leyden AOT、服务器监控与事件总线
│   ├── AotCacheManager              # JDK 25 Project Leyden AOT 缓存生命周期管理（无界面训练、指纹校验、原子提交与方案 B 热更新联动）
│   ├── AppContext / AppModule       # Guice IoC 容器生命周期、首屏懒加载装配、停机异步写排空与 Multibinder 插件化绑定配置
│   ├── AppExecutors                 # 虚拟线程监控池、有界虚拟线程执行器、全局在途异步 IO 追踪排空与物理隔离监控调度器
│   ├── BoundedVirtualExecutorService# 基于信号量限流护栏与确定性完成计数的 JDK 25 虚拟线程执行器
│   ├── EventBusManager              # 支持类继承链派发、主线程自动投递与 WeakReference 防泄漏的事件总线
│   ├── event/                       # 26 个跨模块解耦领域事件 (含 ToggleTerminalMaximizeEvent, GitTaskProgressEvent, McpAuditEvent 等)
│   ├── monitor/                     # 服务器监控与资深 SRE 巡检引擎 (SystemMonitorTask, ServerInspectionCollector, ServerInspectionSnapshot)
│   ├── progress/                    # 异步任务进度管理器 (ProgressManager, ProgressTask)
│   └── transfer/                    # 虚拟线程 + 信号量限流 SFTP 文件传输管理器 (TransferManager, TransferTask)
├── crypto/                          # 国家商用密码算法套件
│   └── NationalSmCrypto             # 基于 BouncyCastle 1.87 的 SM2 签名验签、PBKDF2-HMAC-SM3 与 SM4-128-GCM 实现
├── exception/                       # 统一三级异常体系 (BaseException -> ProgramException / ServerException / OtherException, ErrorCode)
├── infrastructure/storage/          # 原子化本地持久化基础设施
│   └── JsonFileDataStorageService   # .tmp 临时文件 + ATOMIC_MOVE 原子替换写盘与默认模板自动释放
├── keymanager/                      # SSH 密钥与硬件智能卡核心
│   ├── KeyManagerService            # Ed25519 (EdDSA) / RSA / ECDSA 密钥生成、校验与指纹提取
│   └── Pkcs11HardwareKeyService     # 基于 SunPKCS11 的 YubiKey / 智能卡 / HSM 硬件密钥认证服务
├── mcp/                             # 零依赖内置双模 MCP 2.0 协议总线与企业级安全审计体系
│   ├── server/                      # EmbeddedMcpHttpServer (127.0.0.1:1997 · Streamable HTTP /mcp 与 SSE /sse 双模服务端)
│   ├── core/                        # McpJsonRpcDispatcher, McpCapabilityRegistry, McpSessionBridge, McpExecutionContext
│   ├── logging/                     # McpOperationFileLogger (按天零截断全量输入输出日志 mcp-yyyy-MM-dd.log 与 turnId 区间定位)
│   ├── security/                    # McpSecurityGateway, McpSecurityPolicy (4档), McpApprovalDecision, CommandRiskClassifier,
│   │                                #   McpSensitivePathGuard, McpSecretRedactor, McpAuditRecord, McpAuditStep
│   ├── protocol/                    # JsonRpcMessage, McpToolSchema, McpResourceSchema, McpPromptSchema
│   ├── tools/                       # 13 大内置 MCP 工具 (SessionList, SessionConnect, SshBackgroundExec, TerminalSendCommand,
│   │                                #   TerminalReadScreen, ServerMetrics, SftpFile, OpenRemoteEditor, GitStatus, GitDiff,
│   │                                #   RagSearch, RagSaveRunbook, LanPingScan)
│   ├── resources/                   # BoviniWorkspaceResourceProvider (暴露活动会话、终端屏幕、脚本库、快捷命令库与私有 Runbook 知识库)
│   ├── prompts/                     # ServerDiagnosePromptProvider, TerminalErrorExplainPromptProvider
│   └── client/                      # McpClientConnection (外部 MCP 扩展客户端连接器)
├── model/                           # 核心领域模型 (AreaType 7大区域, TerminalTab, TerminalModel, CommandItem, domain/tree/*)
├── netscan/                         # Ping Test 跨平台零依赖局域网快速扫描子系统
│   ├── engine/                      # PingEngine SPI, PlatformPingEngine, WindowsIcmpJnaBridge (IPHLPAPI), PosixIcmpJnaBridge (libc), ProcessPingFallbackEngine
│   ├── model/                       # LanScanConfig, HostScanState, HostScanEvent, HostScanSnapshot, LanScanSummary, PingResult, SubnetCandidate
│   └── LanScanCoordinator / LanScanConfigValidator / SubnetDiscoveryService / ArpTableResolver / PortProbeService
├── pipeline/                        # 安全指令执行责任链管道
│   ├── DefaultCommandPipeline       # 责任链编排器 (CommandPipeline, CommandFilterChain, CommandExecutionContext)
│   └── filter/                      # VariableInterpolationFilter -> DangerousCommandFilter (11类高危规则) -> HistoryAuditFilter
├── playbook/                        # 自动化运维脚本编排子系统
│   ├── Playbook / PlaybookStep      # 脚本实体与步骤模型 (变量字典、前置检查、超时、正则断言、容错策略)
│   ├── PlaybookExecutionEngine      # 有界虚拟线程异步执行与高危命令拦截引擎
│   └── PlaybookRepository / JsonPlaybookRepository (内置 3 套工业标准巡检剧本自动初始化)
├── rag/                             # 本地轻量混合向量检索 (Local RAG) 知识库子系统
│   ├── model/                       # RagSourceType, KnowledgeChunk, RagSearchHit
│   ├── ingest/                      # MarkdownRunbookChunker (标题层级与代码块保护 + McpSecretRedactor 强制脱敏), DefaultRunbookSeeder
│   ├── embedding/                   # EmbeddingProvider, OfflineFeatureHashEmbeddingProvider (512维零网络), HttpApiEmbeddingProvider
│   └── index/                       # HybridRagQueryEngine (RRF 融合), MmapQuantizedVectorStore (vectors.mmap Int8), SreBm25InvertedIndex
├── recording/                       # Asciinema v2 会话全景录像与回放子系统
│   └── SessionCastRecorder / SessionCastPlayer / SessionCastHeader / SessionCastEvent
├── remotedesktop/                   # 嵌入式 VNC 图形画布与自动 SSH 隧道托管原生 RDP 子系统
│   ├── SshTunnelEndpointResolver    # 远程桌面自动前置 SSH ProxyJump 本地隧道解析与确定性回收器
│   ├── vnc/                         # RfbVncClient (纯 Java RFB 3.8 · DES 位翻转 · Raw/CopyRect/RRE/Hextile/ZRLE), VncPixelFormat, VncKeysymMapper
│   └── rdp/                         # NativeRdpSessionLauncher (0600 零明文口令临时 .rdp 生成与 mstsc / Windows App / xfreerdp 受管调度)
├── repository/                      # 9 大核心仓储接口与串行异步 JSON 实现 (Config, Session, Project, Command, Script,
│                                    #   Key, History, Notification, McpAudit)
├── serial/                          # Serial / COM 嵌入式硬件与网络交换机串口调试子系统
│   └── SerialPortBackend / JSerialCommBackend / LoopbackSerialPortBackend / SerialPortDiscoveryService /
│       SerialLineConfig / SerialPinState / SerialPortDescriptor / SerialPortChannel / SerialHexTapBuffer
├── service/                         # 应用层服务 (SessionHierarchyService 树形编排, ConfigImportExportService 多端配置归档迁移)
├── ssh/                             # SSH / SFTP 核心传输层
│   ├── SshClientManager             # 全局单例 Apache MINA SSHD NIO2 连接池与双模自适应保活心跳
│   ├── BoviniServerKeyVerifier      # TOFU known_hosts 主机公钥校验器 (PROMPT / AUTO_ACCEPT / STRICT / OFF)
│   ├── SshService / SshTtyConnector # 原型作用域会话服务、5级 ProxyJump、-L/-R/-D 端口转发与 Shell 通道桥接
│   └── SftpService / SftpServiceImpl / SftpBrowserWidget / SftpTransferHandler / SftpNotificationUtils
├── sync/                            # 零知识 E2EE 云同步与原生 Git 引擎
│   ├── impl/CloudSyncServiceImpl    # 三路 SHA256 指纹冲突检测、非静默提交守卫、底部拉取进度派发与滚动还原点编排
│   ├── crypto/SyncVaultCrypto       # 国际 AES-256-GCM / 国密 SM4-128-GCM + GZIP + AAD 加密信封引擎
│   ├── snapshot/SyncSnapshotAssembler # 确定性快照组装、SSH 私钥 0600 重映射与 Git 历史提交链凭据自愈
│   ├── git/                         # GitEnvironmentService (原生 Git CLI、防中文劫持、空仓库无损拉取对齐与默认分支探测)
│   ├── provider/impl/               # GitNativeSyncProvider, GitRepoContentsSyncProvider (GitHub/Gitee/GitLab),
│   │                                # WebDavCloudSyncProvider, LocalFolderCloudSyncProvider, GistCloudSyncProvider
│   └── model/                       # CloudSyncProviderType, SyncVaultEnvelope, SyncPlainSnapshot, SyncConflictInfo
├── terminal/buffer/                 # 堆外内存映射终端回滚缓冲引擎
│   ├── MmapScrollbackBuffer         # Direct 内存行索引 + MappedByteBuffer 环形日志存储、全文检索与孤儿文件清理
│   └── DirectBufferCleaner          # 基于 Unsafe.invokeCleaner 的确定性堆外内存与文件映射释放器
├── ui/                              # 现代 Swing 视图层、实时主题协议与硬件渲染管线
│   ├── render/GpuRenderPipeline     # 跨平台 Metal / Direct3D / OpenGL 硬件加速引导与显存纹理转换
│   ├── AreaWallpaperRenderer        # 7 大区域独立壁纸渲染器 (L1 源图 + L2 离屏帧双级 LRU 缓存 + 350ms 缩放直通)
│   ├── ThemeRefreshable             # 全工作区无重启实时深浅主题热切换协议接口
│   ├── MainWindow / TopBarPanel / FarLeftBarPanel / FarRightBarPanel / StatusBarPanel / SideBarBadgePainter / ToolWindowManager
│   ├── SwingTerminalPanel / TerminalAreaController / TerminalSessionManager / LocalFileBrowserWidget
│   ├── ExplorerPanel / SftpPanelWrapper / CommandEditorPanel / SystemInfoPanel / KeyManagerPanel / PlaybookPanel / McpMonitorPanel
│   ├── components/                  # RoundedCardPanel, RoundedSelectionTable, FileBrowserTableSupport, FileNameFuzzySearchSupport,
│   │                                #   IpMatrixCanvas, TiledTerminalPanel, TerminalTileCard, DropdownSelectButton, MetricBar, ImageHoverPreviewSupport 等
│   ├── dialog/                      # ServerDetailDialog (独立顶层 JFrame), LanScannerDialog (独立顶层 JFrame Ping Test), SettingsDialog, NewSessionDialog, PortForwardDialog,
│   │   │                            # GitCommitDialog, GitDiffDialog, HostKeyMismatchDialog, McpApprovalDialog, McpUsageGuideDialog,
│   │   │                            # AiDiagnosticDialog, SessionReplayDialog, DialogTitleBarPanel, DialogWallpaperSupport 等
│   │   └── settings/                # 10 个模块化设置组件 (About, IconColorSettingsSection, ImportExport, Keymap,
│   │                                #   Mcp, ScriptEditor, SystemGeneral, TerminalConnection, ThemePackageImporter, SettingsSection)
│   ├── editor/                      # SftpFileEditorPanel (含重连热绑与日志行区间跳转), LineNumberGutter, GutterDiffComputer, GutterDiffPopup
│   ├── rag/                         # KnowledgeBaseSidePanel (右侧运维知识库面板：混合语义检索、一键填入终端草稿与源码行定位)
│   ├── remotedesktop/               # RemoteDesktopPanel (嵌入式零拷贝 VNC 画布 + HiDPI 逆向坐标映射 + 原生受管 RDP 状态卡片)
│   ├── serial/                      # SerialControlStripPanel (28px 串口实时状态控制条：波特率热切、DTR/RTS、Break 信号与 Hex 监视窗)
│   ├── sync/                        # CloudSyncSidePanel, CloudSyncSettingsPanel, CloudSyncConflictDialog, CloudSyncNotificationHelper,
│   │                                # GitLogPanel (MVP), GitLogPresenter, GitGraphSubjectCellRenderer, GitTaskStatusBarWidget
│   ├── syntax/                      # ShellLexer, ShellToken, ShellTokenType, ShellSyntaxTheme
│   ├── terminal/                    # TerminalAutocompleteController, TerminalInlineCompletionProvider, TerminalInputLineTracker,
│   │                                # TerminalKeywordHighlighter, TerminalSelectionColorResolver, TerminalAiDiagnosticBadge
│   └── transfer/                    # TransferStatusBarWidget, TransferProgressPopup, TransferTaskRowPanel, FolderTransferDetailDialog
├── updater/                         # 应用内更新服务 (AutoUpdateService SHA-256 校验与热替换重启, ReleaseInfo, VersionComparator)
└── utils/                           # 全局核心工具集 (MacWindowUtils, ThemeUtils [含 switchThemeLive], I18nUtils [NoFallbackControl],
                                     #   PasswordCrypto, FontUtils, IconUtils, ToastUtils, ShellCodeFormatter, PinyinUtils, ImageDecodeUtils 等)
```

---

## 7. 快速开始与跨平台分发构建

### 7.1 开发环境要求
- **JDK 版本**: OpenJDK 25 LTS（推荐 Eclipse Temurin 25 或 Oracle JDK 25）
- **构建工具**: Maven 3.9.14（工程已内置跨平台 Wrapper `./mvnw` 与 `mvnw.cmd` 及 `.mvn/jvm.config`，非 CI 环境自动启用阿里云镜像加速）
- **终端用户运行环境**: **无需本机安装任何 JDK/JRE**，全平台安装包均内置裁剪后的 11 模块精简 JDK 25 运行时与 Leyden AOT 缓存
- **支持系统**: macOS 12+ (Apple Silicon `arm64` / Intel `x86_64`)、Windows 10/11 (64-bit)、主流 Linux 发行版

### 7.2 快速编译、测试、国际化生成与本地运行

```bash
# 1. 克隆代码仓库
git clone https://github.com/hhuangjjingccheng/BoviniShell.git
cd BoviniShell

# 2. 执行全量自动化测试套件 (148 个测试套件 / 727 个测试用例)
./mvnw clean test

# (可选) 无头 CI 沙箱模式运行全量单测 (与 GitHub Actions 三端矩阵一致)
./mvnw test -B -Dbovinishell.test.mode=true -Djava.awt.headless=true

# (可选) 修改 messages.properties 后重新生成强类型 I18nKeys.java
bash sh/generate_i18n_keys.sh

# 3. 打包生成单一可执行 Shaded Fat JAR
./mvnw clean package -DskipTests -B
# 构建产物: target/BoviniShell-1.0.1-fat.jar

# 4. 本地直接启动（推荐附加 JDK 25 紧凑对象头、JNI 白名单与 Leyden AOT 参数）
java -Xmx512m -XX:+UseG1GC -XX:+UseCompactObjectHeaders -XX:+UseStringDeduplication \
     --enable-native-access=ALL-UNNAMED --sun-misc-unsafe-memory-access=allow \
     -XX:AOTMode=auto \
     -Dapple.awt.application.appearance=system \
     -Dapple.laf.useScreenMenuBar=true \
     -jar target/BoviniShell-1.0.1-fat.jar
```

### 7.3 跨平台全自包含原生分发打包 (`packing/` & GitHub Actions)

项目在 [`packing/`](packing) 与 [`.github/workflows/`](.github/workflows) 下提供了完整的三端持续集成（[`ci.yml`](.github/workflows/ci.yml) Temurin JDK 25 `macos-latest` / `ubuntu-latest` / `windows-latest` 矩阵测试门禁与失败堆栈自动诊断）及全平台**零本机 JDK 依赖**自包含原生安装包发布流水线（[`build-release.yml`](.github/workflows/build-release.yml)）：

| 目标平台 | 状态 | 打包脚本 / 清单 | 产物形态 | 架构特点 |
| :--- | :---: | :--- | :--- | :--- |
| **macOS 全自包含安装包 + 公证** | ✅ 已完成 | [`packing/build-mac-app.sh`](packing/build-mac-app.sh)<br>[`packing/mac/notarize-mac-app.sh`](packing/mac/notarize-mac-app.sh) | 自包含 `.dmg` / `.pkg` | `jlink` 精准裁剪 11 个 JDK 25 核心模块 + 同运行时预训练 Leyden AOT 缓存 + `jpackage`，支持 Hardened Runtime 与 Apple 官方公证，用户无需安装 JDK。 |
| **Windows 全自包含安装包 / MSIX** | ✅ 已完成 | [`packing/build-win-exe.ps1`](packing/build-win-exe.ps1) / [`packing/build-win-exe.sh`](packing/build-win-exe.sh)<br>[`packing/win/build-win-msix.ps1`](packing/win/build-win-msix.ps1) | 自包含 `.exe` / Inno Setup / Windows Store `.msix` | 内置 11 模块精简 JDK 25 运行时与预训练 Leyden AOT 缓存，支持桌面快捷方式与 Windows 10/11 应用商店 MSIX 标准签名分发。 |
| **Linux 全自包含多格式发行包** | ✅ 已完成 | [`packing/linux/build-linux-packages.sh`](packing/linux/build-linux-packages.sh)<br>[`packing/linux/com.jgl.BoviniShell.yml`](packing/linux/com.jgl.BoviniShell.yml) | 自包含 `.deb` / `.rpm` / Flatpak | 内置精简 JDK 25 运行时与 Leyden AOT 缓存，符合 Freedesktop Desktop Entry 与 AppStream Metainfo 标准，不依赖宿主 JDK。 |
| **应用内热替换更新包（方案 B 闭环）** | ✅ 已完成 | [`build-release.yml`](.github/workflows/build-release.yml) + `AutoUpdateService` + `AotCacheManager` | `BoviniShell-<ver>-fat.jar` + `.sha256` | 固定内部 `BoviniShell-fat.jar` 入口映射，客户端流式下载并完成 SHA-256 校验后热替换重启，同步清理旧 `.aot` 并在新版本空闲期后台静默重建新版 AOT 缓存。 |

---

## 8. 架构师深度审计：全量完成度矩阵、治理闭环与演进路线图

通过对全工程 **421 个主源码类与 149 个测试类（148 个测试套件 / 727 个测试用例）** 进行全量静态扫描与架构合规性审计（严格对照 [`AGENTS.md`](AGENTS.md) 与 [`skills/SKILL-zh.md`](skills/SKILL-zh.md) 工程准则），汇总当前各子系统完成度状态、已闭环的架构治理成果以及后续演进路线图。

### 8.1 全工程核心模块完成度审计总表

| 审计域 / 子系统 | 核心源码规模 | 专项测试覆盖 | 关键能力与工程质量门禁状态 | 完成标记 |
| :--- | :--- | :--- | :--- | :---: |
| **微核容器、虚拟线程与异步排空** | `core/*` (35 类) | `VirtualThreadPenetrationTest`、`OomProtectionAuditTest`、`ArchitectureComplianceTest` | Guice `Multibinder` 插件化装配、有界虚拟线程舱壁、在途异步 I/O 追踪与停机排空、弱引用 `EventBusManager` | ✅ 已完成 |
| **SSH 连接池、跳板隧道与 TOFU** | `ssh/*`、`connection/*` (29 类) | `SshIdleTimeoutAndKeepAliveTest`、`ProxyJumpAndPortForwardTest`、`BoviniServerKeyVerifierTest` | 全局 NIO2 池化、`SshService` 原型作用域隔离、双模保活心跳、5 级 ProxyJump、`-L/-R/-D` 隧道、4 级 TOFU 策略 | ✅ 已完成 |
| **硬件串口 (Serial / COM) 调试** | `serial/*`、`ui/serial/*` (13 类) | `SerialConnectionAndPacingTest`、`NewSessionDialogTest` | `jSerialComm` 免驱跨平台 UART/Console、交换机行间节流防丢包、波特率热切、`DTR/RTS/Break` 控制与双工 Hex 监视窗 | ✅ 已完成 |
| **嵌入式 VNC 与受管原生 RDP 桌面** | `remotedesktop/*`、`ui/remotedesktop/*` (6 类) | `VncRfbAndRdpTunnelTest`、`TerminalTabStatusDotTest` | 纯 Java RFB 3.8 零重分配画布 (`Raw`/`CopyRect`/`RRE`/`Hextile`/`ZRLE`)、自动 SSH 隧道托管 `0600` 原生 RDP 通道 | ✅ 已完成 |
| **现代终端、容器直连与堆外缓冲** | `terminal/*`、`container/*`、`ui/terminal/*` (10+ 类) | `MmapScrollbackBufferTest`、`DirectBufferCleanerTest`、`ContainerConnectionProviderTest`、`TerminalTabDoubleClickMaximizeTest` | JediTerm + Pty4J (`ConPTY` 兼容)、Docker/K8s 看门狗探测、堆外 MMAP 环形回滚、三层补全、关键字着色、双击沉浸最大化 | ✅ 已完成 |
| **双栏 SFTP 与 Gutter Diff 编辑器** | `ui/editor/*`、`ui/transfer/*`、`FileNameFuzzySearchSupport` | `SftpDualPaneAndWallpaperTest`、`FileBrowserFuzzySearchTest`、`GutterDiffTest`、`SftpFileEditorAndDownloadClickTest` | 虚拟线程限流传输、双击「名称」表头原位模糊检索、实时 Gutter Diff 局部回滚、重连热绑、日志区间跳转定位 | ✅ 已完成 |
| **独立窗口 6 维 SRE 服务器深诊** | `core/monitor/*`、`ServerDetailDialog` (6 类) | `ServerDetailDialogAndCollectorTest`、`CoreMonitorAndExceptionTest` | 独立顶层 `JFrame`、单次 RTT 26 分节采集、14 类健康告警、10 行自适应视口、折行日志防裁切、右键终端排障联动 | ✅ 已完成 |
| **Ping Test 局域网快速扫描** | `netscan/*`、`LanScannerDialog`、`IpMatrixCanvas`、`LanPingScanTool` (19 类) | `QuickPingAndMcpLanScanTest`、`PosixIcmpPacketTest`、`TopBarAndNavigationIconsTest` | 零新增依赖跨平台原生 JNA ICMP、独立顶层 `JFrame`（打开自动扫描 + 置顶）、ARP MAC、运维端口快扫、会话高亮、单机持续 Ping 与可开关 MCP 只读工具 | ✅ 已完成 |
| **零知识 E2EE 云同步与原生 Git** | `sync/*`、`ui/sync/*` (34 类) | `CloudSyncProvidersAndServiceTest`、`SyncVaultCryptoTest`、`GitEnvironmentServiceTest`、`GitLogAndConsoleOperationTest` | AES/SM4 双栈信封、GitHub/Gitee/GitLab/通用 Git/WebDAV/本地云盘、私有 Runbook 同步与 `rag/` 隔离、IDEA 级拓扑工作台 | ✅ 已完成 |
| **双模 MCP 2.0 总线与四级安全网关** | `mcp/*`、`McpMonitorPanel`、`McpApprovalDialog`、`McpUsageGuideDialog` (31 类) | `McpSecurityHardeningTest`、`McpServerAndSecurityTest`、`McpToolsAndProtocolTest`、`McpAuditPersistenceAndJumpTest`、`McpOperationFileLoggerTest` | 13 Tools（含可热开关的 Ping Test 工具）/ 5 Resources / 2 Prompts、4 档安全策略、Diff 审批与租约、高敏读写守卫、输出凭据脱敏、轮次聚合与按天全量日志双向跳转 | ✅ 已完成 |
| **本地混合向量检索 (Local RAG) 与三擎诊断** | `rag/*`、`ai/*`、`ui/rag/*` (16 类) | `HybridRagEngineAndSyncBoundaryTest`、`TerminalErrorInterceptorAndAiServiceTest` | 堆外 `vectors.mmap` Int8 量化 + BM25F RRF 混合语义检索、强制入库脱敏、14 类故障毫秒级拦截、离线+RAG+LLM 三擎会诊 | ✅ 已完成 |
| **剧本编排、国密套件与全景录像** | `playbook/*`、`crypto/*`、`keymanager/*`、`recording/*` (12 类) | `PlaybookEngineAndRepositoryTest`、`NationalSmCryptoAndVaultTest`、`Pkcs11HardwareKeyServiceTest`、`SessionCastRecorderAndPlayerTest` | 可视化 Playbook 编排、国密 SM2/SM3/SM4、PKCS#11 YubiKey/HSM 硬件密钥、Asciinema v2 `.cast` 无锁录制与倍速回放 | ✅ 已完成 |
| **GPU 管线、实时换肤与窗口自愈** | `GpuRenderPipeline`、`AreaWallpaperRenderer`、`ThemeUtils`、`MacWindowUtils`、`IconColorSettingsSection` | `GpuRenderPipelineTest`、`AreaWallpaperLruCacheTest`、`LiveThemeSwitchTest`、`IconColorCustomizationTest`、`MacWindowTest` | Metal/D3D/OpenGL 加速、7 区域双级 LRU 壁纸、无重启深浅主题热切换、60+ SVG 图标配色、macOS 120Hz 拖动与熄屏自愈 | ✅ 已完成 |
| **跨平台分发、自动更新与三端 CI** | `updater/*`、`packing/*`、`.github/workflows/*` | `AutoUpdateServiceTest`、`CiTestLifecycleGuardExtension` | macOS DMG/PKG 公证、Windows EXE/MSIX、Linux DEB/RPM/Flatpak、SHA-256 热更新、macOS/Ubuntu/Windows 三端 CI 门禁 | ✅ 已完成 |

---

### 8.2 已落地的核心架构治理成果 (P0 ~ P4 全面闭环)

- [x] ✅ **【已完成 · P0】状态化服务作用域修正、跨机 PBKDF2 口令派生与版本库净化**
  - 修正 `AppModule` 中状态化 `SshService` 的误单例绑定为非单例原型作用域，杜绝多会话并发串线风险；
  - 在 `PasswordCrypto` 中落地基于 `PBKDF2-HMAC-SHA256` / `PBKDF2-HMAC-SM3`（210,000 次迭代）的跨设备共享口令三级解密与本机 `.master.key`（`0600` 权限）双轨隔离机制；
  - 解绑历史被追踪运行日志、加固 `.gitignore`，并补齐根目录 Apache 2.0 [`LICENSE`](LICENSE) 与 [`md/用户手册.md`](md/用户手册.md)。
- [x] ✅ **【已完成 · P1】连接保活稳定性、macOS 原生窗口自愈、组件去重与国际化收口**
  - 修复 SSH 保活心跳与客户端空闲超时冲突（默认永不空闲强踢），精准分离认证握手超时（`SERVER_TIMEOUT`）与凭据错误（`SERVER_SSH_AUTH_FAILED`），抑制已关闭占位标签页的延迟弹窗，并将「测试连接」结果统一联动至右侧通知中心；
  - 统一 `DialogTitleBarPanel` 34px 透明标题栏与 AppKit 原生 120Hz 零闪烁拖动，落地独立顶层 `JFrame` 红绿灯居中与熄屏唤醒后的 Metal 透明表面三段式脉冲自动恢复；
  - 提炼 `FileBrowserTableSupport` 与 `RoundedSelectionTable` 消除双栏文件浏览器及多处圆角表格近 400 行重复代码；启用 `I18nUtils` `NoFallbackControl`，移除冗余重复的 `messages_en.properties` 并统一规范化点分国际化键名。
- [x] ✅ **【已完成 · P2】7 个 `@Deprecated` 历史兼容类彻底退役与双工具包合一**
  - 全量迁移测试中的历史门面调用，物理删除 `AppConfigManager`、`SessionManager`、`HistoryManager`、`ProjectManager`、`ScriptManager`、`TerminalWallpaperRenderer` 与 `KeyManagerDialog` 共 7 个废弃兼容类；
  - 将原分裂的 `com.jgl.bovinishell.util` 包下终端补全/高亮辅助类统一并入 `com.jgl.bovinishell.ui.terminal`。
- [x] ✅ **【已完成 · P3】智能镜像切换、三端 CI 矩阵、异步落盘排空与自动化架构合规门禁**
  - 通过 `pom.xml` `!env.CI` Profile 实现本地开发自动启用阿里云镜像、GitHub Actions 海外 Runner 自动直连 Maven Central；
  - 升级 `.github/workflows/ci.yml`（Actions v5 + 失败 Surefire Dump 自动诊断）覆盖 `macos-latest` / `ubuntu-latest` / `windows-latest` 三端无头矩阵；通过 `AppExecutors` 在途异步 I/O 排空、串行化 JSON 仓储落盘链与 JUnit 5 SPI 全局扩展 `CiTestLifecycleGuardExtension` 彻底根除三端 CI 竞态与 `@TempDir` 句柄残留；
  - 落地 `ArchitectureComplianceTest` 自动化架构门禁单测，每次构建自动拦截 `SshService` 单例回潮、废弃类回潮、`printStackTrace`/`System.out`/`TODO` 以及 UI 层强引用 EventBus 订阅。
- [x] ✅ **【已完成 · P4】企业级 MCP 四级安全加固、全工作区无重启换肤、原位模糊检索与全量静态缺陷清零**
  - 三阶段重构升级 MCP 安全体系：落地四档安全策略（新增 `DRAFT_ONLY` 草稿审阅模式）、`McpApprovalDialog`（SFTP Unified Diff 预览、最小作用域临时租约、60s 倒计时自动拒绝）、`McpSensitivePathGuard` 高敏读写守卫、`McpSecretRedactor` 输出凭据脱敏、写前 `.bovini.bak` 自动备份、问答级多步调用轮次聚合（`turnId`）、`McpOperationFileLogger` 按天全量日志双击区间高亮跳转及 `McpUsageGuideDialog` 提问模板弹窗；
  - 落地 `ThemeUtils.switchThemeLive` + `ThemeRefreshable` 深浅主题无重启平滑热切换（同步刷新 macOS 原生 `NSAppearance` 与活跃终端），新增 `IconColorSettingsSection` 全局与 60+ 单 SVG 图标独立配色，新增双栏文件浏览器双击表头原位模糊检索（`FileNameFuzzySearchSupport`）与双击标签栏终端区沉浸最大化；
  - 完成全项目静态代码检查高危缺陷与编译器 `unchecked` 警告清零（升级 `AtomicLong`/`AtomicInteger` 原子计数器、修复流句柄关闭、消除 `LineNumberGutter` 重复表达式告警等）。

---

### 8.3 长线模块化重构演进追踪 (Phase A ~ Phase C)

| 演进阶段 | 涉及核心模块 | 已完成里程碑与待继续拆分项 | 当前进度 |
| :---: | :--- | :--- | :---: |
| **Phase A** | `SettingsDialog`<br>(`ui/dialog/settings/*`) | - [x] ✅ **已完成**：提炼 `SettingsSection` 统一契约，已独立拆分出 `AboutSettingsPanel`、`IconColorSettingsSection`（704 行 SVG 图标配色模块）、`ImportExportSettingsPanel`、`KeymapSettingsPanel`、`McpSettingsPanel`、`ScriptEditorSettingsPanel`、`SystemGeneralSettingsPanel`、`TerminalConnectionSettingsPanel`、`ThemePackageImporter` 及 `CloudSyncSettingsPanel` 共 10 个高内聚设置组件（已彻底移除不再需要的本机 Java 运行环境页），并解耦无重启主题热切换判定。<br>- [ ] 🚧 **待演进**：将 `SettingsDialog` 剩余内联的 7 大区域壁纸微缩预览、弹框壁纸微缩预览与终端字体配色预览进一步抽离为独立 `SettingsSection`，将宿主窗口行数压降至 800 行以内。 | 🟢 进行中 (75%) |
| **Phase B** | `MacWindowUtils` /<br>`GitEnvironmentService` | - [x] ✅ **已完成**：`MacWindowUtils` 完成 34px 标题栏红绿灯居中、120Hz 原生拖动、全屏黑条抑制、熄屏唤醒三段脉冲自愈与 GCD `syncAllWindowsAppearance` 实时深浅外观同步；`GitEnvironmentService` 完成全量静态告警清理、流句柄 `try-with-resources` 加固、防中文 Locale 劫持与未初始化空仓无损拉取。<br>- [ ] 🚧 **待演进**：按职责将 `MacWindowUtils` 物理拆分为 ObjC 桥接、标题栏、全屏与电源唤醒守护 4 个包级协作者类；将 `GitEnvironmentService` 拆分为 CLI 进程执行器与拓扑图解析器。 | 🟢 进行中 (60%) |
| **Phase C** | `ServerDetailDialog` | - [x] ✅ **已完成**：落地无主独立顶层 `JFrame`、单次 RTT 6 大维度 26 分节探针、表格 10 行自适应视口、日志折行真实视觉高度计算、全分类标题防遮挡与右键终端排障闭环。<br>- [ ] 🚧 **待演进**：将 6 大运维诊断分类卡片从宿主窗口拆分为独立子视图面板类并开放自定义巡检页签 SPI。 | 🟢 进行中 (65%) |

---

### 8.4 下一代架构演进路线图 (Roadmap)

#### 阶段一：异构协议融合与云原生连接矩阵
- [x] ✅ **[已完成]** 本地跨平台伪终端直连（macOS/Linux `/dev/ptmx` 与 Windows `ConPTY` 自适应）(`LocalConnectionProvider`)
- [x] ✅ **[已完成]** SSH 异步连接池、5 级级联 ProxyJump 跳板机与可视化 `-L`/`-R`/`-D` 端口转发 (`SshService`)
- [x] ✅ **[已完成]** Kubernetes Pod / Docker Exec 容器免 SDK 直连挂载与超时看门狗自动发现 (`ContainerConnectionProvider` / `ContainerDiscoveryService`)
- [x] ✅ **[已完成]** Serial / COM 嵌入式硬件与网络交换机串口调试驱动接入（`SerialConnectionProvider` / `JSerialCommBackend` / `SerialControlStripPanel`）
- [x] ✅ **[已完成]** 嵌入式轻量级 VNC / RDP 远程图形桌面通道集成（`RfbVncClient` / `NativeRdpSessionLauncher` / `RemoteDesktopPanel`）

#### 阶段二：底层传输、深度可观测性与桌面交互极致调优
- [x] ✅ **[已完成]** Project Loom 虚拟线程全链路渗透、有界信号量舱壁执行器与停机在途异步 I/O 确定性排空 (`AppExecutors`)
- [x] ✅ **[已完成]** 终端回滚缓冲区堆外 Direct 索引 + Memory Map 环形文件与 `Unsafe.invokeCleaner` 确定性释放 (`MmapScrollbackBuffer`)
- [x] ✅ **[已完成]** 跨平台 Metal / Direct3D / OpenGL 硬件加速、7 大区域双级 LRU 壁纸引擎与 macOS 熄屏唤醒 Metal 表面自愈 (`GpuRenderPipeline` / `MacWindowUtils`)
- [x] ✅ **[已完成]** 深浅主题无重启实时平滑热切换 (`ThemeRefreshable` + GCD `NSAppearance`) 与全局/60+ 单 SVG 矢量图标自定义 RGB 配色 (`IconColorSettingsSection`)
- [x] ✅ **[已完成]** 独立顶层窗口 6 大维度资深 SRE 服务器深度诊断台（自适应 10 行视口 + 终端右键排障联动）(`ServerDetailDialog`)
- [x] ✅ **[已完成]** 双击标签栏终端区沉浸最大化记忆切换与双栏文件浏览器双击表头原位模糊搜索 (`FileNameFuzzySearchSupport`)

#### 阶段三：零信任企业级安全合规与国密标准扩充
- [x] ✅ **[已完成]** PKCS#11 硬件安全密钥（YubiKey / 智能卡 / HSM）私钥不出卡免密认证集成 (`Pkcs11HardwareKeyService`)
- [x] ✅ **[已完成]** 国家商用密码算法套件（`SM2` / `PBKDF2-HMAC-SM3` / `SM4-128-GCM`）与零知识云同步信封双栈适配 (`NationalSmCrypto` / `SyncVaultCrypto`)
- [x] ✅ **[已完成]** 跨机共享口令 PBKDF2 动态派生与本机 `.master.key`（`0600`）双轨凭据隔离 (`PasswordCrypto`)
- [x] ✅ **[已完成]** SSH 主机公钥 TOFU 校验、四级安全策略与变更交互确认自愈 (`BoviniServerKeyVerifier` / `HostKeyMismatchDialog`)
- [x] ✅ **[已完成]** Asciinema v2 (`.cast`) 会话全景无锁异步录制、输入脱敏与 `0.5x~4.0x` 倍速时间轴回放引擎 (`SessionCastRecorder` / `SessionCastPlayer`)

#### 阶段四：从内置 MCP 2.0 总线向主动式 Autonomous SRE Agent 跃迁
- [x] ✅ **[已完成]** 零依赖内置双模 MCP 2.0 服务总线（Streamable HTTP + SSE，暴露 12 Tools / 5 Resources / 2 Prompts）(`EmbeddedMcpHttpServer`)
- [x] ✅ **[已完成]** 企业级四档 MCP 安全审批护栏（`READ_ONLY` / `DRAFT_ONLY` / `GUARDED` / `AUTO_APPROVE`）、Unified Diff 审批、临时租约、高敏读写守卫与输出凭据自动脱敏 (`McpSecurityGateway`)
- [x] ✅ **[已完成]** MCP 问答级多步调用自动聚合（`turnId`）、按天零截断全量审计日志双击区间跳转（`McpOperationFileLogger`）与双语提问模板库（`McpUsageGuideDialog`）
- [x] ✅ **[已完成]** 终端错误流 14 类高频故障特征毫秒级拦截 + 离线专家规则、本地 RAG 知识库与在线 LLM 三擎会诊 (`TerminalErrorInterceptor` / `AiDiagnosticService`)
- [x] ✅ **[已完成]** 可视化自动化运维脚本（Playbook）编排与 GitHub / Gitee / GitLab / 通用 Git 原生版本控制工作台 (`PlaybookExecutionEngine` / `GitLogPanel`)
- [x] ✅ **[已完成]** 基于本地轻量向量索引（Local RAG）的历史排障日志与私有运维 Runbook 知识库自然语言语义检索（`HybridRagQueryEngine` / `MmapQuantizedVectorStore` / `KnowledgeBaseSidePanel`）

#### 阶段五：跨平台交付矩阵与工程现代化演进
- [x] ✅ **[已完成]** 全面升级至 **JDK 25 LTS** + **Project Leyden AOT Cache（JEP 483 / 514 / 515）** + **紧凑对象头（JEP 519）**，配合 `AppModule` / `MainWindow` 首屏懒加载与异步预热大幅压降冷启动与内存占用 (`AotCacheManager`)
- [x] ✅ **[已完成]** 全平台 100% 自包含打包矩阵：`jlink` 11 模块极致运行时裁剪 + Leyden AOT 预训练 + macOS DMG/PKG 公证、Windows EXE/MSIX 与 Linux DEB/RPM/Flatpak，彻底消除本机 JDK 依赖 (`packing/`)
- [x] ✅ **[已完成]** 基于 GitHub Releases 的应用内流式下载、SHA-256 完整性校验、Fat JAR 热替换重启及 Leyden AOT 缓存自动失效与后台静默重建闭环 (`AutoUpdateService` / `AotCacheManager`)
- [x] ✅ **[已完成]** macOS / Ubuntu / Windows 三端 Temurin JDK 25 GitHub Actions 自动化测试矩阵与 `ArchitectureComplianceTest` 静态架构门禁 (`727` 用例全绿护航)
- [ ] 🚧 **[规划中]** 面向未来独立无头 CLI / Headless MCP Daemon 子模块的 GraalVM Native Image AOT 探索，以及下一跳 JDK 29 LTS Project Leyden AOT 机器码编译跟进（桌面主程序坚持 HotSpot JDK 25+ Leyden AOT 路线以兼顾 Swing/macOS 原生渲染与 Fat JAR 轻量热更新）

---

<div align="center">

**BoviniShell** · 让运维、可观测性、版本控制与 AI 协同回归极致、优雅与纯粹

*Copyright © 2026 BoviniShell Architecture Committee. All Rights Reserved.*

</div>
