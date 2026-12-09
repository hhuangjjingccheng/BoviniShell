---
name: macos-traffic-lights-centering
description: >-
  Complete macOS traffic-light (close/minimize/zoom) vertical centering, transparent titlebar alignment,
  NSTitlebarView layout swizzling, and native Spaces fullscreen custom button architecture for Java Swing + FlatLaf apps.
  Use this skill whenever implementing, adjusting, debugging, or reviewing macOS window/dialog titlebar heights,
  traffic-light positioning, fullWindowContent spacing, fullscreen button rendering, or MacWindowUtils/DialogTitleBarPanel integration.
---

# macOS Traffic-Light Centering & Titlebar Alignment Guide

BoviniShell achieves zero-jitter, mathematically & optically centered macOS traffic lights (red/yellow/green window controls) across **three window contexts** by combining Swing `JRootPane` transparent-titlebar properties with JNA + Objective-C Runtime (`AppKit`) layout swizzling and custom fullscreen vector rendering.

For low-level Objective-C Runtime signatures, JNA `Structure.ByValue` bindings, and exact `BoviniFSButtonsView` drawing coordinates, read [AppKit & JNA Implementation Internals](./references/appkit-jna-internals.md). (For main-window `TopBarPanel` widgets, double-click zoom/fill, and `NSVisualEffectView` frosted-glass top chrome operations, see the `bovinishell-topbar-operations` skill.)

---

## 1. The Three Positioning Modes & Exact Geometry

### Mode A: Main Window — Windowed Mode (`42px` TopBar)
- **Files**: `MainWindow.java`, `TopBarPanel.java`, `MacWindowUtils.java`
- **RootPane Setup**:
  ```java
  getRootPane().putClientProperty("apple.awt.fullWindowContent", true);
  getRootPane().putClientProperty("apple.awt.transparentTitleBar", true);
  getRootPane().putClientProperty("apple.awt.windowTitleVisible", false);
  MacWindowUtils.applyTrafficLightsOffset(this, 2);
  ```
- **Swing Safe-Area Clearance (`TopBarPanel`)**:
  - Top bar height: `42px` (`AppConstants.DEFAULT_TOP_BAR_HEIGHT`).
  - Left struts: `TRAFFIC_LIGHTS_WIDTH (70px)` + `AVATAR_GAP_WIDTH (14px)` = **`84px`** total before `ProjectWidget`.
  - Keep both struts permanently visible (`updateMacPadding` never collapses them) so entering/exiting fullscreen causes zero horizontal layout jump.
- **Native Button Coordinates (`repositionButtonsInTitlebarView`)**:
  - Horizontal X: `x = 13.0`, `33.0`, `53.0` (`DEFAULT_FIRST_BUTTON_X = 13.0`, `DEFAULT_BUTTON_SPACING = 20.0`).
  - Vertical Y (`DEFAULT_TITLEBAR_BASE_Y = 7.0`, `offsetY = 2.0`):
    - Flipped view (`isFlipped == true`): `targetY = 7.0 + offsetY` (`9.0pt`)
    - Non-flipped view (`isFlipped == false`): `targetY = 7.0 - offsetY` (`5.0pt`)

### Mode B: Main Window — Native Spaces Fullscreen (`42px` TopBar)
- **Problem**: macOS native Spaces fullscreen hides `NSTitlebarView` and drops down an opaque `NSToolbarFullScreenWindow` black strip on top-edge hover, obscuring `TopBarPanel`.
- **Solution (IntelliJ IDEA Architecture)**:
  1. **Subclass-Isolated Suppression**: Attach no-op overrides to `NSToolbarFullScreenWindow` via `class_addMethod` (never mutate `NSWindow` superclass!) so the black drop-down strip never appears.
  2. **Embedded Vector Controls (`BoviniFSButtonsView`)**: Dynamically register an `NSView` subclass mounted directly on `contentView` at `zPosition = 1000.0` with `autoresizingMask = 12L` (`NSViewMinYMargin | NSViewMaxXMargin`).
  3. **Exact Centering Math** (AppKit bottom-up coordinates inside `42px` top bar, vertical center = `21px` from top):
     - Container frame: `x = 9.0`, `y = contentHeight - 32.0`, `width = 62.0`, `height = 22.0` → vertical span `[contentHeight - 32, contentHeight - 10]`, midpoint = `contentHeight - 21` (**exact 21px top centerline**).
     - Inner 12px circles at local `y = 5.0` (`(22 - 12) / 2`), local `x = 4.0, 24.0, 44.0` → window-space X = `13.0, 33.0, 53.0` (pixel-identical to windowed mode).
  4. **Zero-Lag Lifecycle Sync**: `NSNotificationCenter` observer (`BoviniFSObserver`) installs `BoviniFSButtonsView` on `NSWindowDidEnterFullScreenNotification` and **synchronously** removes it on Thread 0 during `NSWindowWillExitFullScreenNotification` / `NSWindowDidExitFullScreenNotification` (and immediately before `toggleFullScreen:` on green-button click).

### Mode C: Dialogs & Standalone Windows (`34px` TitleBar)
- **Files**: `DialogTitleBarPanel.java`, `MacWindowUtils.java`, `DialogWallpaperSupport.java`
- **Integration Call**:
  ```java
  // For JDialog:
  MacWindowUtils.applyDialogTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT); // 34px
  // For standalone JFrame (e.g., ServerDetailDialog):
  MacWindowUtils.applyStandaloneWindowTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT);
  ```
- **Swing Titlebar Symmetry (`DialogTitleBarPanel`)**:
  - Height: **`34px`** (`DEFAULT_HEIGHT = 34`).
  - Horizontal padding: macOS **`82px`** (`13px` origin + `54px` 3-button span + `15px` breathing room); Windows/Linux **`16px`**; right **`16px`**.
  - Vertical symmetry: `CompoundBorder(dynamic 1px bottom hairline, EmptyBorder(0, leftPad, 0, 16))` + `GridBagLayout` centering title/icon/badge cleanly on `y = 16.5–17px`.
  - **No Double-Drag Flicker**: Skip manual Swing `setLocation()` drag listeners whenever `MacWindowUtils.isMac() && isDecoratedWindow(hostWindow)` because AppKit already handles 120Hz hardware dragging on transparent titlebars.
- **Mathematical + Optical Centering Formula (`repositionButtonsInTitlebarView`)**:
  - Standard macOS button frame is `14×14pt` (visible colored dot is `12×12pt` with `1pt` padding).
  - Theoretical top margin: `targetTopMargin = (titleBarHeight - 14.0) / 2.0` (`10.0pt` for `34px`).
  - **1.0pt Upward Optical Correction (`opticalOffset = 1.0`)**: Compensates for (a) 1pt button-frame inner padding, (b) CJK/Latin font baseline visual center sitting ~1pt above frame center, and (c) the 1px bottom divider leaving a `33px` content band.
  - Final Y:
    - `isFlipped == true`: `targetY = Math.max(0.0, targetTopMargin - 1.0)` → `9.0pt`
    - `isFlipped == false`: `targetY = Math.max(0.0, tbHeight - targetTopMargin - 14.0 + 1.0)`
- **Automatic Global Injection (`DialogWallpaperSupport`)**:
  - Global AWT listener automatically calls `applyDialogTrafficLights(dialog, 34)` on `WINDOW_OPENED` and injects `DialogTitleBarPanel` into standard `JOptionPane`, `JFileChooser`, and `JColorChooser` dialogs.
  - Even when attached **after** peer creation, `triggerStandaloneWindowAdjustment` enforces `styleMask |= (1L << 15)` (`NSWindowStyleMaskFullSizeContentView`), `setTitlebarAppearsTransparent:YES`, and `setTitleVisibility:1L`.

---

## 2. How to Apply to a New Window or Dialog

### Checklist for a New `JDialog` or Standalone `JFrame`
1. **Set a non-empty window title** (`super(owner, title, modal)` or `setTitle(...)`) BEFORE showing—`MacWindowUtils.findNSWindowPointer(window)` uses exact title matching to bind the `NSWindow` even before first paint.
2. **Add `DialogTitleBarPanel`** at `BorderLayout.NORTH` (`new DialogTitleBarPanel(this, title, icon)`).
3. **Call the centering API** during initialization:
   - `MacWindowUtils.applyDialogTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT)` for `JDialog`
   - `MacWindowUtils.applyStandaloneWindowTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT)` for standalone `JFrame`
4. **Custom titlebar height** (if not `34px`): Pass your exact `titleBarHeight` (in pt/px) to `applyStandaloneWindowTrafficLights(window, customHeight)` and match your panel's `preferredSize.height` + macOS left padding (`>= 82px`, or `>= 84px` for `42px` main bar).
5. **Do NOT manually drag decorated macOS windows** via Swing `MouseMotionListener`—rely on `DialogTitleBarPanel` or native AppKit drag.

---

## 3. Critical Engineering Redlines (AppKit & JNA Safety)

Violating any of these rules causes JVM `SIGSEGV`, frozen startup, layout infinite loops, or visual jitter:

1. **Zero-Jitter Frame Sync**: Always position buttons inside the swizzled `-[NSTitlebarView layout]` hook (immediately after calling `originalLayoutImp`), NOT solely from Swing timers. Debounce Swing `componentResized` direct fallback adjustments to `120ms`.
2. **0.2pt Epsilon Anti-Oscillation Guard**: In `callSetFrameOrigin`, compare `currentFrame.x`/`y` against target `x`/`y`; if both deltas `< 0.2`, **return early** without calling `setFrameOrigin:`. Unconditional `setFrameOrigin:` inside `layout` triggers recursive `needsLayout` cascades.
3. **Retain Strong References to GCD Callbacks**: Never pass an unretained lambda to `LibDispatch.dispatch_async_f`. Store callbacks in `ACTIVE_DISPATCH_CALLBACKS` (`ConcurrentHashMap.newKeySet()`) and remove in `finally`, preventing GC from freeing the JNA closure before AppKit Thread 0 runs (`SIGSEGV`).
4. **Never Swizzle `NSWindow` Superclass for Toolbar Suppression**: `NSToolbarFullScreenWindow` inherits `orderFront:` / `makeKeyAndOrderFront:` / `orderWindow:relativeTo:` from `NSWindow`. Always use `class_addMethod` on `NSToolbarFullScreenWindow` first; calling `method_setImplementation` directly would neuter `NSWindow` globally and prevent every app window from showing.
5. **Independent Null-Safe Per-Button Positioning**: Dialogs may lack minimize or zoom buttons (`standardWindowButton:` returns `null`). Set `translatesAutoresizingMaskIntoConstraints = YES` and `setFrameOrigin:` independently for each non-null button (`0`, `1`, `2`).
6. **Memory Cleanup on Close**: `applyStandaloneWindowTrafficLights` registers a `windowClosed` listener that removes both `window` from `javaWindowTargetYMap` and `winPtr` from `windowTargetYMap`, then unregisters itself.
7. **Cross-Platform & Headless Safety**: Guard every native call with `IS_MAC && nativeInitialized`, and never call AppKit APIs outside Thread 0 (`dispatchOnMainQueue`).

---

## 4. Verification Procedure

1. Run unit & integration tests covering titlebar geometry, drag-listener guards, and RootPane properties:
   ```bash
   ./mvnw test -Dtest=DialogTitleBarPanelTest,SettingsDialogTest,NewSessionDialogTest
   ```
2. On macOS, visually verify all 4 states:
   - **Main Window (Windowed)**: Traffic lights sit horizontally at `x = 13, 33, 53` and vertically centered in the `42px` `TopBarPanel` with zero jitter during live window resize and `zoom:`.
   - **Main Window (Spaces Fullscreen)**: No black dropdown toolbar appears on top hover; `BoviniFSButtonsView` renders at exact `21px` centerline with hover `X` and `⤢` glyphs; clicking green exits fullscreen cleanly with 0ms button ghosting.
   - **Dialogs (`SettingsDialog`, `NewSessionDialog`, `JOptionPane`)**: Traffic lights align optically with the `13.5pt` bold title text inside the `34px` `DialogTitleBarPanel`, no dark native titlebar band appears, and dragging the titlebar is smooth without flicker.
   - **Theme Live Switch**: Toggling Dark ↔ Light updates `NSAppearance` (`NSAppearanceNameDarkAqua` / `NSAppearanceNameAqua`) without shifting button positions.
