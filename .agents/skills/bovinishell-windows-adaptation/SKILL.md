---
name: bovinishell-windows-adaptation
description: >-
  Complete Windows 10/11 desktop adaptation architecture for BoviniShell covering FlatLaf 3.7 DWM Full Window Content
  merged titlebar, HiDPI full-bleed taskbar icons, proportional startup window sizing (1280:1020) that keeps the
  StatusBarPanel cleanly visible above the taskbar, CJK/symbol composite font fallback & GBK/UTF-8 encoding hygiene,
  StatusBarPanel resize-clipping prevention, refined active ProjectTabBarPanel capsule visuals, and cross-platform
  Git cloud-sync path self-healing with strict macOS zero-regression isolation.
  Use this skill whenever implementing, modifying, debugging, or reviewing Windows titlebar chrome, Windows DPI/startup
  window bounds, Windows font garbling/tofu glyphs, Windows Git/local-command encoding, or cross-platform UI/sync
  isolation (Windows 适配、融合标题栏、任务栏图标、启动窗口同比例缩小、中文乱码、底栏缩放防隐藏、Git 跨平台路径自愈、WindowsWindowUtils).
---

# BoviniShell Windows 10/11 专项适配与跨平台隔离规范

BoviniShell 在保证 **macOS 端零回归、零副作用** 的前提下，通过 `WindowsWindowUtils` 与一系列平台隔离契约，在 Windows 10/11 上实现与 JetBrains IntelliJ IDEA New UI 同级的原生无边框融合标题栏、HiDPI 清晰渲染、自适应启动窗口比例、无乱码字体/编码链路以及开箱即用的跨平台 Git 同步自愈能力。

查看完整分辨率缩放矩阵、图标 DPI 档位、跨平台 Git 路径白名单与变更文件-测试映射表，按需阅读：
- [Windows 适配参数矩阵、文件索引与红线速查](./references/windows-adaptation-matrix.md)

---

## 1. 核心架构红线：Windows / macOS 严格互斥隔离

所有 Windows 专属窗口、标题栏、图标与字体逻辑**必须**受 `WindowsWindowUtils.isWindows()` 守卫，该判定显式保证与 macOS 互斥：

```java
// WindowsWindowUtils.java
public static boolean isWindows() {
    return IS_WINDOWS && !MacWindowUtils.isMac();
}
```

- **绝不改动 macOS 既定路径**：macOS 原生 `NSVisualEffectView` 毛玻璃、`apple.awt.*` 透明标题栏、红绿灯偏移（`70px + 14px`）、双击 `MacWindowUtils.toggleNativeZoom`、`1280 × 1020` 默认窗口、CoreText 原生字体、`UTF-8` 本地命令解码与 `bovinishell.icns` 全程保持原样。
- **跨平台 CI 单元测试隔离**：在 `WindowsTitleBarTest` / `WindowsThreeBugsRegressionTest` 中，凡依赖 Windows 复合字体 `Font.canDisplayUpTo(...)`（macOS `Menlo`/`JetBrains Mono` 自身 cmap 不含 CJK，依赖 CoreText 渲染期回退）或真实 Windows DWM 桌面的断言，**必须**包裹在 `if (WindowsWindowUtils.isWindows())` 内，避免 `macos-latest` / `ubuntu-latest` CI 误报红灯。

---

## 2. Windows 11 原生单层融合标题栏（FlatLaf DWM Full Window Content）

### 2.1 启动期无白条闪烁时序
1. **`BoviniShellLauncher.main`（构造 `MainWindow` 之前）**：在 `if (WindowsWindowUtils.isWindows())` 分支先调用 `ThemeUtils.initLookAndFeel()`，确保 `JFrame` 诞生瞬间 `JRootPane` 即挂载 `FlatRootPaneUI`，彻底消除先闪现 Windows 默认白色标题栏的问题。
2. **`MainWindow.initLookAndFeel()` 兜底**：调用 `WindowsWindowUtils.ensureFlatRootPaneUi(this)`，防御绕过启动器直接 `new MainWindow()` 时回退 `MetalRootPaneUI`。
3. **`ThemeUtils.applyThemeTokens()`**：调用 `WindowsWindowUtils.configureTitlePaneDefaults()`，注册 `TitlePane.buttonSize = 46 × 30px`（对齐 Windows 11 / IDEA New UI 按钮体量）。

### 2.2 RootPane 装饰属性与主题热切换
`WindowsWindowUtils.configureMainWindowTitleBar(frame, titleBarHeight)` 设置以下 FlatLaf 3.7 令牌：
- `FlatClientProperties.USE_WINDOW_DECORATIONS = true`
- `FlatClientProperties.FULL_WINDOW_CONTENT = true`
- `FlatClientProperties.TITLE_BAR_SHOW_ICON = false` / `TITLE_BAR_SHOW_TITLE = false`
- `FlatClientProperties.TITLE_BAR_HEIGHT = clamp(height, 28, 64)`（标准 `42px` ↔ 紧凑 `34px`，随 `MainWindow.applyCompactMode` 调用 `updateTitleBarHeight` 实时同步）
- `syncTitleBarColors(frame)`：同步 `TITLE_BAR_BACKGROUND`，未自定义底色时 `TITLE_BAR_FOREGROUND = null` 沿用 FlatLaf 原生激活/失焦灰阶；用户自定义四边 RGB 底色时按感知亮度（阈值 `135`）自动切换 `#E6E8EB` 或 `#1E1F22` 高对比度按钮前景。

### 2.3 `TopBarPanel` 三大 Win32 命中与对齐硬规约
1. **严禁遮断 `WM_NCHITTEST`**：Windows 下 `TopBarPanel` **不得**设置静态 `COMPONENT_TITLE_BAR_CAPTION = true`，且 `TopBarPanel`、`centerBox`、`leftBox` 与品牌 Logo `JLabel` **严禁**挂载 `MouseListener`（保留子按钮自身 `MouseListener`），让 Win32 原生接管 120Hz 拖拽、Aero Snap、双击最大化/还原、右键系统菜单与 Maximize 悬停 Snap Layouts。
2. **左上品牌 Logo 同轴对齐与零毛刺渲染**：`windowsAppIconLabel` 使用 `WindowsWindowUtils.createTopBarAppIcon(...)`（`HiDpiImageIcon` 按当前 `Graphics2D` 物理缩放倍率通过**预乘 Alpha 精确面积平均下采样** `downscaleAreaAverage` 生成对应物理像素缓存，并以 1:1 设备像素对齐直出，彻底消除大尺寸 PNG 单步缩小锯齿与透明边缘混黑毛刺），槽位宽度与 `FarLeftBarPanel` 严格同轴（标准 `36px` / 紧凑 `30px`，图标 `24px` / `22px`，中心 `x = 20px`）。
3. **右上窗口按钮动态占位**：`rightBox` 末尾追加 `6px` 间距 + `WindowsWindowUtils.createWindowButtonsPlaceholder()`（`FULL_WINDOW_CONTENT_BUTTONS_PLACEHOLDER = "win"`，锁定 `min = max = pref`），宽度自动跟随 100%~250% DPI 下的系统控制按钮边界，确保搜索/更多按钮永不与最小化/最大化/关闭重叠。

### 2.4 任务栏与 Alt+Tab 满幅多分辨率品牌图标
- 原图 `/icon/app/bovinishell.png` 保留约 16% macOS Dock 透明留白；Windows 端通过 `WindowsWindowUtils.trimTransparentPadding(...)` 裁切透明留白（保持正方形纵横比），再经多级减半渐进双三次下采样生成 **15 档位**（`16, 20, 24, 28, 32, 36, 40, 48, 56, 64, 72, 80, 96, 128, 256`）精确 DPI 尺寸调用 `window.setIconImages(...)`，有效主体占比 ≥ 95%，避免 125%/175% DPI 被 `SunToolkit` 居中缩小绘制；打包图标 `src/main/resources/icon/app/bovinishell.ico` 同步满幅更新。

### 2.5 对话框与独立窗口单层融合标题栏（自定义 `DialogTitleBarPanel`）
- **问题背景**：Windows 下 FlatLaf 会为装饰化 `JDialog` / `JFrame` 绘制自带标题栏（居中标题 + 关闭按钮）；窗口若同时挂载自定义左对齐 `DialogTitleBarPanel`，会出现上下双层标题栏。无头 CI 不创建真实窗口，故此类缺陷只在 Windows 非 headless 运行时暴露。
- **实现位置**：`DialogTitleBarPanel` 构造时调用 `WindowsWindowUtils.mergeCustomTitleBar(hostWindow, DEFAULT_HEIGHT)`，仅在 `WindowsWindowUtils.isWindows()`、非无头桌面且窗口未去除装饰时生效，写入 `USE_WINDOW_DECORATIONS = true`、`FULL_WINDOW_CONTENT = true`、`TITLE_BAR_SHOW_TITLE = false`、`TITLE_BAR_SHOW_ICON = false`、`TITLE_BAR_HEIGHT = 34`。
- **布局契约**：FlatLaf 标题栏退化为紧贴窗口右边缘、高度 34px 的窗口控制按钮透明浮层；内容区自窗口顶端 `y = 0` 铺满；自定义标题栏右侧经 `WindowsWindowUtils.createWindowButtonsPlaceholder()` 预留窗口按钮宽度，`setTrailingComponent(...)` 的工具组件始终位于占位左侧、不被关闭按钮遮挡。
- **拖拽红线**：融合模式下 `DialogTitleBarPanel` **严禁**挂载 `MouseListener` / `MouseMotionListener`（手动拖拽引擎仅在未融合时注册），否则 FlatLaf `WM_NCHITTEST` 命中测试会将其判定为非标题栏区域，导致窗口无法拖动；拖拽、双击与右键系统菜单全部交由 Win32 原生接管。
- **跨平台隔离**：macOS 继续走 `apple.awt.fullWindowContent` + 红绿灯路径，Linux 与无头单测环境不启用融合，行为与改动前完全一致。

---

## 3. Windows 默认启动窗口等比例缩放与底部露出适配

- **背景问题**：默认 `1280 × 1020` 在主流 Windows 笔记本高 DPI 逻辑分辨率（如 `1920×1080 @ 125%` → `1536×864`，扣除 48px 任务栏仅 `816px` 高）下超出屏幕可用工作区，导致底部 `StatusBarPanel`（24px）及 `FarLeftBarPanel` 最下方图标被任务栏/屏幕底边裁切遮挡。
- **实现位置**：`MainWindow` 构造末尾在 `WindowsWindowUtils.isWindows() && !Beans.isDesignTime() && !GraphicsEnvironment.isHeadless()` 时调用 `WindowsWindowUtils.applyDefaultStartupBounds(this)`。
- **核心算法（纯函数 `computeDefaultStartupBounds`）**：
  1. 以 `AppConstants.DEFAULT_WINDOW_WIDTH (1280)` × `DEFAULT_WINDOW_HEIGHT (1020)` 为基准纵横比。
  2. 从窗口所属 `GraphicsConfiguration` 读取 `screenBounds` 与 `Toolkit.getScreenInsets(gc)` 计算真实可用工作区 `usableBounds`（完整支持负坐标多显示器）。
  3. 预留呼吸边距：水平 `32px`（左右各 16px）；垂直当存在任务栏 insets 时留 `32px`（上下各 16px），当 `topInset == 0 && bottomInset == 0`（如自动隐藏任务栏）时留 `72px` 安全余量。
  4. 计算缩小因子 `scale = Math.min(1.0d, Math.min(maxW / baseW, maxH / baseH))`（**只缩小、不放大**），`Math.clamp` 钳制目标宽高并在 `usableBounds` 内居中定位，确保窗口顶部不贴屏、底部状态栏完整露出。

---

## 4. Windows 中文与符号缺字乱码全链路治理

1. **复合字体回退链（`FontUtils` + `WindowsWindowUtils.createCompositeFont`）**：
   - Windows 物理字体（`Consolas`、`JetBrains Mono`、`Microsoft YaHei UI`）存在中文字形或 `✓✔✕✖⚠✨` 符号缺口，直接 `new Font(...)` 会渲染出 `□□□` 豆腐块。
   - `FontUtils.createPlatformFont(...)` 在非 macOS 平台通过 FlatLaf `FontUtils.getCompositeFont(family, style, size)` 构造复合字体（在 `deriveFont` 后仍保持完整 CJK 与符号系统回退链），彻底消除表格、日志与弹窗乱码。
2. **Playbook 步骤表列字体与本地命令字符集（`PlaybookPanel`）**：
   - 表格渲染器按列区分：`col 0/1` 使用 `FontUtils.getUIFont(...)`，`col 2` 命令列使用 `FontUtils.getTerminalFont(...)`。
   - `runCommandLocally` 通过 `resolveLocalCommandCharset(WindowsWindowUtils.isWindows())` 解码子进程输出：Windows 优先读取 `native.encoding`（中文 Windows 为 CP936/GBK）并安全回退 `Charset.defaultCharset()`，macOS/Linux 保持 `StandardCharsets.UTF_8`。
3. **Git 子进程 UTF-8 输出（`GitEnvironmentService.execGit`）**：
   - Windows 执行 Git 子命令时自动注入 `-c core.quotepath=false -c i18n.logOutputEncoding=utf-8`，避免中文路径被转义为 `\344\270\255...` 及提交日志乱码。

---

## 5. 底栏缩放防越界隐藏与激活项目标签优化

### 5.1 `StatusBarPanel` 窗口缩放防裁剪
- **根因**：`BorderLayout` 先布局 `SOUTH`（底栏）再布局 `CENTER`（主工作区），Windows 拉伸、最大化或还原瞬间 `centerWrapper`/`sftpPanelWrapper` 持有旧尺寸，`calculateCardRightX()` 采信陈旧坐标会将 `rightBox` 推到可视区外。
- **修复契约**：
  - 仅在 `centerWidthSynced`（`|centerWrapper.width - (w - farLeftW - farRightW)| <= 4`）成立且 `sftpWrapper.isShowing()` 时采信转换坐标，否则按确定性公式 `w - farRightW - centerInsets.right` 兜底；
  - `rx = Math.clamp(cardRightX - rw, 0, Math.max(0, w - rw))` 严格钳制在可见边界内；
  - `addNotify()` / `removeNotify()` 成对挂载/卸载 `centerWrapper` 与主窗口的 `ComponentListener` / `WindowStateListener`，`updateRightAlignment()` 加 `isDisplayable()` 守卫防止销毁后复活监听器。

### 5.2 `ProjectTabBarPanel` 正在使用的项目标签视觉优化
- **激活胶囊材质**：替代原整圈高饱和亮蓝硬边框，采用与悬浮工作区卡片一致的实体圆角岛屿表面（深色 `#1E1E1E` / 悬停 `#25272B`，浅色 `#FFFFFF`）+ 柔和底阴影 + 半像素对齐（`0.5f`、`VALUE_STROKE_PURE`）`1px` 玻璃微光内描边 + `8px` 圆角，Windows 125%/150% DPI 四角锐利无毛刺。
- **视觉呼应与对称居中**：激活标签标题左侧展示 `6px` 项目专属品牌色微光圆点（复用 `TopBarPanel.resolveAvatarColor(folder)`）；`WEST` 放置与右侧 `16px` 关闭按钮等宽的透明对称占位，确保标题绝对居中且悬停显隐 `×` 零抖动；字体走 `FontUtils.getUIFont(...)`；总高度锁定 `TAB_BAR_TOTAL_HEIGHT = 28px` 以与左右侧边栏顶部偏移 `28px` 像素级对齐。

---

## 6. 跨平台 Git 云同步自愈与首次拉取实时刷新

1. **净化默认模板**：`src/main/resources/json/app_config.json` 中 `cloudSync.gitExecutablePath` 保持 `""`（严禁硬编码 `/usr/bin/git`）。
2. **跨平台默认 Git 路径双向自愈（`GitEnvironmentService.isCrossPlatformDefaultGitPath`）**：
   - 当配置中遗留其他操作系统的标准默认路径（如 Windows 遇到 `/usr/bin/git`、`/opt/homebrew/bin/git`，或 macOS 遇到 `C:\Program Files\Git\...`）且本机不存在时，`detectGitExecutable` 与 `CloudSyncSettingsPanel` 自动清空并回退探测本机 Git；人为输入的非法伪路径仍返回空字符串以保留诊断能力。
   - HTTPS Token 认证额外兼容 GitLab（`gitlab` 主机名或 `GITLAB_REPO` 后端使用 `oauth2` 用户名）。
3. **模块化 Git 仓库首次拉取与全界面热刷新**：
   - `SyncSnapshotAssembler.isDefaultTemplateCommands` 识别安装包释放的默认示例命令模板，防止全新 Windows 设备首次拉取时误判为“本地已有用户数据”。
   - `CloudSyncServiceImpl.syncModularGitRepositoryFromRemoteIfPossible` 针对无旧版 `bovinishell-vault.json` 的现代模块化仓库自动执行 `ensureRepository -> fetch -> align/pull -> applyWorkingTreeFilesToRepositories -> PlaybookRepository.reload()`，并广播 `LocalDataSavedEvent("GitSync")`。
   - `CommandEditorPanel`、`KeyManagerPanel`、`PlaybookPanel` 通过 `EventBusManager.subscribeWeak` 监听 `GitSync` / `ConfigImport` / 对应 JSON 文件名即时刷新（`PlaybookPanel` 自动保留当前选中剧本 ID），`CloudSyncSettingsPanel` 在 `PULLED`/`MERGED` 后联动 `mainWindow.refreshData()`。

---

## 7. 验证命令与检查清单

```bash
# 1. 全套 Windows 适配、顶栏/项目标签、跨平台同步与架构门禁无头单测（CI 同款）
./mvnw test -B -Dbovinishell.test.mode=true -Djava.awt.headless=true \
  -Dtest=ArchitectureComplianceTest,WindowsTitleBarTest,WindowsThreeBugsRegressionTest,TopBarAndNavigationIconsTest,FolderAndTabCloseSafeTest

# 2. Windows 真实桌面环境校验（覆盖 MainWindow FlatRootPaneUI、FULL_WINDOW_CONTENT 与启动窗口边界）
./mvnw test -B -Dbovinishell.test.mode=true -Dtest=WindowsTitleBarTest
```

实机验收 6 项核心场景：
1. **无白条冷启动**：Windows 启动直接呈现暗/浅色单层融合标题栏，无白色系统标题栏闪烁，任务栏与 Alt+Tab 显示满幅清晰品牌图标。
2. **原生标题栏手势**：空白处拖拽、双击最大化/还原、拖至屏幕边缘 Aero Snap、右键系统菜单、Maximize 悬停 Snap Layouts 全部生效；紧凑模式 `42px ↔ 34px` 同步。
3. **默认启动窗口比例**：`125%` / `150%` 等高 DPI 笔记本启动后窗口按 `1280:1020` 同比例缩小居中，底部状态栏与左下角全部图标完整露出于任务栏上方。
4. **缩放底栏不隐藏**：窗口最大化、缩小、极窄拖动与还原过程中，底栏右侧传输与 Git 胶囊图标始终可见且右对齐主卡片。
5. **激活项目标签**：打开 ≥ 2 个项目时，正在使用的项目标签呈现无刺眼蓝框的悬浮圆角卡片质感、带对应品牌色圆点且标题严格居中。
6. **零乱码 & 首次 Git 拉取**：Playbook 步骤表与本地中文命令输出无 `□□□` 或 GBK 乱码；全新 Windows 设备配置含模块化 JSON 的 Git 仓库后自动探测本机 Git，首次拉取即刻在侧边栏/命令编辑器/密钥/剧本面板展示全部数据。
7. **弹框单层标题栏**：设置、新建会话等所有挂载 `DialogTitleBarPanel` 的对话框仅呈现一行标题栏（左对齐标题 + 右侧关闭按钮），无 FlatLaf 居中标题叠加；按住标题栏空白处可拖动窗口，右侧工具按钮不被关闭按钮遮挡。
