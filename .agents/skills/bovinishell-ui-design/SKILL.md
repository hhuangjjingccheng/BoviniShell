---
name: bovinishell-ui-design
description: >-
  Senior UI design system, spatial layout architecture, and FlatLaf styling specification for BoviniShell.
  Use this skill whenever designing, creating, modifying, styling, theming, or reviewing any BoviniShell
  desktop UI module, tool window, dialog, popover, toolbar, icon, wallpaper glass effect, or custom Swing component.
---

# BoviniShell UI Design System & Layout Specification

BoviniShell is a cross-platform Java 21 + Swing + FlatLaf 3.7 desktop SSH/Ops workbench modeled on **JetBrains IntelliJ IDEA New UI** combined with **macOS native frosted glass (`NSVisualEffectView`)**, **floating rounded cards**, and a **Translucent Crystal Glass ("Scheme A")** surface system for wallpaper-enabled views.

Use this skill as the single source of truth for spatial architecture, design tokens, component composition, and UI code review. For exhaustive token tables and component catalogs, read:
- [Design Tokens & Visual Specs](./references/design-tokens.md)
- [Component Library & Interaction Patterns](./references/components-and-patterns.md)

---

## 1. Visual Identity & Design Philosophy

1. **Floating Island Architecture**: The outer window chrome (Top Bar, Far-Left Rail, Far-Right Rail, Status Bar, and 4px split gutters) is a unified translucent frosted-glass canvas (`AlphaComposite.Clear` + optional tint over macOS `NSVisualEffectView`). All functional workspaces sit inside elevated, clipped **floating rounded cards** (`RoundedCardPanel`, `arc = 12px`) with soft ambient drop shadows and 1px dark-mode specular rim highlights (`#FFFFFF0C`).
2. **Baseline-Locked Horizontal Alignment**: Every docked tool-window header bar (`Explorer`, `SystemInfo`, `Notification`, etc.) and the central terminal tab strip share the exact same **30px** baseline height (`ThemeUtils.getHeaderHeight()`) and a continuous 1px horizontal divider (`ThemeUtils.getHeaderSeparatorColor()`).
3. **Pixel-Level Symmetry**:
   - Left and right icon rails mirror each other in width (`36px` standard / `30px` compact), button size (`32×32px`), icon size (`20×20px`), and dynamic top offset (`28px` when `ProjectTabBarPanel` is visible, `0px` otherwise).
   - Corner status badges (`SideBarBadgePainter`) mirror on `TOP_LEFT` (left rail) vs `TOP_RIGHT` (right rail).
   - Bottom `StatusBarPanel` right-edge widgets align pixel-for-pixel with the right edge of the center workspace card (`calculateCardRightX()`).
4. **Dual-Mode Surface Adaptation**:
   - **Standard Solid Mode**: Elevated dark `#1E1E1E` / light `#FFFFFF` cards over `#2B2D30` / `#EBECF0` (or translucent glass) chrome.
   - **Scheme A — Translucent Crystal Glass Mode**: Whenever a region has an active background wallpaper (`AreaWallpaperRenderer.forArea(areaType).hasWallpaper()`), child inputs, dropdowns, tables, secondary buttons, and headers automatically switch via `DialogWallpaperSupport.syncAreaGlassStyle(...)` to semi-transparent obsidian/frosted-white surfaces with 1px crystal borders.
5. **Zero Visual Clutter**: No focus rings (`Component.focusWidth = 0`), no split-pane grip dots (`SplitPane.style = plain`, `gripDotCount = 0`), no table gridlines, no native scrollbar arrows (`8px` pill overlay scrollbars), and no pure-text icons.

---

## 2. Global Window & Spatial Layout Blueprint

Default frame size: **`1280 × 1020`** (`AppConstants.DEFAULT_WINDOW_WIDTH/HEIGHT`).

```text
+----------------------------------------------------------------------------------------------------+
| [macOS Traffic Lights 70+14px] [DE default v] [>_]        (Draggable Titlebar)       [Arrange] [⋮] |  TopBarPanel (42px)
+----+------------------------------------------------------------------------------------------+----+
| 📁 | [  default - Prod-Nginx  x  ]  [  Staging  ]   (ProjectTabBarPanel, 28px, >=2 folders)   | 💻 |  FarLeftBarPanel (36px / 30px)
| 🔀 | +------------------+ +------------------------------------------------+ +--------------+ | 🔔 |  FarRightBarPanel (36px / 30px)
|    | | Explorer (30px)  | | [1• Prod-Nginx x] [2• Dev-Java x] (30px tabs)  | | SysInfo 30px | |
|    | |------------------| |------------------------------------------------| |--------------| |  Split gutters: 4px transparent
|    | | Session Tree     | |  Center Workspace (CardLayout:                 | | IP / Copy    | |  Center margin: 4px (2px compact)
|    | |                  | |   "welcome" | "terminal" | "tiled")            | | MetricBars   | |
|    | |  leftAnchor      | |  + SearchOverlay (JLayeredPane POPUP_LAYER)    | | Disk Table   | |  Left default width:  260px
|    | |  (260px)         | |  + SerialControlStrip (30px, Serial only)      | | Net / Ping   | |  Right default width: 260px
|    | |                  | |  + TerminalAiDiagnosticBadge (overlay pill)    | | rightAnchor  | |  Bottom default height: 350px
|    | |                  | |------------------------------------------------| | (260px)      | |
|    | |                  | | [ Command Input... ] [Broadcast][Hist][Opt][⚡][🔍]|              | |
|    | +------------------+ +------------------------------------------------+ +--------------+ | 🔑 |
|    | +--------------------------------------------------------------------------------------+ | 🤖 |
|    | | bottomAnchor (350px, min 80px) — SFTP Dual-Pane / CommandEditor / GitLog            | | 📜 |
| 📁 | |   Left Pane (Local / Script Tree)      |      Right Pane (Remote / Script Editor)    | | 📂 |
| >_ | +--------------------------------------------------------------------------------------+ |    |
| 🌿 |                                                                                          |    |
+----+------------------------------------------------------------------------------------------+----+
| Status text (11pt)                                    [Progress] [GitTask] [⬆ Upload][⬇ Down] |    |  StatusBarPanel (24px / 20px)
+----------------------------------------------------------------------------------------------------+
```

### Split-Pane Nesting Hierarchy (`MainWindow`)

| SplitPane | Orientation | Left / Top | Right / Bottom | Resize Weight | Divider |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `mainSplit` | Horizontal | `leftAnchor` (default `260px`) | `terminalAreaController.getRootPanel()` | `0.0` (left fixed) | `4px` (or `0px` hidden) |
| `horizSplit` | Horizontal | `mainSplit` | `rightAnchor` (default `260px`) | `1.0` (right fixed) | `4px` (or `0px` hidden) |
| `verticalSplit` | Vertical | `horizSplit` (min height `80px`) | `bottomAnchor` (default `350px`, min `80px`) | `0.85` | `4px` (or `0px` hidden) |

All three `JSplitPane` instances are stripped of borders and opacity (`makeSplitPaneTransparent`) so the 4px gutter cleanly reveals the frosted glass background. Collapsing any anchor sets `dividerSize = 0` and remembers the last per-window width/height in `ToolWindowManager`.

---

## 3. Module & Tool-Window Registry

### Outer Chrome Bars
- **`TopBarPanel`** (`42px` height): Left = macOS traffic-light spacer (`70px + 14px`) + `ProjectWidget` capsule (`AvatarIcon` 20px + Bold 13pt folder name + rotated chevron) + Local Terminal circular button (`32×32`, hover circle `28px`); Center = native drag & double-click zoom region; Right = `Arrange` tile-toggle (visible when tabs ≥ 2, active `#3574F0`) + `More` overflow menu (`32×32`).
- **`ProjectTabBarPanel`** (`28px` height, `GridLayout(1, 0, 4, 0)`): Auto-hides when `openedFolders.size() <= 1`. Uses `ThemeUtils.paintFloatingTab(...)` capsules with hover-revealed close button (`11px` icon in `16×16` hit target). Syncs `MainWindow.updateSidebarTopOffset(hasProjectTabBar)`.
- **`FarLeftBarPanel`** (`36px` / `30px` compact): Top group (`Explorer`, `CloudSync` w/ `TOP_LEFT` status dot); Bottom group (`Sftp`, `CommandEditor`, `GitLog`).
- **`FarRightBarPanel`** (`36px` / `30px` compact): Top group (`SystemInfo`, `Notification` w/ `TOP_RIGHT` error/normal dot, `KeyManager`, `McpMonitor`, `Playbook`, `KnowledgeBase`).
- **`StatusBarPanel`** (`24px` / `20px` compact, custom `doLayout()`): Left = status label (`11pt`); Right = `JProgressBar`, `GitTaskStatusBarWidget`, `TransferStatusBarWidget` (`20×20` upload/download hover squares aligned to `cardRightX`).

### Docked Tool Windows (`ToolWindowManager`)

| ID | Dock | Panel Class | Wallpaper Area | Core Layout Structure |
| :--- | :--- | :--- | :--- | :--- |
| `Explorer` | Left | `ExplorerPanel` | `EXPLORER` | 30px header (`+` button) + `JTree` w/ hover-reveal inline edit icon |
| `CloudSync` | Left | `CloudSyncSidePanel` | `EXPLORER` | IDEA Commit-style staging/sync drawer (guarded if unconfigured) |
| `Sftp` | Bottom | `SftpPanelWrapper` | `SFTP` | Unified card w/ 50/50 horizontal split (`LocalFileBrowserWidget` \| `SftpBrowserWidget`), continuous header divider |
| `CommandEditor` | Bottom | `CommandEditorPanel` | `SFTP` | Unified card w/ horizontal split (`280px` Script Explorer badges \| Shell syntax-highlighted editor & broadcast target bar) |
| `GitLog` | Bottom | `GitLogPanel` | `SFTP` | Branch tree + commit graph table + file change list (guarded if unconfigured) |
| `SystemInfo` | Right | `SystemInfoPanel` | `SYSTEM_INFO` | 30px header + IP/copy row + OS/uptime/load + 4 `MetricBar`s + disk mount table + pinned net/ping footer |
| `Notification` | Right | `NotificationPanel` | `SYSTEM_INFO` | 30px header + timeline grouped IDEA notification card stream |
| `KeyManager` | Right | `KeyManagerPanel` | `SYSTEM_INFO` | 30px header + SSH key list & CRUD toolbar |
| `McpMonitor` | Right | `McpMonitorPanel` | `SYSTEM_INFO` | 30px header + embedded MCP server status & `LogSyntaxTheme` audit log |
| `Playbook` | Right | `PlaybookPanel` | `SYSTEM_INFO` | 30px header + multi-host automation playbook list & runner |
| `KnowledgeBase` | Right | `KnowledgeBaseSidePanel` | `SYSTEM_INFO` | 30px header + Local RAG hybrid search & Runbook cards |

### Center Workspace Modes (`TerminalAreaController` — `CardLayout`)
1. **`welcome`**: Centered value proposition (`14pt` muted) + `30px` gap + translucent glass-card CTA button (`arc = 8px`). Shares `AreaType.TERMINAL` wallpaper.
2. **`terminal`**: Single `RoundedCardPanel` containing `JLayeredPane` (`terminalTabbedPane` on `DEFAULT_LAYER`, `searchOverlay` `32px` floating bar on `POPUP_LAYER`) + `terminalBottomBar` (`commandInputField`, `Broadcast`, `History`, `Options`, `ConnectionStatus` flash icon, `Search`). Supports SSH/Local/Container/Serial (`SerialControlStripPanel` 30px strip), Remote File Editor (`SftpFileEditorPanel` + `LineNumberGutter`), and VNC/RDP (`RemoteDesktopPanel`).
3. **`tiled`**: `tiledViewContainer` (`arc = 10px`) housing `TiledTerminalPanel` (drag-to-reorder grid of `TerminalTileCard`s with `26px` headers and `5px` bottom corner clearance) + shared `tiledBottomBarCard`.

---

## 4. Essential Design Tokens Quick Reference

> Full hex tables, RGBA glass values, syntax palettes, and FlatLaf property keys are in [references/design-tokens.md](./references/design-tokens.md).

| Token Category | Dark Theme | Light Theme | API / Constant |
| :--- | :--- | :--- | :--- |
| Main Chrome Base | `#2B2D30` (default alpha `0` over glass) | `#EBECF0` (default alpha `0` over glass) | `ThemeUtils.getMainBackgroundColor()` |
| Floating Card Surface | `#1E1E1E` + 1px `#FFFFFF0C` rim | `#FFFFFF` | `ThemeUtils.getCardBackgroundColor()` |
| Header / Divider Line | `#35373C` | `#EBECF0` | `ThemeUtils.getHeaderSeparatorColor()` |
| Input Field Surface | `#25272A` | `#F2F3F5` | `ThemeUtils.getInputFieldBackground()` |
| Primary Accent / Active | `#3574F0` / Tab fill `#25324D` | `#3574F0` / Tab fill `#D4E2FF` | `ThemeUtils.paintFloatingTab(...)` |
| Global Selection | `#2F64CA` (customizable RGB + alpha), fg `#FFFFFF` | `#2F64CA`, fg `#FFFFFF` | `ThemeUtils.getSelectionBackground()` |
| Semantic Success / Danger / Warning / Info / Ping | `#30D158` / `#FF453A` / `#FF9F0A` / `#0A84FF` / `#64D2FF` | `#28C840` / `#FF5F56` / `#F4BB45` / `#3574F0` / `#00BEBE` | `UIManager.getColor("Bovini.*")` / `ThemeUtils.get*Color()` |
| Border Radius Scale | Card `12px` · Tile `10px` · Component/Toast/Popup `8px` · Small/Selection/ScrollThumb `6px` · Avatar `5.5px` | Same | `ThemeUtils.getCardArc()` / `getComponentArc()` / `getSmallArc()` |
| Key Heights | TopBar `42px` · DialogTitle `34px` · Header/Tab/Serial `30px` · ProjectTab `28px` · TileHeader `26px` · StatusBar `24px` (`20px` compact) | Same | `AppConstants.DEFAULT_*` |
| Icon Sizes (`AppIcons`) | Badge `11` · Tiny `12` · Tab `13` · Small `14` · Medium `16` · Large `20` · XLarge `24` | Same | `AppIcons.SIZE_*` |
| Typography | UI default `13pt` (PingFang SC / YaHei UI / Noto Sans CJK) · Mono `13pt` (JetBrains Mono) | Same | `FontUtils.getUIFont(...)` / `getTerminalFont(...)` |

---

## 5. Non-Negotiable UI Engineering Rules

When writing or modifying any BoviniShell UI class, strictly enforce these rules:

1. **Extend `RoundedCardPanel` & Implement `ThemeRefreshable`**:
   - Every docked panel MUST extend `RoundedCardPanel` (so children are clipped to `12px` rounded corners and drop shadows are uniform) and implement `ThemeRefreshable` for live zero-restart theme switching (`ThemeUtils.switchThemeLive` with `FlatAnimatedLafChange`).
2. **Dynamic Theme Borders Only**:
   - NEVER use static `BorderFactory.createMatteBorder(..., ThemeUtils.getHeaderSeparatorColor())` or `LineBorder` with captured colors—they become stale on live theme switch. Always use `ThemeUtils.createDynamicMatteBorder(...)`, `ThemeUtils.createDynamicLineBorder(...)`, or `ThemeUtils.createHeaderBorder()`.
3. **FlatLaf Dot-Syntax Rule**:
   - In `putClientProperty(FlatClientProperties.STYLE, "...")`, nested keys MUST use dot notation (e.g. `default.background`, `default.borderColor`), NEVER camelCase (`defaultBackground` throws `UnknownStyleException`).
4. **Vector SVG Icons Only (`AppIcons` + `IconUtils`)**:
   - NEVER use ASCII/Unicode text (`"+"`, `"-"`, `"x"`, `"..."`) as button icons. Register SVGs in `src/main/resources/icon/` and `AppIcons`, load via `AppIcons.XXX.get(AppIcons.SIZE_*)`. Three-layer dynamic color filter automatically resolves: `per-icon custom > global custom > theme default (Dark=#FFF, Light=#000)`.
5. **Wallpaper & Scheme A Glass Compliance**:
   - Docked panels must paint via `paintComponentWithWallpaper(g, AreaType.XXX)` and call `DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.XXX)` on init, wallpaper change, and `refreshTheme()`.
   - Containers inside wallpapered cards or dialogs MUST be `setOpaque(false)` so wallpaper and glass surfaces bleed through cleanly.
6. **Dialogs Must Use `DialogTitleBarPanel` & Unified Form Grid**:
   - Every custom `JDialog` uses `DialogTitleBarPanel` (`34px` height, `82px` macOS traffic-light clearance / `16px` Win-Linux left padding, built-in drag except macOS native full-window titlebar).
   - Prefer `DropdownSelectButton<T>` over raw `JComboBox` for theme-consistent dark/glass popup menus.
   - Follow SettingsDialog form grid constants: Label `130px`, Standard Field `320px`, Medium `200px`, Compact `140px`, H-Gap `12px`, V-Gap `10px`.
7. **Scrollbars, Tables & Toasts**:
   - Apply `ScrollBarUtils.applyIdeaScrollBar(scrollPane)` on every `JScrollPane` (`8px` pill thumb, transparent track, no arrow buttons).
   - Use `RoundedSelectionTable` (`26px` row height, zero gridlines, `6px` rounded selection pill, `11.5pt` bold muted header).
   - Use `ToastUtils.showToast/showSuccess/showWarning/showError` for transient non-blocking feedback (Scheme A glass pill on `JLayeredPane.POPUP_LAYER`, auto-dismiss `2200ms`).
8. **EDT, Weak EventBus & i18n**:
   - Never block the Swing EDT with SSH/SFTP/disk/Git I/O; dispatch background work to `AppExecutors` and update UI via `SwingUtilities.invokeLater`.
   - Subscribe UI listeners with `EventBusManager.subscribeWeak(this, ...)` to prevent memory leaks.
   - Zero hardcoded UI strings: add keys to `messages_zh_CN.properties` and `messages.properties`, run `sh/generate_i18n_keys.sh`, and reference `I18nUtils.getString(I18nKeys.XXX)`.

---

## 6. Playbooks for Common UI Tasks

### A. Adding a New Docked Tool Window
1. Create `<Name>Panel extends RoundedCardPanel implements ThemeRefreshable`.
2. Add a `30px` header (`ThemeUtils.getHeaderHeight()`, `ThemeUtils.createHeaderBorder()`), bold `12–12.5pt` title on `WEST`, `22×22px` `toolBarButton` actions (`SIZE_SMALL` 14px SVG, `arc: 6`) on `EAST`.
3. Override `paintComponent(Graphics g)` to call `paintComponentWithWallpaper(g, areaType)` (`EXPLORER`, `SYSTEM_INFO`, or `SFTP`), register `AreaWallpaperRenderer.forArea(areaType).addWeakChangeListener(this, ...)` (or change listener), and sync `DialogWallpaperSupport.syncAreaGlassStyle(this, areaType)`.
4. Wrap scrollable content with `ScrollBarUtils.applyIdeaScrollBar(...)`.
5. Register the panel in `MainWindow.initToolWindows()` via `toolWindowManager.registerToolWindow(id, "left"|"right"|"bottom", panel)`.
6. Add a `ToolIconButton` / `RightToolIconButton` (`32×32px`, `SIZE_LARGE` 20px icon) to `FarLeftBarPanel` or `FarRightBarPanel` posting `new ToggleToolWindowEvent(id)`.

### B. Adding a New Modal / Modeless Dialog
1. Extend `JDialog` and implement `ThemeRefreshable`.
2. Add `DialogTitleBarPanel` to `BorderLayout.NORTH` (`34px` height, optional leading `SIZE_MEDIUM` icon, title `13.5pt` bold, optional trailing search/actions).
3. Use `TitledSeparator` for section headers (`12.5pt` bold + hairline), `DropdownSelectButton<T>` for selectors, and `EmptyBorder` padding (`16px` outer margins).
4. Set intermediate layout panels to `setOpaque(false)` so `DialogWallpaperSupport` global hooks automatically render `AreaType.DIALOG` wallpaper + Scheme A glass styling.
5. Register dialog metadata in `DialogWallpaperSupport.DIALOG_CATALOG` under `PopupCategory.MODAL_WINDOW`.
6. Apply `ScrollBarUtils.applyIdeaScrollBarRecursively(this)` and ensure `Esc` closes the dialog cleanly.

---

## 7. UI Verification Checklist

Before completing any UI change, verify all items:
- [ ] **Dark & Light Live Switch**: Toggle theme via Settings without restarting—no stale borders, text colors, icons, or opaque white/black patches remain.
- [ ] **Wallpaper + Scheme A Mode**: Enable a wallpaper for the affected `AreaType`—inputs, dropdowns, tables, and headers remain legible with frosted glass translucency and no opaque rectangular cutouts.
- [ ] **Compact Mode & Resize**: Toggle Compact Mode (`30px` sidebars, `20px` status bar, `2px` center margin) and resize window down to minimum bounds (`minSize = 0,0` on split children) without clipping or divider lockup.
- [ ] **macOS Chrome Alignment**: Traffic lights do not overlap `TopBarPanel` or `DialogTitleBarPanel`; fullscreen mode maintains stable horizontal padding.
- [ ] **No Visual Regressions**: Zero hardcoded UI strings, zero text-character icons, zero camelCase FlatLaf style keys, zero EDT-blocking calls, and `mvn test` passes cleanly.
