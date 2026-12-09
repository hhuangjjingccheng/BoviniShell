# BoviniShell 架构与编码规范 (技术栈与工程标准)

本文档是 **BoviniShell** 项目的最高级别架构与开发规范指南。面向全栈/桌面端研发工程师与架构师。
在参与 BoviniShell 项目的系统设计、功能迭代、缺陷修复和代码审查 (Code Review) 时，**必须严格遵守以下准则**。违反这些准则将无法通过代码评审与自动化质量门禁。

---

## 1. 核心技术栈与运行时基准 (Technology Stack Baseline)

BoviniShell 采用现代轻量级跨平台架构，严禁引入过时架构或未受控的第三方框架：

* **运行时与语言**：OpenJDK 21 (LTS) 及以上，全面拥抱 Java 21+ 现代语言特性（虚拟线程 Virtual Threads、Record、模式匹配 Switch、`Math.clamp`、模式解构等）。
* **UI 与渲染引擎**：Java Swing + FlatLaf 现代 Look and Feel（支持 macOS 水晶质感毛玻璃与暗黑主题），配合 FlatSVGIcon 实现 Retina 视网膜矢量渲染。
* **终端核心**：JetBrains JediTerm (Core & UI) + Pty4J（底层跨平台伪终端，支持 macOS/Linux `/dev/ptmx` 及 Windows ConPTY）。
* **网络与协议栈**：Apache MINA SSHD (2.20+) 核心与 SFTP 引擎，全量接入 Bouncy Castle (bcprov-jdk18on) 工业级国密与 Ed25519 密码套件。
* **依赖注入容器**：Google Guice 7.0+（严格依赖注入，杜绝隐式全局耦合）。
* **数据持久化与序列化**：Google Gson + 基于本地文件系统的轻量级原子化 JSON 存储引擎。
* **原生系统集成**：JNA (Java Native Access) + AppKit/Objective-C Runtime 动态桥接。

---

## 2. Java 编码风格与类导入规范

* **严禁全限定类名 (No FQN)**：绝对禁止在 Java 代码正文（方法签名、局部变量、new 构造器、强制类型转换）中直接书写类全限定名。
  * *反面示例*：`com.jgl.bovinishell.config.AppConfig config = ...;`
  * *正确示例*：在文件顶部 `import com.jgl.bovinishell.config.AppConfig;`，正文使用 `AppConfig config = ...;`。
  * *特例*：仅在同一个类中遇到两个同名类且无法别名隔离（如 `java.awt.List` 与 `java.util.List`）时，允许次要类使用全限定名。
* **静态成员与现代 API 优先**：
  * 范围截断必须使用 Java 21 原生 `Math.clamp(value, min, max)`，严禁书写嵌套冗长的 `Math.max(min, Math.min(max, value))`。
  * 字符串格式化与判空：优先使用 Java 17+ 原生 String 方法（`isBlank()`、`strip()`、`formatted()`、文本块 `"""`）。
  * 数据载体类优先声明为 `record`，天然保证不可变性与线程安全。
* **魔法值统一定义**：
  * 业务代码严禁散落硬编码的尺寸、超时时间、端口、重试次数等。
  * 系统级常量集中于 `AppConstants.java`，国际化多语言键统一集中于 `I18nKeys.java`。

---

## 3. 依赖注入与架构分层规范 (Guice DI & Inversion of Control)

* **构造器注入优先**：
  * 所有 Service、Repository、Controller 必须通过构造器注入依赖，并在构造器上标注 `@Inject`。
  * 核心无状态组件必须在类级别显式标注 `@Singleton`。
* **禁止新增静态上帝类门面 (Anti-Static Managers)**：
  * 严禁在业务逻辑中直接调用历史兼容门面（如 `AppConfigManager`、`SessionManager`、`HistoryManager`、`ProjectManager`）。
  * 必须直接依赖注入对应的接口（如 `ConfigRepository`、`SessionRepository`、`HistoryRepository`）。
* **动态边界获取 (AppContext 契约)**：
  * 仅在 Swing 顶层非托管组件（如动态弹出的菜单、全局静态工具函数、无法由 Guice 工厂构造的外部回调）中，允许使用 `AppContext.getService(Class)` 获取依赖，严禁在业务底层类中直接依赖 `AppContext`。

---

## 4. UI 架构与 FlatLaf 现代渲染规范

* **矢量化图标标准 (No Pure Text Icons)**：
  * **绝对禁止**在 UI 按钮或指示标签中使用纯文本字符（如 `"+"`、`"-"`、`"x"`、`"..."`）模拟图标。
  * 所有图标统一通过 `IconUtils` 或直接通过 `new FlatSVGIcon("icon/xxx.svg", width, height)` 加载，并借助 FlatLaf 的 SVG 渲染引擎实现多倍屏防锯齿。
* **FlatLaf 样式声明准则**：
  * 避免在 Java 代码中使用硬编码像素样式。通过 `button.putClientProperty(FlatClientProperties.STYLE, "...")` 控制样式。
  * **必须遵守点号语法**：FlatLaf 属性为 `@Styleable(dot = true)`，键名必须使用点号命名（例如 `default.background`），严禁使用驼峰命名（如 `defaultBackground` 会抛出 `UnknownStyleException`）。
* **语义化设计令牌 (Design Tokens)**：
  * 背景、卡片、边框、状态颜色必须通过 `ThemeUtils` 读取，或通过语义化令牌 `UIManager.getColor("Bovini.success")`、`"Bovini.danger"` 等获取。
  * 圆角弧度统一调用 `ThemeUtils.getCardArc()`。

---

## 5. Swing EDT 线程模型与并发规范

* **EDT 零阻塞原则 (Never Block the EDT)**：
  * Swing Event Dispatch Thread (EDT) 只负责 UI 渲染和即时事件派发。
  * **绝对禁止**在 EDT 上执行任何耗时任务，包括但不限于：远程 SSH/SFTP 网络调用、本地磁盘大文件/JSON 序列化读写、Git CLI 执行、加解密耗时运算。
  * 后台任务必须提交至 `AppExecutors` 管理的虚拟线程池（`AppExecutors.vtTransferExecutor()`、`AppExecutors.ioPool()`）执行；完成后的界面刷新必须使用 `SwingUtilities.invokeLater(() -> { ... })` 投递回 EDT。
* **虚拟线程载体防钉死 (Avoid Virtual Thread Carrier Pinning)**：
  * 在涉及异步 I/O 或高频并发调用的方法中，**严禁使用 `synchronized (obj)` 锁**（会导致虚拟线程固定在操作系统载体线程上，丧失吞吐优势）。
  * 必须使用 `java.util.concurrent.locks.ReentrantLock` 替代 `synchronized`。
* **JediTerm 终端缓冲区锁契约**：
  * 读取或遍历 JediTerm 终端行缓冲 (`widget.getTerminalTextBuffer()`) 时，必须在 `try-finally` 块中严格配对 `buffer.lock()` 与 `buffer.unlock()`，防止终端动态刷新时引发竞态或数据撕裂。

---

## 6. 事件总线与内存泄漏防护 (EventBus & Memory Governance)

* **弱引用订阅与显式解绑**：
  * 任何常驻型或跨组件通信必须通过 `EventBusManager` 调度。
  * 与窗口/标签页绑定的 UI 组件订阅事件时，**必须使用 `EventBusManager.subscribeWeak(owner, eventType, listener, threadMode)`**，将宿主组件作为弱引用 Owner，避免长生命周期 EventBus 强持有已关闭的窗口/面板，导致终端缓冲区与连接对象发生永久堆内存泄漏。
  * 对显式订阅，在面板的 `dispose()` 或 `removeNotify()` 时必须调用 `EventBusManager.unsubscribe()`。
* **原生 JNA 闭包防崩溃**：
  * 向 macOS 底层 `dispatch_async_f` 传递 JNA 回调时，严禁使用临时匿名 Lambda，必须由静态保活集合持有函数引用，直至回调在 AppKit 主线程执行完毕后在 `finally` 块中释放，彻底根除 SIGSEGV 原生内存崩溃。

---

## 7. 数据持久化与原子落盘规范 (Atomic Data Storage)

* **原子写盘机制 (Atomic File Replacement)**：
  * 业务数据（会话、配置、历史、密钥）保存到磁盘时，严禁直接对目标文件进行覆盖式 `FileOutputStream` 写入。
  * 必须统一采用 **`.tmp` 临时文件全量写盘 + `Files.move(..., StandardCopyOption.ATOMIC_MOVE)`** 原子替换策略，杜绝因进程被杀或系统掉电引发的 JSON 内容截断或损坏。
* **源码工作区隔离**：
  * 生产环境与常规测试环境严禁将运行时数据回写至开发目录 `src/main/resources/json/`，防止误提交敏感凭据与真实生产服务器配置。

---

## 8. 安全、密码学与命令防线规范 (Security & Zero Trust)

* **敏感凭据动态加密**：
  * 严禁在代码中硬编码任何静态 AES/SM4 密钥。
  * 会话密码、云同步主密码、私钥 Passphrase 必须采用动态派生根密钥，并支持结合用户 Master Password 进行 PBKDF2/Argon2id 动态密钥派生。
* **SSH 零信任主机公钥校验**：
  * 严禁无条件放行所有 SSH 主机公钥（严禁写 `(session, addr, key) -> true`）。
  * 必须校验本地 `~/.ssh/known_hosts`，遇到指纹变动时主动向用户提示 MITM 中间人攻击风险并确认。
* **Zip Slip 路径穿越防御**：
  * 解析 ZIP 压缩包或外部导入路径时，必须对条目路径进行规范化清洗，拦截包含 `..`、空字节或根路径跳转的非法路径，严禁将未受信的文件名直接传递至 `new File()` 汇聚点。
* **命令安全网关与高危过滤**：
  * 终端执行与 MCP 外部调用必须经过 `CommandRiskClassifier` 风险分级与 `DangerousCommandFilter` 高危正则拦截（覆盖进程替换 `<(...)`、管道命令、后台符号 `&` 等复合语法），防止高危命令绕过只读护栏。

---

## 9. 异常处理与全局容错体系

* **零生吞异常 (Zero Swallowed Exceptions)**：
  * **绝对禁止**空的 `catch (Exception e) {}` 块。任何可恢复的异常都必须至少输出带上下文的 debug 或 warn 日志。
* **禁止打印控制台堆栈**：
  * **绝对禁止**调用 `e.printStackTrace()` 或 `System.err.println()`。
  * 必须使用 SLF4J 参数化占位符打印：`log.error("执行操作失败: {}", contextParam, e);`。
* **业务异常包装**：
  * 底层不可恢复的异常必须使用定义好的 `ErrorCode` 包装为 `ProgramException` 或业务特定异常抛出，由顶层统一捕获并展示友好的本地化通知（Toast / NotificationPanel）。

---

## 10. 多语言国际化 (i18n) 规范

* **全量代码杜绝硬编码 UI 字符串**：
  * 弹窗标题、按钮文字、状态提示、错误描述严禁直接使用中文或英文字符串常量。
  * 所有展示文本必须沉淀在 `src/main/resources/messages.properties`（英文默认根包，配合 `I18nUtils` `NO_FALLBACK_CONTROL` 防中文系统劫持）与 `src/main/resources/messages_zh_CN.properties`（简体中文包）中，保持 1:1 键名严格对齐。
* **强类型常量访问**：
  * 新增或调整多语言词条后，运行 `sh/generate_i18n_keys.sh` 脚本重新生成 `I18nKeys.java`。
  * 界面统一通过 `I18nUtils.getString(I18nKeys.YOUR_KEY)` 获取国际化文本。

---

## 11. 单元测试与测试隔离规范

* **测试沙箱隔离**：
  * 涉及文件 I/O 的测试类必须使用 JUnit 5 `@TempDir` 隔离系统真实数据目录，严禁在运行单测时污染用户的 `~/.bovinishell`。
* **生命周期清理契约**：
  * 在 `@AfterEach` 中，必须先显式调用后台守护服务（如 `server.stop()`）与 `AppContext.shutdown()`，确保异步任务全部结束，防止并发异步 I/O 与 `@TempDir` 的目录删除发生竞争导致测试套件异常退出。
* **用后即焚 (Clean Workspace)**：
  * 测试执行过程生成的临时截屏、Mock 归档文件不得提交至版本库，并在测试生命周期内安全销毁。

---

## 12. 堆外内存与 Mmap 显式 Cleaner 规范 (Off-Heap & DirectBuffer Governance)

* **确定性反映射回收 (Deterministic Unmapping)**：
  * 在终端环形滚动历史记录与大文件查看中，凡使用 `MappedByteBuffer` 或 `ByteBuffer.allocateDirect` 的场景，在通道关闭或会话销毁时，**必须统一调用 `DirectBufferCleaner.clean(buffer)`**。
  * 严禁单纯依赖 JVM 虚引用（PhantomReference）的惰性垃圾回收，杜绝在 Windows 操作系统下因底层文件映射句柄未解除而引发的文件删除失败（`FileSystemException`），并彻底解决多会话频繁创建时的本地直接内存溢出。
* **多级自适应释放策略**：
  * 底层优先采用 OpenJDK 9+ 的 `sun.misc.Unsafe.invokeCleaner` 高性能方法句柄；
  * 次选传统 `DirectBuffer.cleaner().clean()` 反射链；若运行于严格受限沙箱中则优雅降级，严禁向业务调用方抛出致命异常。

---

## 13. 壁纸多级 LRU 缓存与 GPU 硬件加速管线 (Wallpaper Multi-Level LRU & GPU Pipeline)

* **双级 LRU 架构准则**：
  * **L1 共享源图加速缓存**：跨所有区域（终端、资源管理器、系统通知、SFTP）统一共享已解码并预转为与 Metal/D3D 兼容的 `TYPE_INT_ARGB_PRE` 显存纹理，杜绝同一张壁纸在多个面板中重复执行 2K/4K 耗时磁盘解码。
  * **L2 离屏渲染帧 LRU 缓存**：按尺寸（`pixelW`/`pixelH`）、圆角弧度、暗黑模式、透明度及基底底色复合键进行 LRU 缓存（容量上限为 16 帧）。高频重绘与轻微局部刷新直接从 L2 缓存输出，杜绝每帧重复分配 20MB+ 临时图像引发的 GC 掉帧与 CPU 算力浪费。
* **动态窗口缩放防抖**：
  * 在用户拖拽缩放窗口或快速拉伸抽屉的动态尺寸变化过程中，跳过离屏缓冲分配，采用直接 GPU 纹理绘制；待窗口逻辑尺寸稳定后自动将高质量离屏帧固化至 L2 LRU 缓存。

---

## 14. 客户端原生打包与 JPackage 极致裁剪规范 (Client Packaging & Trimming)

* **单一 Shaded Fat JAR 输入原则**：
  * `jpackage` 打包时必须使用 `maven-shade-plugin` 排除冲突元数据与签名文件后生成的 Fat JAR 作为单一输入源，严禁使用 `dependency:copy-dependencies` 引入数十个松散依赖 JAR，减少文件解压开销并提升应用自检冷启动速度。
* **精准运行时模块裁剪与 Jlink 瘦身**：
  * 严禁无节制引入全量 JDK 模块。精确剔除桌面客户端不需要的重量级模块（如 `java.sql` 等），仅保留核心所需模块：`java.base,java.desktop,java.net.http,jdk.httpserver,java.naming,java.management,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.charsets,jdk.localedata,jdk.unsupported`。
  * 强制启用 jlink 剥离参数：`--jlink-options "--strip-debug --no-header-files --no-man-pages --compress=zip-6"`，剥离 C/C++ 头文件、帮助手册与原生调试符号，将安装包体积缩减 40% 以上。
* **桌面端低延迟 JVM 参数固化**：
  * 统一注入高效垃圾回收器与内存优化参数：`--java-options "-XX:+UseG1GC -XX:+UseStringDeduplication -Dapple.awt.application.appearance=system -Dapple.laf.useScreenMenuBar=true"`。

---

## 15. SSH 主机公钥校验与变更安全交互规范 (Host Key Verification & TOFU Policy)

* **TOFU (Trust On First Use) 与持久化已知主机维护**：
  * 基于 `DefaultKnownHostsServerKeyVerifier` 实现标准 TOFU 机制，首次连接目标服务器时自动提取主机公钥并持久化写入 `~/.ssh/known_hosts`，有效规避初始配置的复杂性并建立信任信任基准。
* **主机公钥变更冲突 (Host Key Mismatch) 零盲区响应**：
  * **禁止粗暴断开或误报认证异常**：当远端服务器呈现的公钥类型或指纹（如 `ecdsa-sha2-nistp256`）与 `known_hosts` 记录（如历史 `ssh-ed25519`）不一致时，严禁生吞或误判包装为“用户凭据认证失败”；必须抛出明确的 `ErrorCode.SERVER_SSH_HOST_KEY_MISMATCH` 领域安全异常。
  * **交互式安全指纹确认对话框**：在桌面 GUI 交互环境下，智能调起 `HostKeyMismatchDialog`，醒目列出远程主机地址、本地历史公钥指纹与当前服务器呈现的公钥指纹，向用户明确揭示服务器重装与中间人劫持 (MITM) 潜在风险。
  * **原子更新与自愈能力**：用户明确授权点击「信任并更新公钥」后，底层验证器自动执行 `updateModifiedServerKey` 原地更新 `known_hosts` 记录并顺利完成握手，实现无感体验自愈与安全防御的完美平衡。
* **多级安全策略自适应**：
  * 全局偏好与连接设置中支持四种安全策略：`PROMPT`（默认变更交互确认）、`AUTO_ACCEPT`（自动接受并覆盖更新，适用于高频重建的测试内网环境）、`STRICT`（严格模式，变更即阻断）、`OFF`（完全跳过主机公钥校验，即 `StrictHostKeyChecking=no`）。
  * 具备无头模式 (Headless) 自动降级自适应，在 CI/自动化测试或无桌面环境时安全阻断变更，杜绝 EDT 线程死锁或无响应。
