# macOS Traffic Lights: AppKit & JNA Implementation Internals

Exact low-level implementation details extracted from `MacWindowUtils.java`, `DialogTitleBarPanel.java`, `TopBarPanel.java`, and `DialogWallpaperSupport.java`.

---

## 1. JNA Native Bridges & ABI-Safe Value Structs

macOS ARM64 (Apple Silicon) and x86_64 pass `NSPoint` and `NSRect` **by value** in registers/stack. Declare typed JNA interfaces and `Structure.ByValue` structs rather than generic `Function.invoke` for struct-bearing selectors:

```java
public interface LibDispatch extends Library {
    LibDispatch INSTANCE = Native.load("System", LibDispatch.class);
    void dispatch_async_f(Pointer queue, Pointer context, DispatchCallback work);
    interface DispatchCallback extends Callback {
        void callback(Pointer context);
    }
}

public interface MacAppKitBridge extends Library {
    MacAppKitBridge INSTANCE = Native.load("objc", MacAppKitBridge.class);
    void objc_msgSend(Pointer receiver, Pointer selector, NSPointStruct point);
    Pointer objc_msgSend(Pointer receiver, Pointer selector, NSRectStruct rect);
    Pointer objc_msgSend(Pointer receiver, Pointer selector, NSRectStruct rect, long options, Pointer owner, Pointer userInfo);
    NSRectStruct objc_msgSend(Pointer receiver, Pointer selector);
}

@Structure.FieldOrder({"x", "y"})
public static class NSPointStruct extends Structure implements Structure.ByValue {
    public double x, y;
}

@Structure.FieldOrder({"x", "y", "width", "height"})
public static class NSRectStruct extends Structure implements Structure.ByValue {
    public double x, y, width, height;
}
```

### GCD Main-Queue Safe Dispatch (Anti-SIGSEGV Closure Pinning)
```java
private static final Set<LibDispatch.DispatchCallback> ACTIVE_DISPATCH_CALLBACKS = ConcurrentHashMap.newKeySet();

private static void dispatchOnMainQueue(LibDispatch.DispatchCallback work) {
    Pointer q = NativeLibrary.getInstance("System").getGlobalVariableAddress("_dispatch_main_q");
    LibDispatch.DispatchCallback[] holder = new LibDispatch.DispatchCallback[1];
    holder[0] = context -> {
        try {
            work.callback(context);
        } finally {
            ACTIVE_DISPATCH_CALLBACKS.remove(holder[0]);
        }
    };
    ACTIVE_DISPATCH_CALLBACKS.add(holder[0]);
    LibDispatch.INSTANCE.dispatch_async_f(q, null, holder[0]);
}
```

---

## 2. `NSTitlebarView` Layout Swizzling & Coordinate Math

### Swizzle Hook (`installTitlebarLayoutSwizzle`)
1. Lookup class `NSTitlebarView` via `objc_getClass`.
2. Lookup `layout` method via `class_getInstanceMethod(titlebarCls, sel_registerName("layout"))`.
3. Save `originalLayoutImp = method_getImplementation(layoutMethod)`.
4. Retain `swizzledLayoutCallback` in a static field so GC never collects it:
   ```java
   swizzledLayoutCallback = (self, op) -> {
       Function.getFunction(originalLayoutImp).invoke(void.class, new Object[]{self, op});
       repositionButtonsInTitlebarView(self);
   };
   method_setImplementation.invoke(Pointer.class, new Object[]{layoutMethod, swizzledLayoutCallback});
   ```

### Button Indices & Constants
| Constant | Value | Meaning |
| :--- | :--- | :--- |
| `BUTTON_CLOSE_INDEX` | `0` | `NSWindowCloseButton` (Red) |
| `BUTTON_MINIATURIZE_INDEX` | `1` | `NSWindowMiniaturizeButton` (Yellow) |
| `BUTTON_ZOOM_INDEX` | `2` | `NSWindowZoomButton` (Green) |
| `DEFAULT_FIRST_BUTTON_X` | `13.0` | Leftmost button X origin (pt) |
| `DEFAULT_BUTTON_SPACING` | `20.0` | Center-to-center horizontal step (14pt frame + 6pt gap) |
| `DEFAULT_TITLEBAR_BASE_Y` | `7.0` | Default AppKit titlebar base Y for main window |
| Button frame diameter | `14.0` | Native `NSButton` frame (`12×12pt` colored circle + `1pt` padding) |
| Optical correction | `1.0` | Upward visual shift (pt) for dialog titlebars |

### Vertical Alignment Equations (`repositionButtonsInTitlebarView`)
1. Read `isFlipped = [titlebarView isFlipped]` (byte != 0) and `tbHeight = [titlebarView frame].size.height` (fallback `32.0`).
2. **If Main Window (`windowPtr.equals(cachedMainWindowPtr)`)**:
   ```java
   targetY = isFlipped
           ? (DEFAULT_TITLEBAR_BASE_Y + currentOffsetY)   // 7.0 + 2.0 = 9.0
           : (DEFAULT_TITLEBAR_BASE_Y - currentOffsetY);  // 7.0 - 2.0 = 5.0
   ```
3. **If Dialog / Standalone Window**:
   ```java
   double targetTopMargin = windowTargetYMap.getOrDefault(windowPtr, 10.0); // (titleBarHeight - 14.0) / 2.0
   double opticalOffset = 1.0;
   targetY = isFlipped
           ? Math.max(0.0, targetTopMargin - opticalOffset)
           : Math.max(0.0, tbHeight - targetTopMargin - 14.0 + opticalOffset);
   ```
4. For each non-null button (`closeBtn`, `minBtn`, `zoomBtn`):
   - `[btn setTranslatesAutoresizingMaskIntoConstraints:YES]`
   - `callSetFrameOrigin(btn, sel_setFrameOrigin, x, targetY)` — checks `|cur.x - x| < 0.2 && |cur.y - y| < 0.2` before invoking `setFrameOrigin:` to prevent layout recursion.

### Late-Peer Dialog Style Mask Enforcement (`triggerStandaloneWindowAdjustment`)
When `applyStandaloneWindowTrafficLights` attaches after a dialog's native peer already exists (such as `JOptionPane`), enforce full-size content view natively on Thread 0:
- `NSWindowStyleMaskFullSizeContentView` = `1L << 15` (`32768`)
- `[win setStyleMask:(mask | (1L << 15))]`
- `[win setTitlebarAppearsTransparent:YES]`
- `[win setTitleVisibility:1L]` (`NSWindowTitleHidden`)

---

## 3. Native Spaces Fullscreen Controls (`BoviniFSButtonsView`)

### A. Subclass-Isolated `NSToolbarFullScreenWindow` Suppression
Override these selectors **strictly on `NSToolbarFullScreenWindow`** using `class_addMethod` first (falling back to `method_setImplementation` only if `class_addMethod` returns `false`):
- `orderWindow:relativeTo:` (`"v32@0:8q16q24"`) → no-op
- `makeKeyAndOrderFront:` (`"v24@0:8@16"`) → no-op
- `orderFront:` (`"v24@0:8@16"`) → no-op
- `_effectiveTitlebarAlphaValue` (`"d16@0:8"`) → `0.0`
- `setAlphaValue:` (`"v24@0:8d16"`) → no-op

Also proactively sweep `[NSApp windows]` via `hideToolbarFullScreenWindows()` at `0ms, 150ms, 400ms, 800ms` after entering fullscreen: for any `isKindOfClass:NSToolbarFullScreenWindow`, hide `contentView`, set `alphaValue = 0.0`, and set `ignoresMouseEvents = YES`.

### B. Dynamic ObjC Class Registration (`BoviniFSButtonsView : NSView`)
Methods attached via `class_addMethod`:
- `drawRect:` (`"v@:{CGRect={CGPoint=dd}{CGSize=dd}}"`)
- `mouseEntered:` (`"v@:@"`) → `fsButtonsHovered = true; [self setNeedsDisplay:YES]`
- `mouseExited:` (`"v@:@"`) → `fsButtonsHovered = false; [self setNeedsDisplay:YES]`
- `mouseDown:` (`"v@:@"`) → hit-test `MouseInfo.getPointerInfo().getLocation().x`:
  - `screenX < 30`: close (`MainWindow.handleWindowClosing()` / `window.dispose()`)
  - `screenX >= 46`: synchronously `removeFullScreenButtons(win)` then `[win toggleFullScreen:nil]`

### C. Vector Geometry & Colors (`fsDrawRectCallback`)
- **View Frame** inside `contentView`: `x = 9.0`, `y = contentHeight - 32.0`, `w = 62.0`, `h = 22.0`.
- **Layer & Mask**: `autoresizingMask = 12L` (`NSViewMinYMargin(8) | NSViewMaxXMargin(4)`), `wantsLayer = YES`, `layer.zPosition = 1000.0`.
- **Tracking Area**: `NSTrackingArea` covering `(0, 0, 62, 22)` with `0x01 | 0x02 | 0x80 | 0x200` (`MouseEnteredAndExited | MouseMoved | ActiveAlways | InVisibleRect`).
- **Circles** (`size = 12.0`, `y = 5.0`):
  - Close (`x = 4.0`): fill `sRGB(255, 95, 87, 1.0)` `#FF5F57`, 0.5pt border `sRGB(224, 68, 62, 0.6)`, hover `X` stroke `1.2pt` `sRGB(77, 0, 0, 0.7)` from `(x+3.5, y+3.5)` to `(x+8.5, y+8.5)` and cross.
  - Miniaturize (`x = 24.0`): disabled fill `sRGB(78, 80, 82, 1.0)` `#4E5052`.
  - Zoom (`x = 44.0`): fill `sRGB(40, 200, 64, 1.0)` `#28C840`, 0.5pt border `sRGB(27, 172, 44, 0.6)`, hover inward double triangles `⤢` in `sRGB(0, 69, 0, 0.75)`.

### D. Deterministic Removal Sequence (`removeFullScreenButtons`)
Under `MAC_LOCK`:
1. `[view setHidden:YES]` (immediate 0ms cut from render pipeline)
2. `[view.layer removeFromSuperlayer]`
3. Iterate `[view trackingAreas]` in reverse and call `[view removeTrackingArea:ta]`
4. `[view removeFromSuperview]`
5. Reset `fullScreenButtonsView = null; fsButtonsHovered = false;`

---

## 4. `NSWindow` Pointer Resolution (`findNSWindowPointer`)

Resolution priority across `[NSApp windows]`:
1. Skip system helper windows whose `className` contains `"FullScreen"` or `"Detection"`.
2. **Exact Title Match** (`[win title].UTF8String` equals Java `Frame/Dialog.getTitle()`): returns immediately even if `isVisible == NO`, enabling zero-flash setup during `addNotify()`.
3. Skip invisible windows if `count > 1`.
4. Track `firstVisible` and `nonMainCandidate` (`!win.equals(cachedMainWindowPtr)`).
5. Return `nonMainCandidate` for non-main windows / `Dialog` instances, else `firstVisible`.

---

## 5. Early Startup Warmup & Lifecycle Hooks

- **Main Window Warmup (`scheduleEarlyTranslucencyWarmup`)**: Re-applies `enableWindowTranslucency` + `adjustWindowButtonsDirectly` + Swing repaint at `{25, 75, 150, 300}ms` to handle asynchronous OpenJDK 21 Metal `CALayer` attachment.
- **Fullscreen Notifications (`BoviniFSObserver`)**: Registers on `[NSNotificationCenter defaultCenter]` scoped strictly to `winPtr` for `NSWindowDidEnterFullScreenNotification`, `NSWindowWillExitFullScreenNotification`, and `NSWindowDidExitFullScreenNotification`.
- **Spaces Fullscreen Capability**: `collectionBehavior = (behavior & ~512L) | 128L` (clears `FullScreenNone`, sets `FullScreenPrimary`).
