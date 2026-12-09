---
name: bovinishell-terminal-and-connections
description: >-
  Complete terminal engine, multi-protocol connection SPI (SSH, Local Pty4J, Docker/K8s Container, Serial jSerialComm,
  VNC/RDP over SSH tunnel), Apache MINA SSHD Virtual-Thread NIO2 architecture, TOFU BoviniServerKeyVerifier, SFTP dual-pane
  & online file editor Gutter Diff, Asciinema .cast recording, and off-heap MmapScrollbackBuffer + DirectBufferCleaner
  specification for BoviniShell.
  Use this skill whenever modifying, debugging, or extending terminal rendering, JediTerm TtyConnector/buffer locking,
  SSH keepalive/idle-timeout/ProxyJump/port-forwarding/host-key verification, Pty4J local or container sessions, serial
  console pacing/DTR/RTS/HEX tap, SFTP transfers/editor, or off-heap mmap scrollback (终端引擎、SSH连接、SFTP、串口、容器、跳板机、端口转发、Mmap回滚、known_hosts).
---

# BoviniShell 终端内核、多协议连接栈与堆外缓冲规范

BoviniShell 的核心终端与远程接入层由 **统一连接策略 SPI (`connection/**`) + Apache MINA SSHD 虚拟线程引擎 (`ssh/**`) + JediTerm / Pty4J / jSerialComm 终端驱动 + 零堆滞留 `MmapScrollbackBuffer` (`terminal/buffer/**`)** 构成。

查阅各协议优先级、SSH 心跳与空闲超时状态表、TOFU 策略矩阵、串口/VNC/录像细节及堆外内存环形结构，按需阅读：
- [多协议连接细节、SSH 隧道/保活机制与堆外缓冲内部规范](./references/protocols-and-buffer-internals.md)

---

## 1. 统一连接策略 SPI 与五态生命周期

1. **策略分发 (`connection.ConnectionManager`)**：
   - 通过 Guice `Multibinder<ConnectionProvider>` 注入并按 `getPriority()` 降序匹配 `SessionConfig`：
     - `SerialConnectionProvider` (`60`)：嵌入式 UART / 交换机 Console（`JSerialCommBackend` 与单测 `LoopbackSerialPortBackend` 解耦，支持行间防溢出延时 `35ms`、DTR/RTS/Break 与 `SerialHexTapBuffer`）
     - `ContainerConnectionProvider` (`50`)：本地 Docker / Kubernetes Pod `exec`（基于 `ContainerDiscoveryService` + **Pty4J**）
     - `SshConnectionProvider` (`0`)：远程 SSH 会话（含未显式填 `protocol` 但 `host` 非空的默认兼容）
     - `LocalConnectionProvider` (`-100`)：本机 Shell 终端（macOS/Linux `/dev/ptmx`，Windows ConPTY/WinPTY）
   - 图形远程桌面（`remotedesktop/**`）复用 `SshTunnelEndpointResolver` 自动建立跳板隧道，上层承载纯 Java RFB 协议栈 `RfbVncClient` 或系统原生 `NativeRdpSessionLauncher`。
2. **受控五态状态机 (`connection.TerminalStateMachine`)**：
   - 状态枚举：`DISCONNECTED`、`CONNECTING`、`CONNECTED`、`RECONNECTING`、`FAILED`。
   - 所有状态跃迁由 `ReentrantLock stateLock` 串行校验合法路径，跃迁成功后同步通知本地 `ConnectionStateListener` 并向 `EventBusManager` 广播 `ConnectionStateChangedEvent`。

---

## 2. Apache MINA SSHD 虚拟线程架构与安全契约

### 2.1 全局共享 `SshClientManager` vs 原型作用域 `SshService`
- **`SshClientManager`（全局唯一复用）**：
  - 收敛底层 NIO2 内核轮询线程数为 **`2`**（`DEFAULT_NIO_WORKERS = 2`，服务 kqueue/epoll/IOCP，避免 JNI Pinning）；
  - 注入定制 **`VirtualThreadNio2ServiceFactoryFactory`**，将所有通道读取恢复（Resume Tasks）卸载至 `AppExecutors.sshVirtualExecutor()` Java 21 虚拟线程，并复用 `AppExecutors.scheduler()` 消除独立守护线程开销。
- **`SshService`（严禁单例！）**：
  - 内部持有单会话 `ClientSession`、多级跳板机（`ProxyJump`）链、端口转发追踪器（`-L` 本地 / `-R` 远程 / `-D` 动态 SOCKS）及通道状态；在 `AppModule` 中**必须保持默认原型作用域 `bind(SshService.class)`**（由 `ArchitectureComplianceTest` 强制守护）。
  - 支持密码、PEM/Ed25519/ECDSA/RSA 私钥（`KeyManagerService.ensureEdDSASupport()` 启动期预先注册 `BouncyCastleProvider`）及 `pkcs11://` 硬件密钥（`Pkcs11HardwareKeyService`）。

### 2.2 心跳保活与客户端空闲断连的互斥设计
在 `SshClientManager.applyConnectionProperties` 中必须遵守以下互斥法则：
- **当 `idleTimeout <= 0`（默认不主动踢断空闲会话）**：开启双向全局请求心跳 `keepalive@openssh.com`（默认 `30s`，连续 `3` 次无响应判定断链），同时将 `IDLE_TIMEOUT` 置 `Duration.ZERO`。
- **当 `idleTimeout > 0`（用户启用客户端空闲自动断开）**：将 `IDLE_TIMEOUT` 设为目标分钟数，**并必须将全局双向 `HEARTBEAT_INTERVAL` 置为 `Duration.ZERO`**（否则服务端心跳回包会不断重置 SSHD 的 `idleStart` 计时器导致空闲超时永远不触发！此时改由会话级单向 `SSH_MSG_IGNORE` 维持 NAT 活性）。

### 2.3 TOFU 主机公钥校验 (`BoviniServerKeyVerifier`)
- 严禁写 `(session, addr, key) -> true` 无条件放行（除用户显式选择 `OFF` 策略外）。
- 基于 `~/.ssh/known_hosts` 实现首次连接自动信任记录（TOFU），支持 4 级策略：`PROMPT`（默认，指纹变更弹 `HostKeyMismatchDialog` 展示新旧算法与指纹防 MITM，授权后原地更新 `known_hosts`）、`AUTO_ACCEPT`、`STRICT`、`OFF`。
- **Headless / 单测保护**：在 `GraphicsEnvironment.isHeadless()` 或 `bovinishell.test.mode=true` 且未注入 `setTestPromptHandler` 时，遇到公钥冲突必须直接返回 `false` 安全阻断，严禁弹出模态框挂起 CI。

---

## 3. JediTerm 并发锁、堆外 `MmapScrollbackBuffer` 与 SFTP

1. **JediTerm 缓冲区锁铁律**：
   - 任何跨线程读取或扫描 `widget.getTerminalTextBuffer()`（如终端全文搜索、MCP `TerminalReadScreenTool`、AI 错误上下文提取）**必须在 `try-finally` 中严格配对 `buffer.lock()` 与 `buffer.unlock()`**。
2. **零堆滞留环形回滚 (`MmapScrollbackBuffer` + `DirectBufferCleaner`)**：
   - 终端历史正文通过 `MappedByteBuffer` 写入 `APP_DATA_DIR/scrollback-cache/*.mmap`（默认 `8MB`，可配 `4~128MB`），行索引采用 `ByteBuffer.allocateDirect`（每行 12B = 8B 偏移 + 4B 长度，上限 20 万行），流式剥离 ANSI 控制序列支持全文检索。
   - **确定性反映射红线**：关闭会话时**必须调用 `DirectBufferCleaner.clean(buffer)`**（优先 `Unsafe.invokeCleaner` `MethodHandle`，降级 `DirectBuffer.cleaner()`），再删除 `.mmap` 文件，杜绝 Windows 文件句柄占用报错与堆外内存泄漏；`BoviniShellLauncher` 启动期调用 `cleanupOrphanBackingFiles()` 清理异常崩溃残留。
3. **SFTP 双栏与在线编辑 (`SftpServiceImpl` / `SftpBrowserWidget` / `SftpFileEditorPanel`)**：
   - 所有远端目录列表、递归批删、拖拽上传下载（`TransferManager`）均在虚拟线程执行，禁止阻塞 EDT；在线编辑器支持语法高亮与基于 `GutterDiffComputer` 的行号栏实时变更标记（Gutter Diff）。

---

## 4. 验证命令

```bash
# 运行连接策略、SSH 保活/空闲超时/跳板隧道/TOFU 公钥、串口节流、Mmap 堆外回收、VNC 隧道与 SFTP 传输全套单测
./mvnw test -Dtest=ConnectionStrategyTest,ContainerConnectionProviderTest,PtyProcessConnectionTest,BoviniServerKeyVerifierTest,SshIdleTimeoutAndKeepAliveTest,ProxyJumpAndPortForwardTest,SerialConnectionAndPacingTest,MmapScrollbackBufferTest,DirectBufferCleanerTest,MmapScrollbackLifecycleAndSettingsTest,VncRfbAndRdpTunnelTest,TransferManagerTest,SftpDeleteLogicTest
```
