# BoviniShell Component Library, Popover Governance & Interaction Patterns

Detailed architectural reference for building consistent UI components, dialogs, overlays, and interactions across BoviniShell.

---

## 1. Core Reusable UI Primitives (`com.jgl.bovinishell.ui.components`)

| Component | Purpose & Visual Anatomy | Key APIs & Styling Rules |
| :--- | :--- | :--- |
| **`RoundedCardPanel`** | Base container for every floating workspace panel and card. Paints dual-layer drop shadow, elevated surface, 1px dark rim highlight, optional wallpaper, and **strictly clips all children** via `paintChildren` (`RoundRectangle2D`). | Default `arc = 12` (`setArc(10)` for tiles). Override `paintComponent` to call `paintComponentWithWallpaper(g, AreaType.XXX)`. Always `setOpaque(false)`. |
| **`DialogTitleBarPanel`** | Unified `34px` dialog titlebar. Left pad `82px` (macOS traffic-light clearance) / `16px` (Win/Linux); right pad `16px`. Dynamic 1px bottom divider (`ThemeUtils.createDynamicMatteBorder`). Supports leading icon, `13.5pt` bold title, muted `12pt` badge (e.g. `(3)`), and trailing slot. | Implements `ThemeRefreshable`. Automatically disables manual Swing drag on decorated macOS windows so AppKit 120Hz native dragging never jitters. |
| **`DropdownSelectButton<T>`** | Replacement for raw `JComboBox` that eliminates mismatched native blue popups. Uses `JPopupMenu` + `JCheckBoxMenuItem`, `11px` rotated chevron, optional trailing unit text (`"秒"`, `"ms"`), and configurable popup direction (`UP`, `DOWN`, `AUTO`). | Call `applyGlassStyle(boolean)` for Scheme A wallpaper adaptation; default style binds `$TextField.background` and `$Component.borderColor` with `arc: 6`. |
| **`RoundedSelectionTable`** | Modern gridless `JTable` (`26px` row height, zero horizontal/vertical lines, `11.5pt` text). Paints custom `6px` rounded selection pills (`x+2, y+1, w-4, h-2`) with `ThemeUtils.getSelectionBackground()`. Installs transparent header with `11.5pt` bold muted labels and subtle column/bottom hairlines. | Preferred base class for file lists, key tables, port forwards, and monitoring tables. |
| **`MetricBar`** | `18px`-tall capsule progress gauge (`arc = 6px`). Track uses `rgba(255,255,255,20)` (dark) / `rgba(0,0,0,16)` (light). Auto-colors by load threshold: `<60%` Success, `60–79%` Warning, `≥80%` Danger. Left bold `10.5pt` white percentage; right `10.5pt` detail text (`1 GB / 1.6 GB`) auto-hides on narrow widths. | Update via `updateMetrics(value, percentText, detailText)`. |
| **`TitledSeparator`** | IDEA-style section divider (`top=12px, bottom=8px` padding). Left `12.5pt` bold label + `10px` gap + vertically centered 1px `getHeaderSeparatorColor()` hairline extending to right edge. | Use to structure settings pages and complex modal forms. |
| **`TerminalTileCard`** | Independent `10px`-arc `RoundedCardPanel` for multi-terminal tiled view. `26px` header (`index + OS icon + title + hover close X`) + `5px` bottom padding so terminal viewport never clips bottom rounded corners. Active card highlights OS icon in `#3574F0`. | Supports `HeaderDragListener` for drag-and-drop card reordering inside `TiledTerminalPanel`. |
| **`SideBarBadgePainter`** | Paints pixel-symmetric `6px` status dots with `2px` soft glow halo (`alpha 72`) at `4px` inset from top & outer edge (`TOP_LEFT` on left rail, `TOP_RIGHT` on right rail). | Used on `FarLeftBarPanel` (`CloudSync`) and `FarRightBarPanel` (`Notification`). |
| **`AvatarIcon`** | `20×20` rounded badge (`arc = 5.5px`), pre-rendered as 2× Retina `TYPE_INT_ARGB_PRE` bitmap with `GlyphVector` visual centering (`1 char = 11.5pt`, `2 chars = 10.2pt`, `3+ chars = 8.5pt` bold Latin font). | Call `warmup()` off-EDT to avoid CoreText cold-start stutter. |
| **`ToastUtils`** | Non-blocking glass notification bubble (`arc = 8px`, `EmptyBorder(6, 14, 6, 14)`) mounted on `JLayeredPane.POPUP_LAYER` centered horizontally at `max(60, 15% height)`, auto-dismissed after `2200ms`. Supports `INFO`, `SUCCESS`, `WARNING`, `ERROR` and `AreaType.FLOATING_POPOVER` wallpaper. | Call `ToastUtils.showToast/showSuccess/showWarning/showError`. |
| **`IdeaScrollBarUI` & `ScrollBarUtils`** | `8px` transparent-track overlay scrollbar with `6px` rounded pill thumb (`alpha 38` normal / `75` hover / `115` pressed), zero arrow buttons, `16px` unit increment, smooth scrolling. | Always call `ScrollBarUtils.applyIdeaScrollBar(sp)` or `applyIdeaScrollBarRecursively(root)`. |
| **`WrapLayout`** | FlowLayout subclass that correctly recalculates preferred height when child pills/chips wrap onto multiple lines inside `JScrollPane`. | Used for script tag badges in `CommandEditorPanel` and chip groups. |
| **`AlignedSliderUI` / `FileBrowserTableSupport` / `FileNameFuzzySearchSupport` / `ImageHoverPreviewSupport`** | Specialized helpers for aligned slider tracks, SFTP/local file browser table columns, inline fuzzy filename search overlay, and wallpaper file chooser live side-preview. | Reuse instead of re-implementing custom file/media helpers. |

---

## 2. Five-Level Dialog & Popover Governance (`DialogWallpaperSupport`)

Every popup surface in BoviniShell belongs to one of **5 standardized categories** mapped to 3 wallpaper areas:

| Category | Swing Surface | Wallpaper `AreaType` | Examples |
| :--- | :--- | :--- | :--- |
| **`MODAL_WINDOW`** | `JDialog` | `DIALOG` | `SettingsDialog`, `NewSessionDialog`, `ServerDetailDialog`, `AboutDialog`, `AiDiagnosticDialog`, `SessionReplayDialog`, `HostKeyMismatchDialog`, `McpApprovalDialog`, `GitCommitDialog`, `GitDiffDialog`, `CloudSyncConflictDialog`, `PortForwardDialog`, `KeyEditDialog`, `FilePermissionDialog`, `SftpBatchDeleteDialog`, `FolderTransferDetailDialog`, `PlaybookStepEditDialog`, `ExceptionDialog`, `NewRunbookDialog` |
| **`FLOATING_POPOVER`** | `JWindow` / Popover | `FLOATING_POPOVER` | `TransferProgressPopup`, `TerminalHistoryPopover`, `DropdownSelectPopover`, `ToastUtils` |
| **`CONTEXT_MENU`** | `JPopupMenu` | `POPUP_MENU` | `WallpaperPopupMenuUI` globally handles TopBar menus, Project selector, SFTP upload/local/remote menus, Explorer tree menu, Terminal tab/viewport menus, CommandEditor menus, Transfer row menus |
| **`QUICK_PROMPT`** | `JOptionPane` | `DIALOG` | Confirmations (exit/delete/import) and single-line inputs (rename/new folder) |
| **`SYSTEM_CHOOSER`** | `JFileChooser` / `JColorChooser` | `DIALOG` | Wallpaper chooser with live right-hand preview (`ImageHoverPreviewSupport`), key/file pickers |

### Settings Dialog Architecture (`SettingsDialog`)
- **Master-Detail Split**: `220px` left sidebar (real-time filter `JTextField` + category `JTree`) + right panel (dynamic Breadcrumb header + `CardLayout` with 13 cards + bottom footer bar: `Reset Defaults` on left, `Cancel / Apply / OK` on right).
- **13 Settings Cards**: `Appearance`, `Area Wallpapers` (ordered intuitively Left `EXPLORER` → Center `TERMINAL` → Right `SYSTEM_INFO` → Bottom `SFTP`), `Dialog Wallpaper`, `System General`, `Keymap`, `Terminal Display`, `Terminal Connection`, `Java Runtime`, `Script Editor`, `MCP Server`, `Cloud Sync`, `Import/Export`, `About`.

---

## 3. Seven-Area Wallpaper & GPU Cache Pipeline (`AreaWallpaperRenderer`)

Supported independent `AreaType` regions:
1. `TERMINAL` (max dim `2560px`) — covers Welcome view, Terminal tabs, Terminal viewport, Scrollbar, Quick Command Bar, and Tiled container.
2. `EXPLORER` (max dim `1440px`) — Left Explorer & CloudSync drawers.
3. `SYSTEM_INFO` (max dim `1440px`) — Right SystemInfo, Notification, KeyManager, McpMonitor, Playbook, KnowledgeBase drawers.
4. `SFTP` (max dim `2560px`) — Bottom SFTP Dual-Pane, CommandEditor, and GitLog drawers.
5. `DIALOG` (max dim `2560px`) — All `JDialog`, `JOptionPane`, `JFileChooser`.
6. `POPUP_MENU` (max dim `800px`) — All `JPopupMenu` instances via `WallpaperPopupMenuUI`.
7. `FLOATING_POPOVER` (max dim `800px`) — `TransferProgressPopup`, `ToastUtils`, dropdown popovers.

**Rendering Performance Contract**:
- **L1 Cache** (`capacity = 8`): Decoded `TYPE_INT_ARGB_PRE` textures shared across areas.
- **L2 Cache** (`capacity = 10`, `SoftReference`): Pre-scaled, rounded-clipped, opacity-composited Retina frames keyed by `(areaType, path, pixelW, pixelH, logicW, logicH, arc, isDark, opacity, style, baseBgRgb)`.
- **Resize Debounce**: Skips L2 allocation during live window/divider dragging and draws directly from GPU texture until geometry settles.

---

## 4. Signature Interaction Micro-Specs

1. **Immersive Terminal Maximize (IDEA Pattern)**: Double-clicking the terminal tab strip (`y <= 30px`) or tile header posts `ToggleTerminalMaximizeEvent`. `ToolWindowManager` snapshots active Left/Right/Bottom windows and collapses all of them; double-clicking again restores the exact snapshot and saved divider sizes.
2. **Hover-Reveal Controls**:
   - `ProjectTabBarPanel`: Close `X` is visible on the selected tab, hidden on unselected tabs until hovered; circular/rounded `4px` shadow appears only when hovering directly over `X`. Middle-click closes tab.
   - `ExplorerPanel`: Inline `20×20` edit icon renders only on the currently hovered session tree row (`8px` right margin).
3. **Notification Badge Priority (`FarRightBarPanel`)**: If Notification drawer is open, incoming notifications auto-read (no badge). Otherwise `ERROR` sets `Bovini.danger` (red) and locks priority over `INFO/SUCCESS/WARNING` (`Bovini.success`, green) until the drawer is opened.
4. **CloudSync Unconfigured Guard (`FarLeftBarPanel`)**: Clicking `Commit` or `GitLog` when CloudSync is unconfigured intercepts opening and prompts to jump straight to `SettingsDialog(CARD_CLOUD_SYNC)`.
5. **Terminal Overlays**:
   - **Search Overlay**: Floats at `x = w - sw - 16`, `y = 30 + 8`, width `clamp(pref, 340, w - 32)`, height `32px`; `Esc` dismisses.
   - **AI Diagnostic Capsule (`TerminalAiDiagnosticBadge`)**: Overlay pill on error pattern match with 15-second auto-dismiss timer; clicking launches `AiDiagnosticDialog`.
   - **Double-Ctrl Quick Bar (`ShortcutManager`)**: Clean double-tap `Ctrl` (within `350ms`, no intervening chords) toggles/focuses the bottom quick command bar without hijacking POSIX `Ctrl+C/D/F/L/R/W` inside interactive TTYs.
6. **Popup Reopen Guard (`PopupMenuUtils`)**: Clicking an already-open dropdown's trigger button closes the menu cleanly instead of closing-and-reopening it (`PopupMenuUtils.installToggleListener` + `shouldBlockPopupReopen`).
7. **Cold-Start Zero-Stutter Prewarming (`TopBarPanel`)**: Background daemon preloads Pinyin dictionary, 2× `AvatarIcon` bitmaps, and common SVG DOMs; first idle EDT frame prewarms `JPopupMenu` and macOS `HeavyWeightWindow` pool offscreen (`-10000, -10000`).
