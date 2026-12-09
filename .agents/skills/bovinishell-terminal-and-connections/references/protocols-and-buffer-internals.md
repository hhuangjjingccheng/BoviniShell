# 多协议连接细节、SSH 隧道/保活机制与堆外缓冲内部规范

本文档补充 `SKILL.md`，提供连接层各协议实现细节、SSH 跳板与隧道生命周期、串口/VNC/录像契约以及 `MmapScrollbackBuffer` 二进制布局。

---

## 1. 连接协议与终端附件对照表

| 协议 / 模块 | 核心实现类 | 底层驱动 | 关键工程设计点 |
| :--- | :--- | :--- | :--- |
| **SSH 终端** | `SshConnectionProvider` → `SshConnection` → `SshTtyConnector` | Apache MINA SSHD `2.20.1` + BouncyCastle `1.87` | 原型 `SshService` + 全局共享 `SshClientManager`；支持多级 `ProxyJump` 链式会话与 `-L`/`-R`/`-D` 端口转发（`PortForwardDialog`） |
| **SFTP 文件与在线编辑** | `SftpServiceImpl`, `SftpBrowserWidget`, `SftpFileEditorPanel` | `sshd-sftp` | 双栏对照（左 `LocalFileBrowserWidget` / 右 `SftpBrowserWidget`）、拼音/模糊过滤、权限弹窗、`TransferManager` 队列、Gutter Diff 在线保存 |
| **本地 Shell** | `LocalConnectionProvider` → `LocalProcessConnection` → `PtyProcessTtyConnector` | JetBrains `pty4j:0.13.13` | 自动注入 `TERM=xterm-256color` 与 UTF-8 Locale，窗口缩放实时同步 PTY `WinSize` |
| **容器直连 (Docker / K8s)** | `ContainerDiscoveryService` + `ContainerConnectionProvider` | `pty4j` 包装 `docker exec -it` / `kubectl exec -it` | 自动探测运行中容器与 Pod，默认交互 Shell `/bin/sh`（可切换 `/bin/bash`） |
| **硬件串口 Console** | `SerialConnectionProvider` → `SerialConnection` → `SerialTtyConnector` | `JSerialCommBackend` (`jSerialComm:2.11.0`) | macOS 自动将 `/dev/tty.*` 归一化为 `/dev/cu.*`；Unix 预检 `/dev/` 读写权限精准区分 `SecurityException` 与设备忙；顶部挂载 30px `SerialControlStripPanel`（实时切换波特率、DTR/RTS、250ms Break、CTS/DSR/DCD/RI 指示灯与 HEX 监视器） |
| **VNC / RDP 远程桌面** | `SshTunnelEndpointResolver`, `RfbVncClient`, `RemoteDesktopPanel`, `NativeRdpSessionLauncher` | 纯 Java RFB 协议栈 / 系统 RDP 客户端 | 支持经由 SSH 本地端口转发隧道加密穿透内网图形桌面；VNC 聚焦时 `ShortcutManager` 自动放行键盘热键 |
| **全景会话录像** | `SessionCastRecorder`, `SessionCastPlayer`, `SessionReplayDialog` | Gson + Asciinema v2 (`.cast`) | 落盘于 `APP_DATA_DIR/recordings/*.cast`，顶栏更多菜单支持红点录制启停与时间轴倍速回放 |

---

## 2. `MmapScrollbackBuffer` 环形内存布局与回收时序

- **双环形结构（零 Old Gen 压力）**：
  1. `MappedByteBuffer dataRing`：映射文件容量 `Math.clamp(capacityMb, 1, 256) * 1MB`（UI 设置范围 `4~128MB`，默认 `8MB`）；单测环境自动隔离至 `${java.io.tmpdir}/bovinishell-test-scrollback/*.mmap`。
  2. `ByteBuffer lineIndexRing`：`allocateDirect(maxLines * 12)`（默认 `200,000` 行 ≈ `2.4MB` 堆外内存），每条记录固定 12 字节：
     - `[0..7]` `long logicalOffset`（单调递增逻辑字节偏移）
     - `[8..11]` `int byteLength`（UTF-8 行字节长度，单行待刷上限 `16,384` 字符）
- **半行防撕裂驱逐**：当 `totalBytesWritten - oldestLogicalOffset > capacityBytes` 时，在 `ReentrantReadWriteLock.writeLock()` 内先推进 `headLineSeq` 驱逐被覆盖的整行，绝不暴露残缺 UTF-8 字节序列。
- **关闭与兜底清理三道防线**：
  1. 标签页关闭 → `MmapScrollbackBuffer.close()` → `DirectBufferCleaner.clean(dataRing)` + `clean(lineIndexRing)` → 关闭 `FileChannel` → `Files.deleteIfExists(backingFile)`；
  2. JVM 正常退出钩子 `bovini-mmap-scrollback-cleanup` 遍历 `ACTIVE_BUFFERS` 逐一 `close()`；
  3. 进程被 `kill -9` 后的下次冷启动 → `BoviniShellLauncher` 最早期调用 `MmapScrollbackBuffer.cleanupOrphanBackingFiles()` 清扫残留 `.mmap`。

---

## 3. 新增连接协议或终端特性的检查清单

1. **硬件/外部依赖解耦**：新底层传输必须抽象后端接口并提供纯内存/环回测试实现（参考 `SerialPortBackend` + `LoopbackSerialPortBackend`），确保 CI 无硬件可测。
2. **线程与锁合规**：所有连接建立、读写循环运行在虚拟线程或专用守护线程，内部锁统一用 `ReentrantLock` / `ReentrantReadWriteLock`，状态变更走 `TerminalStateMachine`。
3. **快捷键防冲突**：若新面板挂载在中心标签页（`TerminalTab`），须在 `ShortcutManager` 明确其属于 `inInteractiveSession`、`inFileEditorTab` 还是 `inRemoteDesktop`，确保 POSIX 控制符与 `Esc`/`⌘F` 路由无误。
