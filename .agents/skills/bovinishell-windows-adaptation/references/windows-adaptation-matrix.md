# Windows 10/11 适配参数矩阵、文件索引与工程红线参考

本参考手册汇总 `bovinishell-windows-adaptation` 涉及的全部精确尺寸、DPI 适配表、跨平台路径白名单及源码/测试映射，供开发与回归评审快速查阅。

---

## 1. Windows 启动窗口等比例缩放矩阵（`WindowsWindowUtils.computeDefaultStartupBounds`）

基准比例：`AppConstants.DEFAULT_WINDOW_WIDTH = 1280` × `AppConstants.DEFAULT_WINDOW_HEIGHT = 1020`（宽高比 `64 : 51 ≈ 1.2549`）。
留白常量：`STARTUP_HORIZONTAL_MARGIN = 32`；`STARTUP_VERTICAL_MARGIN_WITH_INSETS = 32`；`STARTUP_VERTICAL_MARGIN_NO_INSETS = 72`。

| 物理分辨率 & Windows DPI 缩放 | 逻辑屏幕尺寸 | 任务栏 `insets.bottom` | 可用工作区 `usable` | 缩放系数 `scale` | 默认启动窗口尺寸 | 居中 Y 范围 (`y .. y+h`) |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `1366×768 @ 100%` | `1366×768` | `40` | `1366×728` | `0.6824` | `873 × 696` | `16 .. 712`（任务栏上 16px） |
| `1920×1080 @ 150%` | `1280×720` | `48` | `1280×672` | `0.6275` | `803 × 640` | `16 .. 656`（任务栏上 16px） |
| `1920×1080 @ 125%`（固定任务栏） | `1536×864` | `48` | `1536×816` | `0.7686` | `984 × 784` | `16 .. 800`（任务栏上 16px） |
| `1920×1080 @ 125%`（自动隐藏任务栏） | `1536×864` | `0` | `1536×864` | `0.7765` | `994 × 792` | `36 .. 828`（屏幕底上 36px） |
| `1920×1080 @ 100%` | `1920×1080` | `48` | `1920×1032` | `0.9804` | `1255 × 1000` | `16 .. 1016`（任务栏上 16px） |
| `2560×1440 @ 150%` | `1707×960` | `48` | `1707×912` | `0.8627` | `1104 × 880` | `16 .. 896`（任务栏上 16px） |
| `2560×1440 @ 125%` | `2048×1152` | `48` | `2048×1104` | `1.0000` | `1280 × 1020` | `42 .. 1062`（维持原尺寸不放大） |
| `2880×1800 @ 200%` | `1440×900` | `48` | `1440×852` | `0.8039` | `1029 × 820` | `16 .. 836`（任务栏上 16px） |
| `3840×2160 @ 150%` | `2560×1440` | `48` | `2560×1392` | `1.0000` | `1280 × 1020` | `186 .. 1206`（维持原尺寸不放大） |

---

## 2. 融合标题栏、图标与标签精确设计令牌

| 组件 / 令牌 | 标准模式 | 紧凑模式 | 来源 |
| :--- | :--- | :--- | :--- |
| Windows 原生标题栏高度 | `42px` | `34px` (`TopBarPanel.COMPACT_HEIGHT`) | `WindowsWindowUtils.configureMainWindowTitleBar` / `updateTitleBarHeight` |
| 标题栏高度合法钳制区间 | `[28, 64]` px | 同左 | `WindowsWindowUtils.clampTitleBarHeight` |
| Windows 右上角窗口按钮尺寸 | `46 × 30px` | 同左 | `UIManager.put("TitlePane.buttonSize", ...)` |
| 顶栏左上品牌 Logo 槽位宽 / 图标尺寸 | `36px` / `24px`（左内距 `4px`，中心 `x=20`） | `30px` / `22px`（左内距 `2px`） | `TopBarPanel.applyWindowsAppIconSlotSize` |
| 顶栏右侧窗口控制按钮间距 & 占位 | `6px` + `FULL_WINDOW_CONTENT_BUTTONS_PLACEHOLDER = "win"` | 同左 | `TopBarPanel` / `WindowsWindowUtils.createWindowButtonsPlaceholder` |
| 自定义底色前景自适应亮度阈值 | 感知亮度 `< 135` → `#E6E8EB`，`>= 135` → `#1E1F22` | 同左 | `WindowsWindowUtils.resolveTitleBarForegroundOverride` |
| Windows 多分辨率任务栏图标档位 | `{16, 20, 24, 28, 32, 36, 40, 48, 56, 64, 72, 80, 96, 128, 256}` px | — | `WindowsWindowUtils.WINDOW_ICON_SIZES`（裁切透明留白，有效占比 ≥ 95%） |
| 激活项目标签栏总高度 / 胶囊圆角 | `28px`（底距 `4px`）/ `8f` px | 同左 | `ProjectTabBarPanel.TAB_BAR_TOTAL_HEIGHT` / `TAB_CORNER_ARC` |
| 激活项目标签表面与玻璃微光描边 | Dark `#1E1E1E`（悬停 `#25272B`）+ `rgba(255,255,255,24..34)`；Light `#FFFFFF` + `rgba(0,0,0,18..26)` | 同左 | `ProjectTabBarPanel.paintProjectTab` |
| 激活项目标签圆点 & 对称槽位 | `6px` 核心 + `8px` 光晕（`TopBarPanel.resolveAvatarColor`）；左右 `16px` 对称占位 | 同左 | `ProjectTabBarPanel.ProjectDotIcon` |

---

## 3. 跨平台默认 Git 路径自愈白名单（`GitEnvironmentService.isCrossPlatformDefaultGitPath`）

仅当配置中的路径在当前系统**不存在**且命中以下跨操作系统标准默认路径时触发自动回退探测；非法自定义路径（如 `/path/does/not/exist/git-fake-binary`）仍返回空字符串以保留错误诊断：

- **当前运行在 Windows（识别 macOS / Linux 遗留默认路径）**：
  - `/usr/bin/git`
  - `/usr/local/bin/git`
  - `/opt/homebrew/bin/git`
  - `/opt/local/bin/git`
  - `/snap/bin/git`
  - `/Library/Developer/CommandLineTools/usr/bin/git`
  - `/Applications/Xcode.app/Contents/Developer/usr/bin/git`
- **当前运行在 macOS / Linux（识别 Windows 遗留默认路径，路径归一化小写并转 `/`）**：
  - 以 `/git.exe` 结尾且位于 `c:/program files/git/`、`c:/program files (x86)/git/`、`/programs/git/` 或 `/chocolatey/bin/` 下。

---

## 4. 源码与回归测试映射索引

| 模块职责 | 核心源码文件 | 回归测试 |
| :--- | :--- | :--- |
| Windows 窗口控制器、标题栏、满幅图标、启动缩放、复合字体 | `src/main/java/com/jgl/bovinishell/utils/WindowsWindowUtils.java` | `WindowsTitleBarTest` |
| 启动期 LAF 前置初始化（防白条闪烁） | `src/main/java/com/jgl/bovinishell/BoviniShellLauncher.java` | `WindowsTitleBarTest` |
| 主窗口标题栏装配、紧凑高度联动、启动边界调用 | `src/main/java/com/jgl/bovinishell/ui/MainWindow.java` | `WindowsTitleBarTest` |
| 顶栏 Logo 对齐、按钮动态占位、Win32 命中穿透、项目配色复用 | `src/main/java/com/jgl/bovinishell/ui/TopBarPanel.java` | `WindowsTitleBarTest`, `TopBarAndNavigationIconsTest` |
| 标题栏按钮默认尺寸注册 | `src/main/java/com/jgl/bovinishell/utils/ThemeUtils.java` | `WindowsTitleBarTest` |
| 跨平台字体工厂（macOS 原生 / Windows 复合字体） | `src/main/java/com/jgl/bovinishell/utils/FontUtils.java` | `WindowsThreeBugsRegressionTest` |
| Playbook 列字体、Windows 本地命令字符集、同步热刷新 | `src/main/java/com/jgl/bovinishell/ui/PlaybookPanel.java`, `PlaybookRepository.java`, `JsonPlaybookRepository.java` | `WindowsThreeBugsRegressionTest` |
| 底栏缩放防越界隐藏与监听器生命周期安全 | `src/main/java/com/jgl/bovinishell/ui/StatusBarPanel.java` | `WindowsThreeBugsRegressionTest` |
| 正在使用的项目标签悬浮岛屿胶囊与居中对齐 | `src/main/java/com/jgl/bovinishell/ui/ProjectTabBarPanel.java` | `TopBarAndNavigationIconsTest`, `FolderAndTabCloseSafeTest`, `SettingsFeatureVerificationTest` |
| Git UTF-8 参数、跨平台路径自愈、模块化仓库拉取与界面联动 | `GitEnvironmentService.java`, `CloudSyncServiceImpl.java`, `SyncSnapshotAssembler.java`, `CloudSyncSettingsPanel.java`, `CommandEditorPanel.java`, `KeyManagerPanel.java`, `src/main/resources/json/app_config.json` | `WindowsThreeBugsRegressionTest` |
| Windows 安装包与快捷方式满幅图标 | `src/main/resources/icon/app/bovinishell.ico` | 打包脚本 (`packing/build-win-*`, `setup*.iss`) |

---

## 5. Windows 适配 8 条工程红线

1. **严禁破坏 `isWindows()` 与 `isMac()` 互斥**：所有 Windows 专属窗口、标题栏、启动尺寸与图标逻辑不得泄漏至 macOS 端。
2. **严禁在 Windows `TopBarPanel` 挂载顶栏容器 `MouseListener` 或静态 `COMPONENT_TITLE_BAR_CAPTION`**：否则会阻断 FlatLaf `FlatTitlePane` 的 `WM_NCHITTEST` 判定，导致拖拽、Snap Layouts 或按钮点击失效。
3. **严禁在 Windows 下直接 `new Font(...)` 绕过 `FontUtils`**：等宽物理字体不含中文、`Microsoft YaHei UI` 缺状态符号，绕过复合字体会重新引入 `□□□` 乱码。
4. **严禁对非 Windows 平台应用 `native.encoding` 或在 macOS/Linux 测试中无守卫调用 `Font.canDisplayUpTo(中文)`**：前者会破坏 macOS/Linux UTF-8 解码，后者会导致跨平台 CI 红灯。
5. **严禁在 `src/main/resources/json/app_config.json` 回写硬编码 `/usr/bin/git` 或绝对路径**：默认模板必须保持 `""` 以走自动探测与跨平台自愈。
6. **严禁改变 `ProjectTabBarPanel` 的 `28px` 总高而不联动 `MainWindow.updateSidebarTopOffset(true)`**：否则会破坏左右侧边栏顶图标与主工作区卡片的像素级水平对齐。
7. **严禁在 `StatusBarPanel` 信任未同步的陈旧 `centerWrapper` 宽度或跳过 `Math.clamp` 钳制**：否则 Windows 最大化/缩小瞬间会再次触发底栏右侧图标越界消失。
8. **严禁取消 `StatusBarPanel.removeNotify()` 监听器清理或 `isDisplayable()` 守卫**：防止窗口关闭后延迟回调复活监听器引发内存泄漏。
