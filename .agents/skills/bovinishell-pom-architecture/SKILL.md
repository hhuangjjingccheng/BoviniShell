---
name: bovinishell-pom-architecture
description: >-
  Complete Maven POM dependency governance, build/shade packaging pipeline, Guice DI wiring, and
  package-to-dependency project structure blueprint for BoviniShell (Java 21 + Swing/FlatLaf + JediTerm/Pty4J + Apache MINA SSHD).
  Use this skill whenever adding, upgrading, excluding, or auditing Maven dependencies in pom.xml,
  onboarding to the BoviniShell codebase, locating where a library/module lives, adding new packages/services/tests,
  configuring Fat JAR shading or jpackage releases, or reviewing architectural boundaries (POM依赖、项目结构、包分层、构建打包).
---

# BoviniShell POM 依赖与项目结构架构指南

BoviniShell 是一个基于 **OpenJDK 21 (LTS)** + **Maven Wrapper (`./mvnw`)** 构建的单模块跨平台桌面端 SSH / SFTP / 终端 / 运维工作台（`com.jgl:BoviniShell:1.0.0`，主类 `com.jgl.bovinishell.BoviniShellLauncher`）。

本 Skill 作为 **Maven `pom.xml` 依赖治理、构建打包链、Guice IoC 装配与源码目录分层映射** 的唯一真相源。需要查询细粒度依赖清单、传递性构件/原生动态库或全量包目录时，按需阅读：
- [POM 依赖全量目录、传递性构件与原生库映射](./references/pom-dependency-catalog.md)
- [源码包结构、资源目录、测试与跨平台打包全量映射](./references/package-structure-map.md)

---

## 1. Maven 坐标、运行时基准与仓库策略

| 项目维度 | 配置基准 | 说明 |
| :--- | :--- | :--- |
| Maven 坐标 | `com.jgl:BoviniShell:1.0.0` | 单模块 `jar` 工程，打包产出标准 JAR + `fat` classifier Shaded JAR |
| 语言与编译目标 | Java `21` (`source=21`, `target=21`) | 编码 `UTF-8`；强制使用 Virtual Threads、`record`、`Math.clamp` 等 Java 21 特性 |
| 构建工具链 | `./mvnw` (Maven `3.8.5` / Wrapper `3.3.2`) | 本地与 CI 统一走 `./mvnw`，禁止依赖宿主机全局 Maven 版本 |
| 第三方仓库 | `intellij-dependencies` | `https://packages.jetbrains.team/maven/p/ij/intellij-dependencies`（供 `jediterm` / `pty4j` 解析） |
| 镜像 Profile | `aliyun-local-mirror` (`!env.CI`) | 非 CI 环境自动启用阿里云 Maven 镜像；GitHub Actions (`CI=true`) 直连 Maven Central |

---

## 2. POM 依赖治理与分层映射总览

所有依赖版本统一收口在 `pom.xml` 的 `<properties>` 与 `<dependencyManagement>` 中，`<dependencies>` 段落**严禁写死版本号**。

| 架构层 | Maven 构件（当前锁定版本） | 项目落点（核心包 / 隔离门面） | 架构职责与治理约束 |
| :--- | :--- | :--- | :--- |
| **终端仿真引擎** | `org.jetbrains.jediterm:jediterm-core/ui` (`3.73`) | `connection`, `connection.impl`, `ssh`, `mcp.core`, `ui` | VT100/xterm 终端渲染与行缓冲；读取 `TerminalTextBuffer` 必须 `lock()/unlock()` |
| **原生伪终端** | `org.jetbrains.pty4j:pty4j` (`0.13.13`) | `connection.impl`, `ui.SwingTerminalPanel` | macOS/Linux `/dev/ptmx` 与 Windows ConPTY/WinPTY 驱动（含跨平台原生库） |
| **桌面 UI 与矢量** | `com.formdev:flatlaf` + `flatlaf-extras` (`3.7.1`) | `ui/**`, `utils`（58 个文件） | FlatLaf 主题、点号样式语法、`FlatSVGIcon`（传递引入 `jsvg` 与跨平台原生库） |
| **SSH / SFTP 协议** | `org.apache.sshd:sshd-common/core/sftp` (`2.20.1`) | `ssh`, `keymanager`, `remotedesktop`, `ui.dialog` | 全局复用单例 `SshClientManager`（2 个 NIO2 线程 + Java 21 虚拟线程 Resume）；`SshService` 必须非单例 |
| **密码学与国密** | `org.bouncycastle:bcprov-jdk18on` (`1.87`) | `crypto.NationalSmCrypto`, `keymanager.KeyManagerService` | 启动期注册 `BouncyCastleProvider` 支撑 Ed25519（消除 `CVE-2020-36843`）及 SM2/SM3/SM4 国密 |
| **依赖注入 (IoC)** | `com.google.inject:guice` (`7.0.0`) | `core.AppModule`, `core.AppContext` + 25 个业务包 | 构造器 `@Inject` + `Multibinder` 扩展点；**必须排除内置旧版 `guava`** |
| **安全仲裁依赖** | `com.google.guava:guava` (`33.8.0-jre`) | **业务源码零直接引用（仅安全仲裁）** | 覆盖 Guice 传递引入的旧版 Guava，消除 `CVE-2023-2976` 与 `CVE-2020-8908` |
| **JSON 持久化** | `com.google.code.gson:gson` (`2.10.1`) | `infrastructure.storage`, `repository.impl`, `mcp/**`, `sync/**`, `ai`, `playbook`, `recording`, `updater` | 原子写盘（`.tmp` + `ATOMIC_MOVE`）、MCP JSON-RPC 2.0、云同步快照、会话录像 |
| **日志门面与引擎** | `ch.qos.logback:logback-classic` (`1.6.6`) | 全项目（134 个文件）+ `config.LogDirPropertyDefiner` + `logback.xml` | SLF4J 2.x 绑定；运行日志动态重定向至用户数据目录，严禁 `printStackTrace` / `System.out` |
| **macOS 原生桥接** | `net.java.dev.jna:jna` (`5.14.0`) | **单一隔离门面**：`utils.MacWindowUtils` | AppKit / Objective-C Runtime 桥接（红绿灯居中、毛玻璃、全屏）；GCD 回调须强引用防 SIGSEGV |
| **硬件串口驱动** | `com.fazecast:jSerialComm` (`2.11.0`) | **单一隔离后端**：`serial.JSerialCommBackend` | 抽象在 `SerialPortBackend` 后，单测用 `LoopbackSerialPortBackend` 脱离物理串口 |
| **中文拼音检索** | `com.belerweb:pinyin4j` (`2.5.1`) | **单一隔离工具**：`utils.PinyinUtils` | 会话树/命令/文件模糊检索的汉字转拼音支持 |
| **单元测试框架** | `org.junit.jupiter:junit-jupiter-api/engine` (`5.12.1`, `test`) | `src/test/java/**`（129 个测试类） | 配合 `testsupport.CiTestLifecycleGuardExtension` SPI 自动排空后台 IO |
| **零外部 HTTP 依赖** | **JDK 21 内置 API**（`java.net.http` / `com.sun.net.httpserver`） | `ai`, `mcp.client`, `mcp.server`, `rag.embedding`, `sync.provider.impl`, `updater` | **禁止引入 OkHttp / Apache HttpClient / Jetty / Netty**：所有 HTTP 客户端与嵌入式 MCP Server 均直连 JDK 21 原生实现 |

---

## 3. 项目目录与包结构总览

```text
BoviniShell/
├── pom.xml                                  # Maven 唯一配置：依赖版本仲裁、Shade Fat JAR、Surefire 测试
├── mvnw / mvnw.cmd / .mvn/                  # Maven Wrapper 3.8.5
├── .agents/skills/                          # Antigravity 项目级 Skills（UI、macOS 红绿灯、POM 架构）
├── skills/SKILL-zh.md                       # 最高级架构与编码规范基准（可同步 .cursorrules）
├── .github/workflows/                       # CI (ci.yml: 3 OS 矩阵单测) 与 Release (build-release.yml)
├── packing/                                 # macOS(.dmg/.app)、Windows(.exe/MSIX/Inno)、Linux(.deb/.rpm) 打包脚本
├── sh/                                      # generate_i18n_keys.sh（强类型 i18n 键生成）等工程脚本
├── src/main/java/com/jgl/bovinishell/       # 69 个包 / 368 个主源码文件
│   ├── BoviniShellLauncher.java             # 启动入口：GPU管线 -> AppContext -> 清理mmap -> 壁纸预热 -> i18n -> BouncyCastle -> Swing
│   ├── core/ (+event/monitor/progress/transfer) # Guice AppModule/AppContext、虚拟线程池、弱引用 EventBus、监控与传输队列
│   ├── config/                              # AppConfig/AppConstants/I18nKeys/LogDirPropertyDefiner 等配置模型
│   ├── infrastructure/storage/              # JsonFileDataStorageService（Gson + 原子替换写盘）
│   ├── repository/ & repository/impl/       # 9 组仓储接口 + Json*Repository 实现
│   ├── model/ (+domain/domain.tree)         # 会话树节点、通知、区域类型、领域校验模型
│   ├── service/ & service/impl/             # 会话层级服务、配置导入导出（含 Zip Slip 校验）
│   ├── connection/ & connection/impl/       # 统一连接抽象 + SSH / Local(Pty4J) / Container(Docker/K8s) / Serial 4 大 Provider
│   ├── ssh/                                 # Apache MINA SSHD 全局管理器、SshService、SFTP 服务、TOFU 主机公钥校验
│   ├── serial/                              # 串口领域模型 + JSerialCommBackend / LoopbackSerialPortBackend + HEX Tap
│   ├── container/                           # Docker / Kubernetes 容器发现服务
│   ├── remotedesktop/ (+rdp/+vnc)           # SSH 隧道解析 + 纯 Java RFB/VNC 客户端 + 原生 RDP 启动器
│   ├── terminal/buffer/                     # MmapScrollbackBuffer（内存映射超大回滚缓冲）与 DirectBuffer 清理
│   ├── pipeline/ (+filter/+impl)            # 命令责任链（变量插值 -> 高危拦截 -> 历史审计）
│   ├── playbook/                            # 多主机自动化运维剧本仓储与并发执行引擎
│   ├── recording/                           # asciinema 风格会话录像录制与回放（Gson）
│   ├── ai/                                  # 终端错误拦截器 + 三擎 AI 诊断服务（JDK HttpClient）
│   ├── rag/ (+embedding/+index/+ingest/+model) # 本地混合 RAG 引擎（BM25 倒排 + Mmap 量化向量 + Markdown Runbook）
│   ├── mcp/ (+client/+core/+logging/+prompts/+protocol/+resources/+security/+server/+tools)
│   │                                        # 嵌入式 MCP HTTP Server、12 个内置工具、风险分级审批安全网关与按天审计
│   ├── sync/ (+crypto/+git/+impl/+model/+provider/+snapshot)
│   │                                        # 端到端加密云同步（Gist / Git API / Native Git / WebDAV / LocalFolder）
│   ├── crypto/ & keymanager/                # BouncyCastle 国密 SM2/SM3/SM4、Ed25519 密钥管理、PKCS#11 硬件密钥
│   ├── updater/                             # GitHub Release 检查与 Fat JAR 方案 B 校验热更新
│   ├── exception/                           # 分级异常体系与全局未捕获异常处理器
│   ├── ui/ (+components/+dialog/+dialog.settings/+editor/+rag/+remotedesktop/+render/+serial/+sync/+syntax/+terminal/+transfer)
│   │                                        # Swing + FlatLaf 主窗体、11 个停靠工具窗口、代码编辑器、语法高亮与 GPU 管线
│   └── utils/                               # MacWindowUtils(JNA)、PinyinUtils(Pinyin4j)、ThemeUtils、IconUtils、PasswordCrypto 等
├── src/main/resources/                      # logback.xml、messages*.properties、icon/*.svg、json/ 默认模板、THIRD_PARTY_LICENSES.txt
└── src/test/                                # 38 个测试包 / 129 个测试类 + JUnit 5 SPI 自动扩展
```

---

## 4. Guice DI 装配与自动化架构红线

核心装配全部集中在 `core.AppModule`：
1. **默认 Eager Singleton**：仓储、服务、EventBus、ConnectionManager、RAG、MCP 核心与 CloudSync 均为 `asEagerSingleton()`。
2. **原型作用域红线**：`bind(SshService.class)` **严禁声明单例**（持有单会话连接状态，多终端共享会导致串线）。
3. **4 大 `Multibinder` 策略扩展点**：
   - `ConnectionProvider`：`Ssh` / `Local` / `Container` / `Serial`
   - `CommandFilter`：`VariableInterpolation` → `DangerousCommand` → `HistoryAudit`
   - `McpToolHandler`（12 个工具）、`McpResourceProvider`（1 个）、`McpPromptProvider`（2 个）
   - `CloudSyncProvider`：`Gist` / `GitRepoContents` / `GitNative` / `WebDav` / `LocalFolder`
4. **CI 强制守卫 (`architecture.ArchitectureComplianceTest`)**：
   - 校验 `SshService` 非单例；
   - 禁止已退役的 7 个静态门面类（`AppConfigManager`/`SessionManager` 等）与分裂的 `util` 包回潮；
   - 主源码严禁 `.printStackTrace()`、`System.out.print`、`// TODO`、`// FIXME`；
   - `ui/**` 订阅 `EventBusManager` 必须使用 `subscribeWeak(...)`。

---

## 5. Maven 构建、Shade Fat JAR 与发布契约

1. **Shaded Fat JAR (`maven-shade-plugin:3.5.2`)**：
   - 产出 `target/BoviniShell-${project.version}-fat.jar`（`shadedClassifierName=fat`，`createDependencyReducedPom=false`）。
   - `ManifestResourceTransformer` 写入 `Main-Class: com.jgl.bovinishell.BoviniShellLauncher` 及 `Implementation-Title/Version`（供自动更新比对版本号）。
   - **`ServicesResourceTransformer` 不可删除**：合并 Apache MINA SSHD（`FileSystemProvider`/`SubsystemFactory`）、BouncyCastle（`java.security.Provider`）与 SLF4J/Logback（`SLF4JServiceProvider`/`LogFactory`）的 6 份 SPI 声明，否则运行时会丢失 SFTP/Ed25519 或日志实现。
   - 过滤器排除 `META-INF/*.SF|*.DSA|*.RSA`（防 BouncyCastle 等签名 JAR 引发 `SecurityException`）、`module-info.class` 及冗余声明文件。
2. **测试执行器 (`maven-surefire-plugin:3.2.5`)**：
   - 开启 `junit.jupiter.extensions.autodetection.enabled=true`，自动加载 `src/test/resources/META-INF/services/org.junit.jupiter.api.extension.Extension` 注册的 `CiTestLifecycleGuardExtension`，在 `@TempDir` 回收前排空所有异步写盘与 Git 子进程。
3. **跨平台 `jpackage` 与热更新契约 (`.github/workflows/build-release.yml`)**：
   - 打包前统一重命名为固定文件名 `BoviniShell-fat.jar` 传入 `jpackage`，确保客户端热更新只需校验 SHA-256 并覆盖该固定 JAR 即可无缝升级。

---

## 6. 变更 POM 依赖与验证清单

新增或升级 `pom.xml` 依赖时必须依次完成：
1. 在 `<properties>` 定义版本变量，在 `<dependencyManagement>` 声明坐标与必要的 `<exclusions>`，在 `<dependencies>` 仅写 `groupId` + `artifactId`。
2. **第三方库隔离原则**：硬件/OS/小众工具类库必须封装在单一适配类后（参考 `MacWindowUtils`、`JSerialCommBackend`、`PinyinUtils`），禁止将第三方类型渗透到领域模型或 UI 层。
3. 核对是否引入新 SPI（确认 `ServicesResourceTransformer` 合并正常）、新签名文件或新原生动态库，并同步更新 `src/main/resources/THIRD_PARTY_LICENSES.txt`。
4. 若修改了 `messages.properties`，运行 `sh sh/generate_i18n_keys.sh` 同步 `I18nKeys.java`。
5. 执行验证命令：
   ```bash
   # 运行架构门禁与全量无头单元测试（与 GitHub Actions ci.yml 保持一致）
   ./mvnw test -B -Dbovinishell.test.mode=true -Djava.awt.headless=true

   # 仅运行架构合规门禁测试
   ./mvnw test -Dtest=ArchitectureComplianceTest

   # 打包并验证 Shaded Fat JAR
   ./mvnw clean package -DskipTests -B
   ```
