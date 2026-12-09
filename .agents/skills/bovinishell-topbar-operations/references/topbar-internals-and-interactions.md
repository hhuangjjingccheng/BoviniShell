# 顶栏交互矩阵、三态窗口对比与渲染管线细节

本文档补充 `SKILL.md`，提供 `TopBarPanel` / `ProjectTabBarPanel` 完整交互明细、窗口三态行为对比及底层常量配置表。

---

## 1. 顶栏与项目标签栏全量交互矩阵

| 区域 / 组件 | 手势 / 快捷键 | 触发行为与目标 API | 特殊保护机制 |
| :--- | :--- | :--- | :--- |
| `TopBarPanel` / `centerBox` / `leftBox` 空白区 | **左键双击** | `MacWindowUtils.toggleNativeZoom(mainWindow)`（macOS `zoom:` 平滑铺满 / 非 macOS `MAXIMIZED_BOTH`） | `e.consume()` + 400ms `lastZoomTimestamp` 防抖 |
| 顶栏空白区 | **左键按住拖拽** | macOS AppKit 原生窗口拖拽（依赖 `fullWindowContent` + `transparentTitleBar` + `COMPONENT_TITLE_BAR_CAPTION`） | 严禁叠加 Swing `setLocation()` 手动拖拽 |
| 左上角红/黄/绿按钮 | **单击** | 关闭 / 最小化 / 进入或退出原生 Spaces 全屏（`NSWindowCollectionBehaviorFullScreenPrimary`） | 全屏下由 `BoviniFSButtonsView` 接管，点击绿钮先同步卸载矢量视图再调 `toggleFullScreen:` |
| `projectDropdownBtn` (`ProjectWidget`) | **左键单击** | 弹出复用 `reusableProjectPopupMenu`（对齐 `avatarX - 12`, `height + 4`） | `PopupMenuUtils.shouldBlockPopupReopen` 防连击闪关重开；冷启动异步+EDT 预热 |
| 项目下拉菜单 → 分类条目 | **左键单击** | `mainWindow.switchFolder(folder)` + 发布 `ShowExplorerViewEvent(SESSIONS)` | 自动同步更新顶栏 `AvatarIcon` 与分类名 |
| 项目下拉菜单 → 非默认分类条目 | **右键按下** | 关闭主菜单并弹出 `showFolderContextMenu`（重命名 / 删除分类，删除自动回退至 `default`） | 同步清理 `folderMenuItemCache` 与 `avatarIconCache` |
| `localTerminalBtn` (`>_`) | **左键单击** | 创建本地 Shell 会话并发布 `OpenSessionEvent`（绑定当前活跃分类） | 无需先选服务器即可一键开本地终端 |
| `arrangeBtn` (`⊞`) | **左键单击** | `terminalAreaController.toggleArrangeMode()`（平铺分屏 ↔ 单标签模式） | 仅在会话标签数 `>= 2` 时显示；激活态图标切 `#3574F0` |
| `moreBtn` (`⋮`) | **左键单击** | 弹出功能菜单：开始/停止终端录像、回放录像、系统设置、关于、退出 | 录像中图标切 `#EF4444`；无活跃终端时禁用录像项 |
| 更多菜单 → 设置 / 退出 | `⌘,` / `⌘Q`（非 macOS `Ctrl+Alt+S` / `Alt+F4`） | 打开 `SettingsDialog.showDialog(mainWindow)` / 执行 `mainWindow.handleWindowClosing()` | 跨平台 `ShortcutManager.getMenuShortcutMask()` 自动适配 |
| `ProjectTabBarPanel` 项目标签 | **左键单击** / **中键单击** / **点 `x`** | 切换项目分类 / 关闭该项目标签及关联终端 | 打开分类数 `<= 1` 自动隐藏并通知 `MainWindow.updateSidebarTopOffset(false)`；`>= 2` 显示并同步下移侧栏 `28px` |

---

## 2. 窗口三态行为与视觉对比表

| 维度 | 普通窗口态 (Windowed) | 双击铺满态 (Zoomed — 用户截图状态) | 原生 Spaces 全屏态 (FullScreen) |
| :--- | :--- | :--- | :--- |
| **触发方式** | 默认启动 / 再次双击顶栏还原 | **左键双击顶栏空白处** (`toggleNativeZoom`) | 点击左上角绿色按钮 |
| **macOS 顶部系统菜单栏** | 常驻可见 | **常驻可见，窗口顶边紧贴系统菜单栏下方** | 自动隐藏，鼠标贴顶时滑出（无黑条） |
| **是否进入独立 Space** | 否 | **否**（仍在当前桌面 Space，切窗口零动画开销） | 是（`NSWindowStyleMaskFullScreen = 1 << 14`） |
| **红绿灯渲染宿主** | 原生 `NSTitlebarView`（Swizzle 居中 `x=13,33,53`） | 同左，缩放结束后自动重排居中 | 内嵌 `BoviniFSButtonsView`（`contentView` `zPosition=1000`，同坐标零跳变） |
| **顶栏左安全占位** | `70px + 14px = 84px` | `84px`（保持不变） | `84px`（`updateMacPadding` 保持可见零跳变） |
| **毛玻璃透视效果** | `NSVisualEffectView` (`Sidebar`, `BehindWindow`, `alpha=0.65`) + `AlphaComposite.Clear` + 可选 RGB 着色层 | **完全保留**，全屏宽幅毛玻璃透出桌面壁纸色彩 | 保留着色层与净空重绘，无残影 |
| **系统下拉黑条 (`NSToolbarFullScreenWindow`)** | 不存在 | 不存在 | Swizzle + `hideToolbarFullScreenWindows()` + `{150,400,800}ms` 巡检彻底抑制 |

---

## 3. 关键尺寸与视觉常量速查

| 常量 / 配置 | 位置 | 精确值 | 说明 |
| :--- | :--- | :--- | :--- |
| `DEFAULT_TOP_BAR_HEIGHT` | `AppConstants` | `42px`（紧凑模式 `34px`） | `TopBarPanel` 标准与紧凑高度 |
| `TRAFFIC_LIGHTS_WIDTH` / `AVATAR_GAP_WIDTH` | `TopBarPanel` | `70px` / `14px` | macOS 左侧红绿灯与胶囊间距 |
| `TOOLBAR_BTN_SIZE` / `CIRCLE_DIAMETER` / `TOOLBAR_ICON_SIZE` | `TopBarPanel` | `32px` / `28px` / `15px` | 圆形工具栏按钮命中区、悬停圆直径与 SVG 图标尺寸 |
| `DEFAULT_MAC_EFFECT_VIEW_MATERIAL` | `AppConstants` | `7L` (`Sidebar`) | `NSVisualEffectView` 磨砂材质 |
| `DEFAULT_MAC_EFFECT_VIEW_ALPHA` | `AppConstants` | `0.65` | `NSVisualEffectView` 默认透明度 |
| `FrameBackgroundTransparency` | `AppConfig` / `ThemeUtils` | `0 ~ 100`（默认 `100` → `alpha=0` 纯透毛玻璃） | 换算公式 `alpha = round(255 * (100 - transparency) / 100f)` |
| `Zoom` 防抖窗口 | `MacWindowUtils` | `400ms` | `lastZoomTimestamp` 防连击抽搐 |
| `AVATAR_COLORS` | `TopBarPanel` | 8 色表 (`#5B2DCF`, `#0D71BB`, `#E84B3A`, `#1FAA55`, `#E67E23`, `#C0398D`, `#20838D`, `#8B44C1`) | 按分类名 `Math.abs(hashCode) % 8` 确定性着色 |
