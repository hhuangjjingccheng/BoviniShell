# BoviniShell POM 依赖全量目录、传递性构件与原生库映射

本文档补充 `SKILL.md`，提供 `pom.xml` 中全部直接依赖、传递性构件、Shaded Fat JAR 内合并的 SPI 清单、跨平台原生动态库分布以及各依赖在业务源码中的精确入口。

---

## 1. 直接依赖与版本仲裁全表

所有版本均由 `pom.xml` 的 `<properties>` + `<dependencyManagement>` 统一管理：

| # | 属性名 | GroupId : ArtifactId | 版本 | Scope | License | 核心作用与安全/架构备注 |
| :-: | :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | `jediterm.version` | `org.jetbrains.jediterm:jediterm-core` | `3.73` | compile | Apache 2.0 | 终端 VT100/ANSI 解析器、屏幕行缓冲 (`TerminalTextBuffer`)、`TtyConnector` 抽象 |
| 2 | `jediterm.version` | `org.jetbrains.jediterm:jediterm-ui` | `3.73` | compile | Apache 2.0 | Swing 终端画布 (`JediTermWidget`)、光标、选区、超链接与键盘事件映射 |
| 3 | `pty4j.version` | `org.jetbrains.pty4j:pty4j` | `0.13.13` | compile | EPL / Apache 2.0 | 跨平台伪终端（macOS/Linux `/dev/ptmx`、Windows ConPTY/WinPTY），支撑本地 Shell 与容器 `exec` |
| 4 | `flatlaf.version` | `com.formdev:flatlaf` | `3.7.1` | compile | Apache 2.0 | 现代 Swing Look & Feel（Dark/Light 主题、圆角、无焦点环、macOS/Windows 原生窗口装饰） |
| 5 | `flatlaf.version` | `com.formdev:flatlaf-extras` | `3.7.1` | compile | Apache 2.0 | `FlatSVGIcon` 矢量图标加载器（传递依赖 `com.github.weisj:jsvg`） |
| 6 | `sshd.version` | `org.apache.sshd:sshd-common` | `2.20.1` | compile | Apache 2.0 | SSH 通用协议模型、密钥对/PEM 解析、NIO2 基础接口 |
| 7 | `sshd.version` | `org.apache.sshd:sshd-core` | `2.20.1` | compile | Apache 2.0 | `SshClient`、Shell/Exec 通道、端口转发隧道、主机密钥校验 (`ServerKeyVerifier`) |
| 8 | `sshd.version` | `org.apache.sshd:sshd-sftp` | `2.20.1` | compile | Apache 2.0 | SFTP 客户端、目录浏览、文件读写传输与 `SftpFileSystemProvider` |
| 9 | `bouncycastle.version` | `org.bouncycastle:bcprov-jdk18on` | `1.87` | compile | Bouncy Castle (MIT-style) | 为 Apache SSHD 提供工业级 Ed25519 (EdDSA) 支持（消除 `CVE-2020-36843`），并支撑国密 SM2/SM3/SM4 |
| 10 | `gson.version` | `com.google.code.gson:gson` | `2.10.1` | compile | Apache 2.0 | 本地 JSON 仓储序列化、MCP JSON-RPC 2.0、AI/RAG/Updater HTTP Payload、云同步快照、录像格式 |
| 11 | `logback.version` | `ch.qos.logback:logback-classic` | `1.6.6` | compile | EPL 1.0 / LGPL 2.1 | SLF4J 2.x 实现，配合 `src/main/resources/logback.xml` 实现按天+10MB 滚动落盘（最大保留 30 天 / 1GB） |
| 12 | `guice.version` | `com.google.inject:guice` | `7.0.0` | compile | Apache 2.0 | 轻量级 IoC 依赖注入容器（`@Inject`、`@Singleton`、`Multibinder`）；**显式排除内置 `com.google.guava:guava`** |
| 13 | `guava.version` | `com.google.guava:guava` | `33.8.0-jre` | compile | Apache 2.0 | **纯安全版本仲裁**：替代 Guice 7.0.0 传递引入的旧版 Guava (`31.0.1-jre`)，修复 `CVE-2023-2976` 与 `CVE-2020-8908`；主源码不直接 `import` |
| 14 | `jna.version` | `net.java.dev.jna:jna` | `5.14.0` | compile | Apache 2.0 / LGPL | 仅由 `MacWindowUtils` 调用，桥接 macOS AppKit / Objective-C Runtime / `libdispatch` |
| 15 | `jserialcomm.version` | `com.fazecast:jSerialComm` | `2.11.0` | compile | Apache 2.0 | 仅由 `JSerialCommBackend` 调用，驱动物理串口（波特率、数据位、停止位、校验位、DTR/RTS、BREAK、热插拔事件） |
| 16 | `pinyin4j.version` | `com.belerweb:pinyin4j` | `2.5.1` | compile | GPL / LGPL | 仅由 `PinyinUtils` 调用，提供汉字全拼与首字母拼音检索 |
| 17 | `junit.version` | `org.junit.jupiter:junit-jupiter-api` | `5.12.1` | test | EPL 2.0 | JUnit 5 注解、断言与 Extension API |
| 18 | `junit.version` | `org.junit.jupiter:junit-jupiter-engine` | `5.12.1` | test | EPL 2.0 | JUnit 5 测试执行引擎（由 `maven-surefire-plugin:3.2.5` 驱动） |

> **零外部网络框架策略**：项目刻意不引入 OkHttp、Apache HttpClient、Jetty、Netty、Spring 等重型依赖。所有 HTTP 客户端（AI 诊断、MCP Client、RAG HTTP Embedding、GitHub Gist/Contents/WebDAV 云同步、自动更新检查）均使用 **JDK 21 `java.net.http.HttpClient`**；嵌入式 MCP 服务端使用 **JDK 内置 `com.sun.net.httpserver.HttpServer`**；VNC 客户端采用纯 Java 实现的 RFB 协议栈 (`remotedesktop.vnc`)。

---

## 2. 关键传递性依赖拓扑

通过分析打包后的 `target/BoviniShell-1.0.0-fat.jar`（约 28.6 MB），主要传递性构件如下：

- **`jediterm-core/ui` + `pty4j`** → `kotlin-stdlib`（`kotlin/**`）、`org.jetbrains:annotations`
- **`flatlaf-extras`** → `com.github.weisj:jsvg`（纯 Java SVG 渲染引擎，驱动 `FlatSVGIcon`）
- **`guice:7.0.0`** → `jakarta.inject:jakarta.inject-api:2.0.1`、`org.aopalliance`（`guava` 已排除并提升至 `33.8.0-jre`）
- **`guava:33.8.0-jre`** → `failureaccess:1.0.3`、`listenablefuture:9999.0-empty-to-avoid-conflict-with-guava`、`error_prone_annotations:2.52.0`、`j2objc-annotations:3.1`、`org.jspecify`
- **`sshd-common/core/sftp:2.20.1`** → `org.slf4j:jcl-over-slf4j:1.7.36`、`org.slf4j:slf4j-api:2.0.9`
- **`logback-classic:1.6.6`** → `ch.qos.logback:logback-core:1.6.6`、`org.slf4j:slf4j-api:2.0.9`
- **`pinyin4j:2.5.1`** → `com.hp.hpl.sparta`（内置轻量 XML 解析器）

---

## 3. Shaded Fat JAR 合并 SPI 与内置原生动态库

### 3.1 `ServicesResourceTransformer` 合并的 6 份 SPI

`maven-shade-plugin` 必须启用 `ServicesResourceTransformer`，合并以下 `META-INF/services/*`：

| SPI 接口文件 | 合并后的服务实现类 | 依赖来源 |
| :--- | :--- | :--- |
| `META-INF/services/java.security.Provider` | `BouncyCastleProvider`, `BouncyCastlePQCProvider` | `bcprov-jdk18on` |
| `META-INF/services/java.nio.file.spi.FileSystemProvider` | `RootedFileSystemProvider`, `SftpFileSystemProviderFacade` | `sshd-common` / `sshd-sftp` |
| `META-INF/services/org.apache.sshd.server.subsystem.SubsystemFactory` | `SftpSubsystemFactory` | `sshd-sftp` |
| `META-INF/services/org.slf4j.spi.SLF4JServiceProvider` | `LogbackServiceProvider` | `logback-classic` |
| `META-INF/services/org.apache.commons.logging.LogFactory` | `SLF4JLogFactory` | `jcl-over-slf4j` |
| `META-INF/services/jakarta.servlet.ServletContainerInitializer` | `LogbackServletContainerInitializer` | `logback-classic` |

### 3.2 内置的 4 组跨平台原生动态库（共 76 个二进制文件）

| 依赖库 | Fat JAR 内路径前缀 | 涵盖平台与核心动态库 |
| :--- | :--- | :--- |
| **FlatLaf** | `com/formdev/flatlaf/natives/` | macOS (`arm64`/`x86_64` `.dylib`), Windows (`x86`/`x86_64`/`arm64` `.dll`), Linux (`x86_64`/`arm64` `.so`) |
| **Pty4J** | `resources/com/pty4j/` | macOS (`libpty.dylib`), Linux (`libpty.so`), Windows (`conpty.dll`, `winpty.dll`, `win-helper.dll`) |
| **JNA** | `com/sun/jna/` | macOS (`libjnidispatch.jnilib`), Linux (`libjnidispatch.so`), Windows (`jnidispatch.dll`) |
| **jSerialComm** | `OSX/`, `Linux/`, `Windows/`, `FreeBSD/`, `OpenBSD/`, `Solaris/`, `Android/` | `libjSerialComm.jnilib` / `libjSerialComm.so` / `jSerialComm.dll` |

---

## 4. 依赖 → 主源码精确接入点清单

| 依赖库 | 直接引用文件数 | 精确接入类 / 包 |
| :--- | :---: | :--- |
| **JediTerm** | 11 | `connection.TerminalConnection`、`connection.impl.{LocalProcessConnection, PtyProcessTtyConnector, SerialConnection, SerialTtyConnector, SshConnection}`、`ssh.SshTtyConnector`、`mcp.core.McpSessionBridge`、`ui.{ShortcutManager, SwingTerminalPanel, TerminalAreaController}` |
| **Pty4J** | 5 | `connection.impl.{ContainerConnectionProvider, LocalConnectionProvider, LocalProcessConnection, PtyProcessTtyConnector}`、`ui.SwingTerminalPanel` |
| **FlatLaf / Extras** | 58 | `ui/**` 各面板、对话框、组件、`utils.{ThemeUtils, IconUtils, ComboBoxUtils, MacWindowUtils}` |
| **Apache MINA SSHD** | 9 | `ssh.{SshClientManager, SshService, SshTtyConnector, SftpServiceImpl, SftpFileItem, BoviniServerKeyVerifier}`、`keymanager.KeyManagerService`、`remotedesktop.SshTunnelEndpointResolver`、`ui.dialog.PortForwardDialog` |
| **Bouncy Castle** | 2 | `crypto.NationalSmCrypto`（SM2/SM3/SM4）、`keymanager.KeyManagerService`（`ensureEdDSASupport()` 注册 `BouncyCastleProvider`，在 `BoviniShellLauncher.main()` 最早期执行） |
| **Guice** | 60 | `core.{AppModule, AppContext}` 及所有 `@Inject` / `@Singleton` 业务组件（覆盖 25 个包） |
| **Gson** | 53 | `infrastructure.storage.JsonFileDataStorageService`、`repository.impl.*`、`mcp/**`、`sync/**`、`ai.AiDiagnosticService`、`playbook.*`、`recording.*`、`rag.embedding.HttpApiEmbeddingProvider`、`updater.AutoUpdateService` |
| **Logback / SLF4J** | 134 | 全项目日志门面；`config.LogDirPropertyDefiner` 负责 `logback.xml` 动态日志目录注入 |
| **JNA** | 1 | `utils.MacWindowUtils`（严禁在其他类中直接调用 JNA） |
| **jSerialComm** | 1 | `serial.JSerialCommBackend`（通过 `SerialPortBackend` 接口解耦） |
| **Pinyin4j** | 1 | `utils.PinyinUtils` |
| **JDK HTTP** | 8 | `ai.AiDiagnosticService`、`mcp.client.McpClientConnection`、`mcp.server.EmbeddedMcpHttpServer`、`rag.embedding.HttpApiEmbeddingProvider`、`sync.provider.impl.{GistCloudSyncProvider, GitRepoContentsSyncProvider, WebDavCloudSyncProvider}`、`updater.AutoUpdateService` |
