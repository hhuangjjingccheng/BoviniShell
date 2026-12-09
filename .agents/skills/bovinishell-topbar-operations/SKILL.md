---
name: bovinishell-topbar-operations
description: >-
  Complete main-window top titlebar area specification for BoviniShell covering TopBarPanel (42px/34px compact),
  double-click to zoom/fill screen (MacWindowUtils.toggleNativeZoom), native dragging, maximized vs native Spaces
  fullscreen chrome behavior (NSToolbarFullScreenWindow black-bar suppression), macOS NSVisualEffectView frosted-glass
  + AlphaComposite.Clear ghost-free rendering, ProjectWidget/Arrange/More actions, and ProjectTabBarPanel sync.
  Use this skill whenever modifying, debugging, styling, or reviewing the top titlebar area, double-click maximize/fill,
  window fullscreen/zoom transitions, translucent top-chrome visuals, or TopBarPanel/MainWindow/MacWindowUtils header
  interactions (上方标题区域、顶栏操作、双击铺满、最大化、全屏无黑条、毛玻璃顶栏、TopBarPanel).
---

# BoviniShell 上方标题区域（TopBarPanel）操作与最大化视觉规范

BoviniShell 主窗口顶栏由 `TopBarPanel`、`MainWindow`（`northPanel` + `initMacWindowStyle`）与 `MacWindowUtils` 协同实现，深度对标 **JetBrains IntelliJ IDEA New UI** 与 **macOS 原生沉浸式透明标题栏**，支持**窗口原生拖拽、双击空白区平滑铺满（Zoom）、无黑条原生 Spaces 全屏、高透毛玻璃着色顶栏**及全套顶栏快捷操作。

> 红绿灯精确垂直居中数学公式与 JNA Swizzle 底层细节参见 `macos-traffic-lights-centering` Skill；查看顶栏全部鼠标/快捷键交互表、三种窗口态对比与常量清单，按需阅读：
> - [顶栏交互矩阵、三态窗口对比与渲染管线细节](./references/topbar-internals-and-interactions.md)

---

## 1. 顶栏空间架构与三段式布局

顶栏高度默认 **`42px`**（`AppConstants.DEFAULT_TOP_BAR_HEIGHT`），开启紧凑模式后动态收缩为 **`34px`**（`TopBarPanel.applyCompactMode(true)`），右边距 `4px`，标记 `FlatClientProperties.COMPONENT_TITLE_BAR_CAPTION = true`。

```text
+---------------------------------------------------------------------------------------------------+
| [● ● ●]   [DE default v] [>_]          (原生拖拽 & 左键双击平滑铺满区)             [⊞*]  [⋮] | 42px
| <-70+14->  ProjectWidget  LocalTerm               centerBox                       Arrange More    |
+---------------------------------------------------------------------------------------------------+
|         [   default - Prod-Nginx  x   ]   [   Staging   ]   (ProjectTabBarPanel, 多项目>=2显示)     | 28px
+---------------------------------------------------------------------------------------------------+
  * Arrange(⊞) 仅在终端标签数 >= 2 时显示，激活平铺排版时高亮主题蓝 #3574F0。
```

- **左侧 (`leftBox`, `WEST`)**：
  - macOS 永久保留 `70px`（红绿灯区）+ `14px`（间距）= **`84px`** 安全占位（非 macOS 为 `8px`），**全屏/缩放/还原全程保持可见零跳变**（`updateMacPadding` 永不隐藏）。
  - **`ProjectWidget` 胶囊按钮**（高 `32px`，`toolBarButton`，`arc: 6; margin: 2,6,2,6;`）：`AvatarIcon`（拼音首字母 + 8 色确定性哈希）+ `6px` + 粗体 `13pt` 分类名 + `6px` + 90° 旋转下箭头（`14px`）。
  - `6px` 间隙 + **新建本地终端按钮 (`localTerminalBtn`)**（`CircularToolbarButton`，`32×32px`）。
- **中间 (`centerBox`, `CENTER`)**：全透明伸展面板，承载原生标题栏窗口拖拽与双击铺满事件。
- **右侧 (`rightBox`, `EAST`)**：条件显隐的 **平铺排版按钮 (`arrangeBtn`)** + **更多操作菜单按钮 (`moreBtn`)**，均为 `CircularToolbarButton`（`32×32px` 命中区、`28px` 几何正圆悬停/按下背景、`15px` 居中 SVG 图标）。

---

## 2. 核心窗口操作机制：拖拽、双击铺满与原生全屏

### 2.1 双击空白区平滑铺满（即紧贴系统菜单栏的最大化效果）
- **触发区域**：`TopBarPanel` 自身、`centerBox`、`leftBox` 空白区均挂载 `doubleClickListener`（子按钮自行消费点击，不误触）。
- **交互入口**：检测到 `SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2` 时 `e.consume()`，调用 **`MacWindowUtils.toggleNativeZoom(mainWindow)`**。
- **核心实现契约**：
  1. **400ms 防抖保护 (`lastZoomTimestamp`)**：400ms 内拒绝重复触发，彻底消除连续快击打断缩放动画导致的窗口抽搐。
  2. **macOS 原生平滑铺满 (`dispatchOnMainQueue`)**：优先向 `NSWindow` 发送原生 `zoom:` 消息（异常降级 `performZoom:`）。窗口以系统原生平滑动画铺满当前屏幕可见工作区（**紧贴顶部 macOS 系统菜单栏下方，保留红绿灯与完整毛玻璃顶栏，不切入独立 Space**）；再次双击平滑还原至原尺寸与原位置。
  3. **跨平台降级 (`fallbackZoom`)**：Windows / Linux 或原生桥接不可用时，自动在 `Frame.MAXIMIZED_BOTH` 与 `Frame.NORMAL` 之间切换。

### 2.2 原生标题栏拖拽
- 主窗口在 `MainWindow.initMacWindowStyle()` 注入：
  - `apple.awt.fullWindowContent = true`
  - `apple.awt.transparentTitleBar = true`
  - `apple.awt.windowTitleVisible = false`
- 结合 `TopBarPanel` 的 `FlatClientProperties.COMPONENT_TITLE_BAR_CAPTION = true`，macOS 由 AppKit 硬件管线以 120Hz 原生处理顶栏拖拽，**严禁在主窗口顶栏叠写 Swing `MouseMotionListener.setLocation()` 拖拽**（会导致双拖拽严重抖动）。

### 2.3 点击绿色按钮进入原生 Spaces 全屏（无黑条遮挡架构）
- `enableNativeFullScreenSpace` 将 `collectionBehavior` 设为 `(behavior & ~512L) | 128L`（启用 `NSWindowCollectionBehaviorFullScreenPrimary`）。
- 监听 `apple.awt.fullscreenMode` 与原生 `NSNotificationCenter`（`DidEnter` / `WillExit` / `DidExit`）：
  1. **彻底抑制系统下拉黑条**：Swizzling 拦截 `NSToolbarFullScreenWindow` 并执行 `hideToolbarFullScreenWindows()` + 动画期延迟巡检（`150ms / 400ms / 800ms`），全屏下鼠标悬停屏幕顶部仅滑出系统全局菜单栏，绝不落下黑色标题条遮挡 `TopBarPanel`。
  2. **内嵌矢量红绿灯**：在 `contentView` 挂载 `BoviniFSButtonsView`（与窗口态 `x=13, 33, 53`、`y=21px` 中心线完全重合），退出全屏时在 `WillExit` 阶段同步卸载交还原生 `NSTitlebarView`。

---

## 3. 截图同款顶栏透视毛玻璃与零残影渲染管线

截图呈现的「全宽无边框暗色透光磨砂顶栏（带桌面色彩透视与可调四边 RGB 着色）」依赖 **AppKit 底层透光 + Swing 三层 `AlphaComposite.Clear`** 协同工作：

1. **底层 `NSVisualEffectView` 挂载 (`MacWindowUtils.enableWindowTranslucency`)**：
   - `NSWindow` 设置 `setOpaque:NO`、`backgroundColor = clearColor`；
   - 打通 OpenJDK 21 Metal 渲染管线：`contentView.layer`、全部 `sublayers`（`CAMetalLayer`）与 `cglLayer` 均置 `setOpaque:NO`、`backgroundColor = null`；
   - 在 `NSThemeFrame` 最底层（`NSWindowBelow = -1` 位于 `contentView` 之下）嵌入自适应宽高（`autoresizingMask = 18`）的 `NSVisualEffectView`：
     - `material = 7`（`NSVisualEffectMaterialSidebar`，`DEFAULT_MAC_EFFECT_VIEW_MATERIAL`）
     - `blendingMode = 0`（`NSVisualEffectBlendingModeBehindWindow`，穿透桌面实时高斯模糊）
     - `state = 1`（`NSVisualEffectStateActive`，窗口失焦仍保持毛玻璃质感）
     - `alphaValue = 0.65`（`DEFAULT_MAC_EFFECT_VIEW_ALPHA`）并同步 `NSAppearance`（防浅色系统退化灰底）。
2. **Swing 三层净空与着色叠加**：
   - `MainWindow.contentPane`、`northPanel`、`TopBarPanel` 与 `projectDropdownBtn` 全部 `setOpaque(false)`，且在 `paintComponent` 最开头**必须先以 `AlphaComposite.Clear` 清空区域**（清除 Swing 默认灰底 `#EEEEEE` 与缩放/全屏/悬停重绘残留的抗锯齿重影），再判断 `ThemeUtils.getTranslucentMainBackgroundColor()`：当 `alpha > 0`（用户调节了设置中的「四边半透明与 RGB 颜色」）时，以 `AlphaComposite.SrcOver` 叠加着色层。
3. **熄屏/休眠唤醒防黑屏**：`MacWindowUtils` 监听 JDK 21 Desktop 屏幕/系统唤醒事件，自动重建被 WindowServer 回收的 Metal 离屏缓冲并刷新透明属性。

---

## 4. 顶栏功能交互与冷启动零卡顿预热

1. **项目胶囊菜单 (`showProjectPopupMenu`)**：
   - 弹出定位精确对齐图标：`popupX = avatarX - 12`, `y = invoker.getHeight() + 4`；通过 `PopupMenuUtils.installToggleListener` + `shouldBlockPopupReopen` 防止再次点击按钮时菜单闪关重开。
   - 复用单一 `reusableProjectPopupMenu` 与缓存 `folderMenuItemCache`；非默认分类支持**右键弹出重命名 / 删除菜单**。
   - **冷启动异步预热**：构造后守护线程 `bovini-topbar-warmup` 异步预热 `PinyinUtils`、全部分类 `AvatarIcon`（2x HiDPI）及 8 个常用 SVG；窗口首次可见后在 EDT 空闲帧于 `(-10000, -10000)` 以 `opacity = 0.0f` 闪显关闭一个 1×1 `JPopupMenu`，提前预热 Swing/Metal `HeavyWeightWindow` 缓存池，消除首次点击卡顿。
2. **快捷动作按钮**：
   - **`localTerminalBtn`**：即时发布 `OpenSessionEvent(SessionConfig.createLocalSession())`（继承当前激活分类）。
   - **`arrangeBtn`**：终端标签数 ≥ 2 时显现，点击调用 `terminalAreaController.toggleArrangeMode()`，激活时切换蓝色高亮 `#3574F0` 与提示「还原标签模式」。
   - **`moreBtn`**：动态弹出菜单（开始/停止终端录像含 `#EF4444` 红点指示、回放会话录像、系统设置 `⌘,` / `Ctrl+Alt+S`、关于、退出 `⌘Q` / `Alt+F4`）。

---

## 5. 开发修改红线与验证步骤

1. **严禁破坏 `AlphaComposite.Clear` 链路**：任何挂载在 `TopBarPanel` 或 `northPanel` 内的自定义透明按钮/容器，若存在高频重绘文字或图标，必须先 `AlphaComposite.Clear` + 叠加 `getTranslucentMainBackgroundColor()` 再绘制前景，否则全屏/缩放后会出现边缘重影叠加。
2. **严禁给 `TopBarPanel` 事件总线使用强订阅**：所有 `EventBusManager` 监听必须采用 `subscribeWeak(this, ...)`。
3. **验证步骤**：
   ```bash
   # 运行顶栏、macOS 窗口/全屏/毛玻璃与架构门禁单测
   ./mvnw test -Dtest=TopBarAndNavigationIconsTest,MacWindowTest,MacWindowFullScreenTest,WindowTranslucencyTest,ArchitectureComplianceTest
   ```
   并在 macOS 实机验证 5 项场景：
   - **双击铺满**：双击顶栏空白处平滑铺满工作区（紧贴系统菜单栏，毛玻璃与红绿灯无错位），再次双击平滑还原；400ms 内连击无抽搐。
   - **原生拖拽**：按住顶栏空白区拖曳流畅无抖动。
   - **全屏无黑条**：点击绿色按钮进入 Spaces 全屏，鼠标贴顶不出现黑条遮挡顶栏，退出全屏无按钮残影。
   - **紧凑模式**：设置中开启/关闭「紧凑排版模式」，顶栏平滑在 `42px` ↔ `34px` 切换。
   - **多项目联动**：打开 ≥ 2 个项目分类时 `ProjectTabBarPanel` 自动展开，左右图标栏自动下移 `28px` 对齐。
