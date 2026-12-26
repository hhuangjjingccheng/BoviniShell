# BoviniShell 全局架构红线与 Agent 协作准则 (AGENTS.md)

本项目是基于 **OpenJDK 25 (LTS) + Project Leyden AOT Cache + Swing / FlatLaf 3.7 + JediTerm / Pty4J + Apache MINA SSHD 2.20 + Google Guice 7.0** 构建的跨平台桌面 SSH / SFTP / 智能运维工作台（`com.jgl:BoviniShell`），全平台安装包均内置 `jlink` 11 模块精简 JDK 25 运行时，**不依赖目标机器本机安装 JDK**。

每次修改代码、新增功能或审查 PR 时，**必须无条件遵守以下 10 条常驻红线**（由 `ArchitectureComplianceTest` 与 `.agents/hooks.json` 持续校验）：

## 1. 十大常驻架构与编码红线

1. **Java 25 LTS 语法与零全限定名（No FQN）**：统一使用 `--release 25` 编译；正文严禁书写全限定类名（同名冲突特例除外），统一顶部 `import`；范围截断必须用 `Math.clamp(val, min, max)`，不可变载体优先声明 `record`。
2. **Guice IoC、启动懒加载与 `SshService` 原型红线**：业务组件使用构造器 `@Inject`；`AppModule` 中非首屏重型组件保持懒加载单例（`in(Singleton.class)`）以压缩冷启动耗时，**状态化 `SshService` 严禁绑定为 `@Singleton`**（防多终端串线）；严禁复活已退役的历史静态门面（`AppConfigManager`/`SessionManager` 等）、已移除的本机 JDK 运行环境面板/配置（`JavaRuntimeSettingsPanel`/`JavaEnvUtils`/`AppConfig.javaHome`）或分裂的 `util` 包（统一放入 `utils`）。
3. **EDT 零阻塞与虚拟线程防钉死**：严禁在 Swing EDT 执行网络、磁盘、加解密或子进程调用（统一走 `AppExecutors` 虚拟线程池 + `SwingUtilities.invokeLater` 回投 UI）；异步 I/O 路径**严禁使用 `synchronized`**，必须改用 `ReentrantLock` 防止虚拟线程钉死载体线程。
4. **UI 弱引用事件订阅**：`ui/**` 下所有组件订阅 `EventBusManager` **必须使用 `EventBusManager.subscribeWeak(this, ...)`**，严禁强引用 `subscribe(` 引发已关闭标签页内存泄漏。
5. **终端与堆外内存安全**：读写 JediTerm `TerminalTextBuffer` 必须在 `try-finally` 中配对 `buffer.lock()` / `buffer.unlock()`；关闭 `MappedByteBuffer` / DirectBuffer 必须显式调用 `DirectBufferCleaner.clean(buffer)`（防 Windows 文件句柄锁死）。
6. **零生吞异常与零控制台裸打**：主源码严禁空 `catch`、严禁 `.printStackTrace()`、严禁 `System.out.print*` / `System.err.print*`、严禁提交未完成的 `// TODO` / `// FIXME` 桩代码；统一使用 SLF4J 参数化日志与 `BaseException` 体系。
7. **FlatLaf 点号限定语法与纯矢量图标**：`FlatClientProperties.STYLE` 中状态/子组件限定键必须使用点号语法（如 `default.background`、`icon.borderColor`），严禁拼造无效驼峰状态名（如 `defaultBackground`）；UI 按钮与状态指示器严禁用 `"+"`/`"x"`/`"..."`/`"✓"`/`"✕"` 等纯文本符号充当图标，统一走 `AppIcons` / `FlatSVGIcon`。
8. **国际化双语单源同步**：禁止硬编码 UI 中英文字符串；同步维护 `src/main/resources/messages.properties`（**英文根包**）与 `messages_zh_CN.properties`（简体中文，1:1 键对齐，`MessageFormat` 单引号双写 `''{0}''`），修改后执行 `sh sh/generate_i18n_keys.sh` 刷新 `I18nKeys.java`。
9. **原子落盘、Leyden AOT 外置缓存与零信任安全**：JSON 持久化必须走 `DataStorageService`（`.tmp` + `ATOMIC_MOVE`）；运行期动态生成的 JDK 25 Leyden AOT 缓存必须外置在 `APP_DATA_DIR/cache/bovinishell.aot` 并经 `.tmp` + `ATOMIC_MOVE` 原子提交，严禁写回已公证的 macOS `.app` 内部；严禁将 `.master.key`、`app_config.json`、`logs/` 或真实生产 IP/密码提交至 Git 或回写污染 `src/main/resources/json/`；外部命令与 ZIP 解压须经过风险分级拦截与 Zip Slip 校验。
10. **无头单测与沙箱隔离**：所有测试须兼容 `-Dbovinishell.test.mode=true -Djava.awt.headless=true`；文件 I/O 测试必须绑定 `@TempDir`；修改过 `I18nUtils.setLocale` 的测试必须在 `@AfterEach` 恢复 `Locale.of("zh", "CN")`。

## 2. 标准构建与测试命令（JDK 25 LTS + Maven Wrapper 3.9.14）

```bash
# 全量无头单元测试（与 GitHub Actions ci.yml 完全一致，自动读取 .mvn/jvm.config）
./mvnw test -B -Dbovinishell.test.mode=true -Djava.awt.headless=true

# 快速运行架构门禁与 Leyden AOT 闭环单测
./mvnw test -Dtest=ArchitectureComplianceTest,AotCacheManagerTest,AutoUpdateServiceTest

# 构建 Shaded Fat JAR（MANIFEST.MF 自动写入 Enable-Native-Access: ALL-UNNAMED）
./mvnw clean package -DskipTests -B

# 生成 JDK 25 Project Leyden AOT 缓存（JEP 514 + 515）
java -XX:AOTCacheOutput=bovinishell.aot \
  -XX:+UseG1GC -XX:+UseCompactObjectHeaders -XX:+UseStringDeduplication \
  --enable-native-access=ALL-UNNAMED --sun-misc-unsafe-memory-access=allow \
  -Djava.awt.headless=true -Dbovinishell.aot.train=true \
  -jar target/BoviniShell-*-fat.jar
```

> **IDE 本地调试提示**：在 IntelliJ IDEA 直接运行 `BoviniShellLauncher` 时，建议为 Run Configuration 添加 VM options：`--enable-native-access=ALL-UNNAMED --sun-misc-unsafe-memory-access=allow -XX:+UseG1GC -XX:+UseCompactObjectHeaders`。

## 3. 工作区专项 Skills 路由索引（`.agents/skills/`）

遇到具体子域任务时，按需激活对应 Skill 获取精确像素规范、协议契约与代码模板：

- **依赖与工程分层**：`bovinishell-pom-architecture`（Maven 仲裁、零外部 HTTP 依赖、Guice `AppModule` 懒加载装配、78 包结构）
- **跨平台打包与签名**：`bovinishell-packaging`（JDK 25 全平台 100% 自包含打包：`jlink` 11 模块裁剪 + Leyden AOT 预训练 + `jpackage`、macOS 公证、Windows Inno/MSIX、Linux DEB/RPM/Flatpak，无本机 JDK 依赖）
- **GitHub CI 与发版**：`bovinishell-github-workflows`（Temurin JDK 25 `ci.yml` 三平台矩阵、`build-release.yml` 固定 `BoviniShell-fat.jar` + 自包含安装包发布）
- **GitHub 自动热更新**：`bovinishell-github-updater`（`AutoUpdateService`、SHA-256 校验、`apply_update.sh/.bat` 自替换重启 + `AotCacheManager` AOT 缓存失效重建闭环）
- **持久化与双轨日志**：`bovinishell-persistence-and-logging`（`APP_DATA_DIR`、`src/main/resources/json`、`PasswordCrypto`、Logback 与 MCP 按天审计日志）
- **中英文切换 (i18n)**：`bovinishell-i18n`（`I18nUtils` `NO_FALLBACK_CONTROL` 防劫持、`I18nKeys` 生成、平滑重启）
- **全局桌面 UI 体系**：`bovinishell-ui-design`（悬浮圆角岛屿、30px 标题基线对齐、水晶玻璃模式、色彩令牌）
- **顶栏交互与最大化**：`bovinishell-topbar-operations`（42px `TopBarPanel`、双击 `toggleNativeZoom` 铺满、全屏禁黑条、`NSVisualEffectView` 毛玻璃）
- **macOS 红绿灯居中**：`macos-traffic-lights-centering`（窗口/全屏/34px 弹窗三态红绿灯坐标与 AppKit Swizzle）
- **Windows 10/11 专项适配**：`bovinishell-windows-adaptation`（DWM 融合标题栏、满幅 HiDPI 任务栏图标、1280:1020 启动缩放露出底栏、复合字体与编码防乱码、底栏防裁剪、激活项目标签与跨平台 Git 路径自愈）
- **设置中心布局**：`bovinishell-settings-layout`（Master-Detail、`130px + 320px` 严苛对齐表单栅格、`SettingsSection` 扩展、切片脏检查）
- **快捷键与 Keymap**：`bovinishell-shortcuts`（`ShortcutManager` 41 项 SSOT、POSIX TTY 零冲突、模态隔离、纯净双击 Ctrl）
- **终端引擎与多协议连接**：`bovinishell-terminal-and-connections`（SSH 虚拟线程 NIO2、TOFU 公钥、Pty4J 本地/容器、串口、SFTP 与 Mmap 回滚）
- **MCP 服务与安全网关**：`bovinishell-mcp-and-security`（嵌入式 MCP HTTP Server、24 工具扩展、`McpSecurityGateway` 与高危命令拦截）
- **云端同步与 Git 工作台**：`bovinishell-cloud-sync-and-git`（5 大无服务器同步后端、E2EE 保险箱、跨机凭据自愈、Commit/GitLog 面板）
- **AI 诊断、本地 RAG 与剧本**：`bovinishell-ai-rag-and-automation`（终端错误拦截、三擎诊断、BM25+Mmap 向量混合检索、多主机 Playbook）
