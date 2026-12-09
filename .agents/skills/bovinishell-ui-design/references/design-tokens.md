# BoviniShell Design Tokens & Visual Specifications

Extracted directly from `ThemeUtils.java`, `AppConstants.java`, `AppIcons.java`, `FontUtils.java`, `ScrollBarUtils.java`, `ToastUtils.java`, `ShellSyntaxTheme.java`, `LogSyntaxTheme.java`, and `TopBarPanel.java`.

---

## 1. Color Token System

### 1.1 Chrome, Surfaces & Borders

| Token | Dark Mode | Light Mode | Source / Method |
| :--- | :--- | :--- | :--- |
| Main Chrome Background (Opaque Base) | `#2B2D30` | `#EBECF0` | `ThemeUtils.getDefaultOpaqueMainBackgroundColor()` |
| Main Chrome Translucent Tint | Custom RGB or Base + Alpha (`0` default = 100% clear glass) | Custom RGB or Base + Alpha (`0` default) | `ThemeUtils.getTranslucentMainBackgroundColor()` |
| Floating Card Surface | `#1E1E1E` | `#FFFFFF` | `ThemeUtils.getCardBackgroundColor()` |
| Card Rim Highlight (Dark only) | `#FFFFFF0C` (`rgba(255,255,255,12)`) | None | `ThemeUtils.paintFloatingCard()` |
| Card Drop Shadow (Layer 1 / Layer 2) | `rgba(0,0,0,45)` dy=2 / `rgba(0,0,0,60)` dy=1 | `rgba(0,0,0,15)` dy=2 / `rgba(0,0,0,25)` dy=1 | `ThemeUtils.paintFloatingCard()` |
| Header / Divider Hairline (1px) | `#35373C` | `#EBECF0` | `ThemeUtils.getHeaderSeparatorColor()` |
| Standard Input / Search Field Bg | `#25272A` | `#F2F3F5` | `ThemeUtils.getInputFieldBackground()` |
| Toolbar Button Hover Bg | `rgba(255,255,255,20)` (or `Button.toolbar.hoverBackground`) | `rgba(0,0,0,15)` | `ThemeUtils.getToolButtonHoverBackground()` |
| Toolbar Button Pressed Bg | `rgba(255,255,255,32)` (or `Button.toolbar.pressedBackground`) | `rgba(0,0,0,25)` | `ThemeUtils.getToolButtonPressedBackground()` |
| Default SVG Icon Color | `#FFFFFF` | `#000000` | `ThemeUtils.getDefaultIconColor()` |

### 1.2 Brand, Selection & Floating Tab Tokens

| Token | Dark Mode | Light Mode | Source |
| :--- | :--- | :--- | :--- |
| Primary Accent Blue | `#3574F0` | `#3574F0` | Active tab border, active Arrange/Tile icon, focused glass border |
| Global Tree/Table/List Selection Bg | `#2F64CA` (default, customizable RGB + alpha 0–100%) | `#2F64CA` | `ThemeUtils.applySelectionColors()` |
| Global Selection Fg | `#FFFFFF` | `#FFFFFF` | `ThemeUtils.getSelectionForeground()` |
| Selected Floating Tab Fill | `#25324D` | `#D4E2FF` | `ThemeUtils.paintFloatingTab()` |
| Selected Floating Tab Border | `rgba(53,116,240,180)` (`#3574F0B4`) | `rgba(53,116,240,200)` (`#3574F0C8`) | `ThemeUtils.paintFloatingTab()` |
| Hovered Floating Tab Fill | `rgba(255,255,255,14)` | `rgba(0,0,0,12)` | `ThemeUtils.paintFloatingTab()` |
| Tab Active Text / Muted Text | `#FFFFFF` / `#9DA0A8` | `#1E1F22` / `#6C707E` | `ProjectTabBarPanel` / `TerminalTileCard` |
| Tile Inactive Icon Tint | `#7A7E85` | `#8A8D94` | `TerminalTileCard` |

### 1.3 Semantic Status Palette (`UIManager` + `ThemeUtils`)

| UIManager Key | Dark Mode | Light Mode | Usage |
| :--- | :--- | :--- | :--- |
| `Bovini.success` | `#30D158` | `#28C840` | Sync up-to-date, MetricBar <60%, normal notification badge, Toast success |
| `Bovini.danger` | `#FF453A` | `#FF5F56` | Sync error, MetricBar ≥80%, error notification badge (highest priority), Toast error |
| `Bovini.warning` | `#FF9F0A` | `#F4BB45` | Sync conflict, MetricBar 60–79%, Toast warning |
| `Bovini.info` | `#0A84FF` | `#3574F0` | Syncing / remote ahead, informational links, Clear button |
| `Bovini.ping` | `#64D2FF` | `#00BEBE` | Network latency / Ping telemetry |

Additional operational indicator colors:
- Terminal Connection Status (`TerminalAreaController`): Connected `#10B981`, Connecting `#F59E0B`, Disconnected `#EF4444`, Recording Active `#EF4444`.
- Serial Hardware Pins (`SerialControlStripPanel`): Pin High/ON `#10B981`, Pin Low/OFF `rgba(107,114,128,150)`.

### 1.4 Scheme A: Translucent Crystal Glass Tokens (Wallpaper-Active Mode)

| Token | Dark Mode | Light Mode | Method |
| :--- | :--- | :--- | :--- |
| Glass Input Bg | `#10121860` (`alpha 96`, 38%) | `#FFFFFF96` (`alpha 150`, 59%) | `ThemeUtils.getGlassInputBackground()` |
| Glass Input Focused Bg | `#1012188C` (`alpha 140`, 55%) | `#FFFFFFC8` (`alpha 200`, 78%) | `ThemeUtils.getGlassInputFocusedBackground()` |
| Glass Embedded Card / Table Bg | `#10121859` (`alpha 89`, 35%) | `#FFFFFF8C` (`alpha 140`, 55%) | `ThemeUtils.getGlassCardBackground()` |
| Glass Card Header / Table Header Bg | `#1012187A` (`alpha 122`, 48%) | `#FFFFFFAD` (`alpha 173`, 68%) | `ThemeUtils.getGlassCardHeaderBackground()` |
| Glass 1px Crystal Border | `#FFFFFF2A` (`alpha 42`, 16%) | `#00000026` (`alpha 38`, 15%) | `ThemeUtils.getGlassBorderColor()` |
| Toast Glass Base | `#10121873` (`alpha 115`, 45%) | `#FAFAFA96` (`alpha 150`, 59%) | `ToastUtils.getToastBackground()` |
| Toast Glass Surface Sheen | `#FFFFFF1A` (`alpha 26`) | `#FFFFFF64` (`alpha 100`) | `ToastUtils.getToastGlassSurface()` |
| Toast Crystal Border | `#FFFFFF2E` (`alpha 46`) | `#00000026` (`alpha 38`) | `ToastUtils.getToastBorder()` |
| Toast Text Foreground | `#F0F2F5` | `#1E1F22` | `ToastUtils.getToastTextColor()` |
| Search Overlay Wallpaper Bg | `rgba(16,18,24,185)` | `rgba(255,255,255,210)` | `TerminalAreaController.searchOverlay` |
| Terminal Header/BottomBar Frost | CardBg with `alpha 35` | CardBg with `alpha 35` | `TerminalAreaController` |

Exact FlatLaf style declarations (`ThemeUtils`):
- **Input (`getGlassInputStyle`)**:
  - Dark: `background: #10121860; focusedBackground: #1012188C; borderColor: #FFFFFF2A; focusedBorderColor: #3574F0; arc: 6;`
  - Light: `background: #FFFFFF96; focusedBackground: #FFFFFFC8; borderColor: #00000026; focusedBorderColor: #3574F0; arc: 6;`
- **ComboBox (`getGlassComboBoxStyle`)**:
  - Dark: `background: #FFFFFF1A; focusedBackground: #FFFFFF2E; buttonBackground: #00000000; borderColor: #FFFFFF2E; focusedBorderColor: #5C98FFB8; arc: 6;`
  - Light: `background: #FFFFFFA8; focusedBackground: #FFFFFFCC; buttonBackground: #00000000; borderColor: #00000026; focusedBorderColor: #3574F0; arc: 6;`
- **DropdownSelectButton (`getGlassDropdownStyle`)**: `arc: 6; margin: 2,8,2,8; borderWidth: 1; focusWidth: 0; innerFocusWidth: 0;` with translucent white fills (`#FFFFFF1A`/`#FFFFFF2E`/`#FFFFFF40` dark; `#FFFFFFA8`/`#FFFFFFCC`/`#FFFFFFE6` light).
- **Secondary / Default Glass Button (`getGlassSecondaryButtonStyle`)**: `arc: 8; borderWidth: 1; default.borderWidth: 1;` using **dot syntax** (`default.background`, `default.hoverBackground`, `default.borderColor`, etc.).

### 1.5 Project Avatar 8-Color Deterministic Palette (`TopBarPanel.AVATAR_COLORS`)

Assigned by `Math.abs(folderName.hashCode()) % 8`:
`#5B2DCF` (Violet) · `#0D71BB` (Ocean) · `#E84B3A` (Coral) · `#1FAA55` (Emerald) · `#E67E23` (Amber) · `#C0398D` (Magenta) · `#20838D` (Teal) · `#8B44C1` (Purple).

### 1.6 Syntax Highlighting Palettes

#### Shell Script Syntax (`ShellSyntaxTheme` — CommandEditor & SFTP Editor)

| Token | Dark (IDEA Darcula/New UI) | Light (IDEA Light) |
| :--- | :--- | :--- |
| `COMMENT` | `#7A7E85` | `#8C8C8C` |
| `KEYWORD` | `#CF8E6D` | `#0033B3` |
| `BUILTIN` | `#56A8F5` | `#174AD4` |
| `STRING` | `#6AAB73` | `#067D17` |
| `VARIABLE` | `#C77DBB` | `#871094` |
| `FUNCTION_DECL` | `#FFC66D` | `#00627A` |
| `NUMBER` | `#2AACB8` | `#1750EB` |
| `OPERATOR` | `#BCBEC4` | `#080808` |
| `DEFAULT` | `#DFE1E5` | `#080808` |

#### SRE / MCP Audit Log Syntax (`LogSyntaxTheme`)

| Token | Dark | Light |
| :--- | :--- | :--- |
| `SEPARATOR` | `#4B4F57` | `#C4C7CE` |
| `TIMESTAMP` | `#6CA6B8` | `#267F99` |
| `LEVEL_INFO` | `#57C582` | `#1B8A4B` |
| `LEVEL_WARN` | `#E5A93C` | `#B86E00` |
| `LEVEL_ERROR` | `#F06464` | `#D32F2F` |
| `CATEGORY` | `#56A8F5` | `#1750EB` |
| `DURATION` | `#2AACB8` | `#007C8C` |
| `SECTION_LABEL` | `#FFC66D` | `#8A5200` |
| `META_KEY` | `#C77DBB` | `#7B2CBF` |
| `TARGET_VALUE` | `#7BC4FA` | `#0B57D0` |
| `DIM` | `#7A7E85` | `#8C8C8C` |
| `DEFAULT` | `#DFE1E5` | `#1E1F22` |

---

## 2. Geometry, Spacing & Dimension Scale

### 2.1 Border Radius Scale
| Token | Value | Usage |
| :--- | :--- | :--- |
| `DEFAULT_CARD_ARC` | `12px` | Main workspace cards (`Explorer`, `Terminal`, `SystemInfo`, `SFTP`, `CommandEditor`, etc.) & Project tabs |
| Tile Card Arc | `10px` | `TerminalTileCard`, `tiledViewContainer`, `tiledBottomBarCard` |
| `DEFAULT_COMPONENT_ARC` | `8px` | `Button.arc`, `Component.arc`, `ProgressBar.arc`, `TextComponent.arc`, `TabbedPane.tabArc`, `PopupMenu.arc`, `ToastUtils`, `searchOverlay` |
| `DEFAULT_SMALL_ARC` | `6px` | `Tree/Table/List.selectionArc`, `ScrollBar.thumbArc`, `DropdownSelectButton`, `MetricBar`, `TopBar` ProjectWidget, header mini buttons |
| `AvatarIcon.DEFAULT_ARC` | `5.5px` | `20×20` Project/Folder avatar badges |
| Tab Close Hover Rect | `4px` | Hover highlight behind tab close `X` icon (`16×16`) |

### 2.2 Layout & Chrome Dimensions

| Element | Standard | Compact Mode | Constant / Class |
| :--- | :--- | :--- | :--- |
| Default Main Window | `1280 × 1020` | — | `AppConstants.DEFAULT_WINDOW_WIDTH/HEIGHT` |
| Top Bar Height | `42px` | `42px` | `AppConstants.DEFAULT_TOP_BAR_HEIGHT` |
| macOS Traffic Lights Offset | `x=13px`, spacing `20px`, width `70px + 14px` gap | Same | `TopBarPanel` / `MacWindowUtils` |
| Left / Right Icon Rail Width | `36px` (`4px` outer inset) | `30px` (`2px` outer inset) | `FarLeftBarPanel` / `FarRightBarPanel` |
| Center Workspace Outer Margin | `EmptyBorder(0, 4, 4, 4)` | `EmptyBorder(0, 2, 2, 2)` | `MainWindow.applyCompactMode()` |
| SplitPane Divider Gutter | `4px` (`0px` when hidden) | `4px` | `MainWindow` / `ToolWindowManager` |
| Project Tab Bar Height | `28px` (gap `4px`, bottom inset `4px`) | Same | `ProjectTabBarPanel` / `MainWindow.updateSidebarTopOffset()` |
| Panel Header & Terminal Tab Height | `30px` (1px divider + `EmptyBorder(1, 8, 0, 8)`) | Same | `AppConstants.DEFAULT_HEADER_HEIGHT` |
| Tile Card Header Height | `26px` (`EmptyBorder(3, 8, 3, 6)`), card bottom pad `5px` | Same | `TerminalTileCard` |
| Bottom Status Bar Height | `24px` (right widgets `20×20px`) | `20px` | `StatusBarPanel` |
| Left / Right Drawer Default Width | `260px` | Same | `AppConstants.DEFAULT_LEFT/RIGHT_PANEL_WIDTH` |
| Bottom Drawer Default Height | `350px` (min `80px`) | Same | `AppConstants.DEFAULT_BOTTOM_PANEL_HEIGHT` |
| Dialog Title Bar Height | `34px` (`82px` macOS left pad / `16px` Win-Linux / `16px` right) | Same | `DialogTitleBarPanel` |
| Settings Dialog Dimensions | `860 × 580` (min `760 × 480`, sidebar `220px`) | Same | `SettingsDialog` |
| Standard Form Grid (Settings) | Label `130px`, Std Field `320px`, Med `200px`, Compact `140px`, H-Gap `12px`, V-Gap `10px` | Same | `SettingsDialog` |
| Scrollbar | Width `8px`, min thumb `24px`, insets `2px`, no buttons, smooth scrolling | Same | `ScrollBarUtils` |
| Sidebar Status Badge | `6px` core dot + `2px` halo (`alpha 72`), inset `4px` from top & outer edge | Same | `SideBarBadgePainter` |

### 2.3 macOS Native Translucency Baseline (`AppConstants` & `MacWindowUtils`)
- `DEFAULT_MAIN_BG_TRANSPARENCY = 1.0f` (`DEFAULT_MAIN_BG_ALPHA = 0`)
- `DEFAULT_MAC_EFFECT_VIEW_ALPHA = 0.65`
- `DEFAULT_MAC_EFFECT_VIEW_MATERIAL = 7L` (`NSVisualEffectMaterialSidebar`; `2L` = `UnderWindowBackground`)
- RootPane properties: `apple.awt.fullWindowContent=true`, `apple.awt.transparentTitleBar=true`, `apple.awt.windowTitleVisible=false`.

---

## 3. Typography System (`FontUtils`)

### 3.1 Cross-Platform Fallback Stacks
- **UI Sans-Serif (`getUIFont`)**:
  - macOS: `PingFang SC` → `.AppleSystemUIFont` → `Hiragino Sans GB` → `Helvetica Neue` → `Arial` → `SansSerif`
  - Windows: `Microsoft YaHei UI` → `Microsoft YaHei` → `Segoe UI` → `SimSun` → `SansSerif`
  - Linux: `Noto Sans CJK SC` → `Source Han Sans SC` → `WenQuanYi Micro Hei` → `WenQuanYi Zen Hei` → `DejaVu Sans` → `Ubuntu`
- **Terminal & Code Monospace (`getTerminalFont`)**:
  - macOS: `JetBrains Mono` → `SF Mono` → `Menlo` → `Monaco` → `PT Mono` → `Courier New`
  - Windows: `JetBrains Mono` → `Cascadia Mono` → `Cascadia Code` → `Consolas` → `Lucida Console`
  - Linux: `JetBrains Mono` → `DejaVu Sans Mono` → `Ubuntu Mono` → `Noto Sans Mono` → `Liberation Mono`
- **Avatar Latin Stack (`getAvatarFont`)**: `SF Pro Text` → `SF Pro Display` → `SF Pro` → `Inter` → `Helvetica Neue` → `Arial` → `Segoe UI`

### 3.2 Type Scale Hierarchy
| Role | Font Family | Weight | Size |
| :--- | :--- | :--- | :--- |
| Welcome View Tagline | UI | Plain | `14.0pt` |
| Dialog Title (`DialogTitleBarPanel`) | UI | Bold | `13.5pt` |
| TopBar Project Name / Default UI Body | UI | Bold (`13pt`) / Plain (`13pt`) | `13.0pt` |
| Terminal & Code Editor Default | Monospace | Plain | `13.0pt` |
| Section Header (`TitledSeparator`), Panel Title, Form Labels, Menu Items, Toast, Quick Command Input | UI | Bold (titles) / Plain (body) | `12.5pt` |
| Docked Header Title (`Explorer`), Tab Labels, Dropdown Button, Dialog Badge, IP Monospace | UI / Mono | Bold (active) / Plain | `12.0pt` |
| Table Cells & Headers (`RoundedSelectionTable`), Form Descriptions, Tile Index, Serial Strip, Trailing Unit | UI | Bold (headers) / Plain | `11.5pt` |
| Status Bar Text, Key-Value Tags (`IP`) | UI | Plain / Bold | `11.0pt` |
| MetricBar Percent & Detail, Micro Action Buttons | Mono / UI | Bold / Plain | `10.5pt` |
| Popup Menu Section Headers (`OPENED PROJECTS`, `ALL PROJECTS`) | UI | Bold | `10.0pt` |

---

## 4. SVG Iconography (`AppIcons` & `IconUtils`)

- **60 distinct vector SVGs** under `src/main/resources/icon/`, organized into **6 categories**:
  1. `NAVIGATION` (`app`, `arrange`, `more-vertical`, `notice`, `notice-active`, `setting`, `window`, `minimize`, `mdi--minimize`)
  2. `TERMINAL_OPS` (`terminal`, `shell-solid`, `file-type-shell`, `computer`, `boxicons--computer`, `ubuntu`, `ai`, `key`, `shield-key`, `playbook`, `container`, `flash`)
  3. `FILE_SFTP` (`folder`, `material-symbols--folder-outline`, `folder-and-script`, `file`, `mdi--file-outline`, `mdi-light--file`, `jar`, `yaml`, `sftp`, `upload`, `download`, `transmission`, `transmission-upload`)
  4. `ACTION_EDIT` (`add-rounded`, `minus`, `close-rounded`, `edit`, `format`, `search`, `case`, `refresh`, `eye`, `eye-close`, `mage--tag-minus-fill`)
  5. `GIT_SYNC` (`git`, `git-commit`, `diff`, `rollback`)
  6. `MEDIA_ARROW` (`arrow`, `arrow-up`, `arrow-down`, `chevron-down`, `switch-left-rounded`, `switch-right-rounded`, `record`, `play`, `pause`, `stop`, `hollow--circle`)
- **7 Standardized Sizes**: `SIZE_BADGE=11`, `SIZE_TINY=12`, `SIZE_TAB=13`, `SIZE_SMALL=14`, `SIZE_MEDIUM=16`, `SIZE_LARGE=20`, `SIZE_XLARGE=24`.
- **Aspect-Preserving Rotation**: `AppIcons.ARROW` has a `12:24` (`1:2`) viewBox; always rotate via `AppIcons.ARROW.getRotated(angle, size)` so `IconUtils` preserves `1:2` proportions without distortion.
- **LRU Cache & Warmup**: `IconUtils` maintains a 512-entry LRU cache and supports background DOM pre-parsing (`IconUtils.warmupIcon`).
