package com.jgl.bovinishell.utils;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.ui.MainWindow;
import com.sun.jna.Callback;
import com.sun.jna.Function;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JRootPane;
import javax.swing.RepaintManager;
import javax.swing.RootPaneContainer;
import javax.swing.SwingUtilities;
import java.awt.Desktop;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.GraphicsEnvironment;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.Window;
import java.awt.desktop.ScreenSleepEvent;
import java.awt.desktop.ScreenSleepListener;
import java.awt.desktop.SystemSleepEvent;
import java.awt.desktop.SystemSleepListener;
import java.awt.desktop.UserSessionEvent;
import java.awt.desktop.UserSessionListener;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.HierarchyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * macOS 原生窗口高阶控制器 (MacWindowUtils)
 * <p>
 * 全面实现与 IntelliJ IDEA 一致的 macOS 原生全屏极致体验：
 * 1. 深度整合 AppKit / Objective-C Runtime 与 Method Swizzling 架构；
 * 2. 普通窗口模式：拦截 NSTitlebarView 的 -[NSTitlebarView layout] 实现像素级红绿灯精准定位与零抖动；
 * 3. 原生 Space 全屏模式 (IDEA 架构模式)：
 *    - 深度 Swizzling 彻底抑制系统全屏下拉黑条窗口 (NSToolbarFullScreenWindow)，鼠标悬停屏幕顶部时仅有系统原生全局菜单栏滑出，彻底消除遮挡 TopBarPanel；
 *    - 在主窗口 contentView 精准嵌入高保真矢量红绿灯控制器 (BoviniFSButtonsView, x=13, y 对齐顶栏中心线 21px, zPosition=1000)；
 *    - 悬停交互：关闭按钮渲染精细深红「X」标识，缩放按钮渲染原生「⤢」双内向三角退出全屏标识；
 *    - 点击全屏绿灯按钮平滑退出全屏返回普通窗口，点击红灯安全触发窗口关闭流程；
 * 4. 原生 NSNotificationCenter 全屏生命周期闭环监听，杜绝任何状态丢失；
 * 5. 自动适配系统深色外观 (NSAppearanceNameDarkAqua)。
 */
public final class MacWindowUtils {
    private static final Logger log = LoggerFactory.getLogger(MacWindowUtils.class);

    private static final String OS_NAME = System.getProperty("os.name", "").toLowerCase();
    private static final boolean IS_MAC = OS_NAME.contains("mac");

    private static final int BUTTON_CLOSE_INDEX = 0;
    private static final int BUTTON_MINIATURIZE_INDEX = 1;
    private static final int BUTTON_ZOOM_INDEX = 2;

    private static final double DEFAULT_FIRST_BUTTON_X = 13.0;
    private static final double DEFAULT_BUTTON_SPACING = 20.0;
    private static final double DEFAULT_TITLEBAR_BASE_Y = 7.0;

    private static final String APPEARANCE_DARK_AQUA = "NSAppearanceNameDarkAqua";
    private static final String APPEARANCE_AQUA = "NSAppearanceNameAqua";

    private static Function objc_msgSend;
    private static Function objc_getClass;
    private static Function sel_registerName;
    private static Function class_getInstanceMethod;
    private static Function method_getImplementation;
    private static Function method_setImplementation;
    private static Function objc_allocateClassPair;
    private static Function class_addMethod;
    private static Function method_getTypeEncoding;
    private static Function objc_registerClassPair;
    private static Pointer mainQueue;
    private static boolean nativeInitialized = false;

    private static volatile double currentOffsetY = 2.0;
    private static volatile boolean swizzleInstalled = false;
    private static volatile boolean toolbarSuppressionInstalled = false;
    private static volatile boolean fsObserverInstalled = false;
    private static Pointer originalLayoutImp = null;
    private static LayoutCallback swizzledLayoutCallback = null;
    private static final ReentrantLock MAC_LOCK = new ReentrantLock();

    private static final Map<Pointer, Double> windowTargetYMap = new ConcurrentHashMap<>();
    private static final Map<Window, Double> javaWindowTargetYMap = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<LibDispatch.DispatchCallback> ACTIVE_DISPATCH_CALLBACKS = ConcurrentHashMap.newKeySet();

    /**
     * 强引用保活分发到 AppKit 主线程队列执行，彻底杜绝 JNA 匿名回调被 JVM GC 提前回收导致的 SIGSEGV 原生闪退。
     */
    private static void dispatchOnMainQueue(LibDispatch.DispatchCallback work) {
        if (!IS_MAC || !nativeInitialized || work == null) {
            return;
        }
        Pointer q = mainQueue;
        if (q == null) {
            try {
                q = NativeLibrary.getInstance("System").getGlobalVariableAddress("_dispatch_main_q");
                mainQueue = q;
            } catch (Throwable t) {
                log.trace("获取 _dispatch_main_q 异常: {}", t.getMessage());
            }
        }
        if (q == null) {
            return;
        }
        LibDispatch.DispatchCallback[] holder = new LibDispatch.DispatchCallback[1];
        holder[0] = context -> {
            try {
                work.callback(context);
            } catch (Throwable t) {
                log.debug("AppKit dispatch callback error: {}", t.getMessage());
            } finally {
                ACTIVE_DISPATCH_CALLBACKS.remove(holder[0]);
            }
        };
        ACTIVE_DISPATCH_CALLBACKS.add(holder[0]);
        LibDispatch.INSTANCE.dispatch_async_f(q, null, holder[0]);
    }

    private static volatile Pointer cachedMainWindowPtr = null;
    private static volatile Pointer cachedVisualEffectView = null;
    private static volatile Window activeJavaWindow = null;
    private static volatile Pointer fullScreenButtonsView = null;
    private static volatile boolean fsButtonsHovered = false;
    private static volatile Pointer fsObserverInstance = null;

    private static final ScheduledExecutorService fsScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "mac-fs-controller");
        t.setDaemon(true);
        return t;
    });

    private static volatile ScheduledFuture<?> pendingResizeAdjustmentFuture = null;
    private static final ReentrantLock RESIZE_LOCK = new ReentrantLock();
    private static volatile long lastZoomTimestamp = 0;

    private static volatile boolean wakeRecoveryListenersInstalled = false;
    private static volatile boolean pendingWakeSurfaceRecovery = false;
    private static volatile long lastWindowDeactivatedAt = 0L;
    private static final long IDLE_ACTIVATION_RECOVERY_THRESHOLD_MS = 30_000L;
    private static final ReentrantLock WAKE_RECOVERY_LOCK = new ReentrantLock();
    private static final List<ScheduledFuture<?>> pendingWakeRecoveryFutures = new ArrayList<>();
    private static final Set<Pointer> loggedTranslucencyWindows = ConcurrentHashMap.newKeySet();

    /**
     * NSTitlebarView layout 方法的回调签名。
     */
    public interface LayoutCallback extends Callback {
        void callback(Pointer self, Pointer op);
    }

    /**
     * NSToolbarFullScreenWindow 方法抑制拦截回调签名。
     */
    public interface OrderWindowCallback extends Callback {
        void callback(Pointer self, Pointer op, long place, long otherWin);
    }

    public interface OrderCallback extends Callback {
        void callback(Pointer self, Pointer op, Pointer sender);
    }

    public interface AlphaReturnCallback extends Callback {
        double callback(Pointer self, Pointer op);
    }

    public interface SetAlphaCallback extends Callback {
        void callback(Pointer self, Pointer op, double alpha);
    }

    /**
     * NSView drawRect: 绘制回调签名。
     */
    public interface DrawRectCallback extends Callback {
        void callback(Pointer self, Pointer op, NSRectStruct dirtyRect);
    }

    /**
     * NSView 鼠标悬停追踪事件回调签名 (mouseEntered: / mouseExited:)。
     */
    public interface MouseTrackingCallback extends Callback {
        void callback(Pointer self, Pointer op, Pointer event);
    }

    /**
     * NSView 鼠标点击事件回调签名 (mouseDown:)。
     */
    public interface MouseDownCallback extends Callback {
        void callback(Pointer self, Pointer op, Pointer event);
    }

    /**
     * NSNotification 回调签名。
     */
    public interface NotificationCallback extends Callback {
        void callback(Pointer self, Pointer op, Pointer notification);
    }

    // --- 彻底抑制 NSToolbarFullScreenWindow 的 Swizzle 回调实现 ---

    private static final OrderWindowCallback swizzledOrderWindow = (self, op, place, otherWin) -> {
        // 空实现：完全阻断全屏下拉黑条加入窗口层级
    };

    private static final OrderCallback swizzledOrder = (self, op, sender) -> {
        // 空实现：完全阻断全屏下拉黑条置前显示
    };

    private static final AlphaReturnCallback swizzledEffectiveAlpha = (self, op) -> 0.0;

    private static final SetAlphaCallback swizzledSetAlpha = (self, op, alpha) -> {
        // 空实现：永久锁定透明度为 0
    };

    // --- 全屏原生通知观察者回调实现 ---

    private static final NotificationCallback enterFullScreenNotificationCallback = (self, op, notif) -> {
        log.info("收到 macOS 原生 NSWindowDidEnterFullScreenNotification 全屏就绪通知");
        SwingUtilities.invokeLater(() -> {
            if (activeJavaWindow instanceof MainWindow mw) {
                mw.getTopBarPanel().updateMacPadding(true);
            }
        });
        dispatchOnMainQueue(ctx -> {
            if (cachedMainWindowPtr != null && activeJavaWindow != null) {
                installFullScreenButtons(cachedMainWindowPtr, activeJavaWindow);
                hideToolbarFullScreenWindows();
            }
        });
    };

    private static final NotificationCallback willExitFullScreenNotificationCallback = (self, op, notif) -> {
        log.info("收到 macOS 原生 NSWindowWillExitFullScreenNotification 开始退出全屏通知");
        SwingUtilities.invokeLater(() -> {
            if (activeJavaWindow instanceof MainWindow mw) {
                mw.getTopBarPanel().updateMacPadding(false);
            }
        });
        // 核心同步调用：AppKit 通知本身已在 Thread 0 (主线程) 运行，立即同步清除全屏红绿灯，杜绝任何异步队列滞后
        removeFullScreenButtons(cachedMainWindowPtr);
        if (cachedMainWindowPtr != null) {
            adjustWindowButtonsDirectly(cachedMainWindowPtr);
        }
    };

    private static final NotificationCallback exitFullScreenNotificationCallback = (self, op, notif) -> {
        log.info("收到 macOS 原生 NSWindowDidExitFullScreenNotification 退出全屏通知");
        SwingUtilities.invokeLater(() -> {
            if (activeJavaWindow instanceof MainWindow mw) {
                mw.getTopBarPanel().updateMacPadding(false);
            }
        });
        // 核心同步调用：退出动画结束时执行二次幂等清除与原生红绿灯直接微调校准
        removeFullScreenButtons(cachedMainWindowPtr);
        if (cachedMainWindowPtr != null) {
            adjustWindowButtonsDirectly(cachedMainWindowPtr);
        }
    };

    // --- 高保真矢量红绿灯绘制与交互回调实现 ---

    private static final DrawRectCallback fsDrawRectCallback = (self, op, dirtyRect) -> {
        try {
            Pointer clsNSColor = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSColor"});
            Pointer clsNSBezierPath = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSBezierPath"});
            Pointer sel_colorWithSRGB = getSelector("colorWithSRGBRed:green:blue:alpha:");
            Pointer sel_bezierPathWithOvalInRect = getSelector("bezierPathWithOvalInRect:");
            Pointer sel_fill = getSelector("fill");
            Pointer sel_stroke = getSelector("stroke");
            Pointer sel_set = getSelector("set");
            Pointer sel_setLineWidth = getSelector("setLineWidth:");
            Pointer sel_bezierPath = getSelector("bezierPath");
            Pointer sel_moveToPoint = getSelector("moveToPoint:");
            Pointer sel_lineToPoint = getSelector("lineToPoint:");
            Pointer sel_closePath = getSelector("closePath");

            double size = 12.0;
            double y = 5.0;
            double xClose = 4.0;
            double xMin = 24.0;
            double xZoom = 44.0;

            // 1. 关闭按钮 (#FF5F57)
            Pointer redColor = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsNSColor, sel_colorWithSRGB, 255.0 / 255.0, 95.0 / 255.0, 87.0 / 255.0, 1.0});
            objc_msgSend.invoke(void.class, new Object[]{redColor, sel_set});
            Pointer redOval = MacAppKitBridge.INSTANCE.objc_msgSend(clsNSBezierPath, sel_bezierPathWithOvalInRect,
                    new NSRectStruct(xClose, y, size, size));
            objc_msgSend.invoke(void.class, new Object[]{redOval, sel_fill});

            // 2. 最小化按钮 (全屏下不可用，暗灰色 #4E5052)
            Pointer grayColor = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsNSColor, sel_colorWithSRGB, 78.0 / 255.0, 80.0 / 255.0, 82.0 / 255.0, 1.0});
            objc_msgSend.invoke(void.class, new Object[]{grayColor, sel_set});
            Pointer grayOval = MacAppKitBridge.INSTANCE.objc_msgSend(clsNSBezierPath, sel_bezierPathWithOvalInRect,
                    new NSRectStruct(xMin, y, size, size));
            objc_msgSend.invoke(void.class, new Object[]{grayOval, sel_fill});

            // 3. 缩放按钮 (#28C840)
            Pointer greenColor = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsNSColor, sel_colorWithSRGB, 40.0 / 255.0, 200.0 / 255.0, 64.0 / 255.0, 1.0});
            objc_msgSend.invoke(void.class, new Object[]{greenColor, sel_set});
            Pointer greenOval = MacAppKitBridge.INSTANCE.objc_msgSend(clsNSBezierPath, sel_bezierPathWithOvalInRect,
                    new NSRectStruct(xZoom, y, size, size));
            objc_msgSend.invoke(void.class, new Object[]{greenOval, sel_fill});

            // 精细描边 (0.5px Borders)
            Pointer borderRed = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsNSColor, sel_colorWithSRGB, 224.0 / 255.0, 68.0 / 255.0, 62.0 / 255.0, 0.6});
            objc_msgSend.invoke(void.class, new Object[]{borderRed, sel_set});
            objc_msgSend.invoke(void.class, new Object[]{redOval, sel_setLineWidth, 0.5});
            objc_msgSend.invoke(void.class, new Object[]{redOval, sel_stroke});

            Pointer borderGreen = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsNSColor, sel_colorWithSRGB, 27.0 / 255.0, 172.0 / 255.0, 44.0 / 255.0, 0.6});
            objc_msgSend.invoke(void.class, new Object[]{borderGreen, sel_set});
            objc_msgSend.invoke(void.class, new Object[]{greenOval, sel_setLineWidth, 0.5});
            objc_msgSend.invoke(void.class, new Object[]{greenOval, sel_stroke});

            // 悬停态绘制内部标识 (Hover Glyphs: X 和 ⤢)
            if (fsButtonsHovered) {
                // 红色按钮上的 "x" 标识 (#4D0000)
                Pointer darkRed = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsNSColor, sel_colorWithSRGB, 77.0 / 255.0, 0.0, 0.0, 0.7});
                objc_msgSend.invoke(void.class, new Object[]{darkRed, sel_set});
                Pointer xPath = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsNSBezierPath, sel_bezierPath});
                objc_msgSend.invoke(void.class, new Object[]{xPath, sel_setLineWidth, 1.2});

                MacAppKitBridge.INSTANCE.objc_msgSend(xPath, sel_moveToPoint, new NSPointStruct(xClose + 3.5, y + 3.5));
                MacAppKitBridge.INSTANCE.objc_msgSend(xPath, sel_lineToPoint, new NSPointStruct(xClose + 8.5, y + 8.5));
                MacAppKitBridge.INSTANCE.objc_msgSend(xPath, sel_moveToPoint, new NSPointStruct(xClose + 8.5, y + 3.5));
                MacAppKitBridge.INSTANCE.objc_msgSend(xPath, sel_lineToPoint, new NSPointStruct(xClose + 3.5, y + 8.5));
                objc_msgSend.invoke(void.class, new Object[]{xPath, sel_stroke});

                // 绿色按钮上的 "⤢" 退出全屏双内向三角标识 (#004500)
                Pointer darkGreen = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsNSColor, sel_colorWithSRGB, 0.0, 69.0 / 255.0, 0.0, 0.75});
                objc_msgSend.invoke(void.class, new Object[]{darkGreen, sel_set});

                Pointer tri1 = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsNSBezierPath, sel_bezierPath});
                MacAppKitBridge.INSTANCE.objc_msgSend(tri1, sel_moveToPoint, new NSPointStruct(xZoom + 2.5, y + 9.5));
                MacAppKitBridge.INSTANCE.objc_msgSend(tri1, sel_lineToPoint, new NSPointStruct(xZoom + 6.5, y + 9.5));
                MacAppKitBridge.INSTANCE.objc_msgSend(tri1, sel_lineToPoint, new NSPointStruct(xZoom + 2.5, y + 5.5));
                objc_msgSend.invoke(void.class, new Object[]{tri1, sel_closePath});
                objc_msgSend.invoke(void.class, new Object[]{tri1, sel_fill});

                Pointer tri2 = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsNSBezierPath, sel_bezierPath});
                MacAppKitBridge.INSTANCE.objc_msgSend(tri2, sel_moveToPoint, new NSPointStruct(xZoom + 9.5, y + 2.5));
                MacAppKitBridge.INSTANCE.objc_msgSend(tri2, sel_lineToPoint, new NSPointStruct(xZoom + 5.5, y + 2.5));
                MacAppKitBridge.INSTANCE.objc_msgSend(tri2, sel_lineToPoint, new NSPointStruct(xZoom + 9.5, y + 6.5));
                objc_msgSend.invoke(void.class, new Object[]{tri2, sel_closePath});
                objc_msgSend.invoke(void.class, new Object[]{tri2, sel_fill});
            }
        } catch (Throwable t) {
            log.debug("绘制全屏红绿灯异常: {}", t.getMessage());
        }
    };

    private static final MouseTrackingCallback fsMouseEnteredCallback = (self, op, event) -> {
        fsButtonsHovered = true;
        Pointer sel_setNeedsDisplay = getSelector("setNeedsDisplay:");
        objc_msgSend.invoke(void.class, new Object[]{self, sel_setNeedsDisplay, (byte) 1});
    };

    private static final MouseTrackingCallback fsMouseExitedCallback = (self, op, event) -> {
        fsButtonsHovered = false;
        Pointer sel_setNeedsDisplay = getSelector("setNeedsDisplay:");
        objc_msgSend.invoke(void.class, new Object[]{self, sel_setNeedsDisplay, (byte) 1});
    };

    private static final MouseDownCallback fsMouseDownCallback = (self, op, event) -> {
        try {
            Point mouseLoc = MouseInfo.getPointerInfo().getLocation();
            int screenX = mouseLoc.x;

            if (screenX < 30) {
                // 点击关闭按钮
                SwingUtilities.invokeLater(() -> {
                    if (activeJavaWindow instanceof MainWindow mw) {
                        mw.handleWindowClosing();
                    } else if (activeJavaWindow != null) {
                        activeJavaWindow.dispose();
                    }
                });
            } else if (screenX >= 46) {
                // 点击退出全屏：在向 AppKit 发起 toggleFullScreen 前，立即同步隐藏并移除全屏按钮，实现 0ms 视觉消除
                if (cachedMainWindowPtr != null) {
                    removeFullScreenButtons(cachedMainWindowPtr);
                    Pointer sel_toggleFullScreen = getSelector("toggleFullScreen:");
                    objc_msgSend.invoke(void.class, new Object[]{cachedMainWindowPtr, sel_toggleFullScreen, null});
                }
            }
        } catch (Throwable t) {
            log.debug("全屏红绿灯点击处理异常: {}", t.getMessage());
        }
    };

    static {
        if (IS_MAC) {
            try {
                objc_msgSend = Function.getFunction("objc", "objc_msgSend");
                objc_getClass = Function.getFunction("objc", "objc_getClass");
                sel_registerName = Function.getFunction("objc", "sel_registerName");
                class_getInstanceMethod = Function.getFunction("objc", "class_getInstanceMethod");
                method_getImplementation = Function.getFunction("objc", "method_getImplementation");
                method_setImplementation = Function.getFunction("objc", "method_setImplementation");
                method_getTypeEncoding = Function.getFunction("objc", "method_getTypeEncoding");
                objc_allocateClassPair = Function.getFunction("objc", "objc_allocateClassPair");
                class_addMethod = Function.getFunction("objc", "class_addMethod");
                objc_registerClassPair = Function.getFunction("objc", "objc_registerClassPair");
                mainQueue = NativeLibrary.getInstance("System").getGlobalVariableAddress("_dispatch_main_q");
                nativeInitialized = true;

                // 启动时立即安装全屏工具栏黑条深度抑制
                installToolbarSuppression();
            } catch (Throwable t) {
                log.warn("初始化 macOS Objective-C Runtime 失败，将采用标准窗口布局: {}", t.getMessage());
            }
        }
    }

    private MacWindowUtils() {
    }

    /**
     * 判断当前运行环境是否为 macOS。
     */
    public static boolean isMac() {
        return IS_MAC;
    }

    /**
     * 触发 macOS 原生平滑窗口缩放（优先 zoom:，完全对标系统原生双击标题栏缩放行为）。
     *
     * @param window 目标 Swing 窗口
     */
    public static void toggleNativeZoom(Window window) {
        if (!IS_MAC || !nativeInitialized || window == null) {
            fallbackZoom(window);
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastZoomTimestamp < 400) {
            // 防抖保护：400ms 内禁止重复触发 Zoom，避免连续点击打断动画造成窗口抽搐
            return;
        }
        lastZoomTimestamp = now;

        dispatchOnMainQueue(ctx -> {
            try {
                Pointer winPtr = (cachedMainWindowPtr != null) ? cachedMainWindowPtr : findNSWindowPointer(window);
                if (winPtr != null) {
                    // 优先调用原生 zoom:，直接触发窗口缩放平滑动画；降级尝试 performZoom:
                    try {
                        Pointer sel_zoom = getSelector("zoom:");
                        objc_msgSend.invoke(void.class, new Object[]{winPtr, sel_zoom, null});
                        return;
                    } catch (Throwable tZoom) {
                        log.debug("调用原生 zoom 失败，降级调用 performZoom: {}", tZoom.getMessage());
                        Pointer sel_performZoom = getSelector("performZoom:");
                        objc_msgSend.invoke(void.class, new Object[]{winPtr, sel_performZoom, null});
                        return;
                    }
                }
            } catch (Throwable t) {
                log.debug("调用原生平滑缩放失败: {}", t.getMessage());
            }
            SwingUtilities.invokeLater(() -> fallbackZoom(window));
        });
    }

    private static void fallbackZoom(Window window) {
        if (window instanceof Frame frame) {
            int state = frame.getExtendedState();
            if ((state & Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH) {
                frame.setExtendedState(Frame.NORMAL);
            } else {
                frame.setExtendedState(Frame.MAXIMIZED_BOTH);
            }
        }
    }

    /**
     * 为指定的 Swing 顶层窗口配置 macOS 原生深色模式、红绿灯对齐与 IDEA 全屏控制引擎。
     *
     * @param window  Swing 窗口对象 (如 MainWindow / JFrame)
     * @param offsetY 向下垂直偏移像素量 (推荐 2 像素)
     */
    public static void applyTrafficLightsOffset(Window window, int offsetY) {
        if (!IS_MAC || !nativeInitialized || window == null) {
            return;
        }

        activeJavaWindow = window;
        currentOffsetY = offsetY;

        // 1. 窗口就绪时一次性注入原生 Swizzle 拦截与外观同步
        window.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && window.isShowing()) {
                SwingUtilities.invokeLater(() -> triggerInitialAdjustment(window));
            }
        });

        // 2. 窗口生命周期监听：首次打开校准、长时间熄屏/锁屏/后台切回后重建被系统回收的 Metal 离屏表面
        installWakeRecoveryListeners();
        window.addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                triggerInitialAdjustment(window);
            }

            @Override
            public void windowDeactivated(WindowEvent e) {
                lastWindowDeactivatedAt = System.currentTimeMillis();
            }

            @Override
            public void windowIconified(WindowEvent e) {
                pendingWakeSurfaceRecovery = true;
            }

            @Override
            public void windowDeiconified(WindowEvent e) {
                pendingWakeSurfaceRecovery = false;
                scheduleWakeSurfaceRecovery("windowDeiconified");
            }

            @Override
            public void windowActivated(WindowEvent e) {
                long deactivatedAt = lastWindowDeactivatedAt;
                boolean idleTooLong = deactivatedAt > 0L
                        && (System.currentTimeMillis() - deactivatedAt) >= IDLE_ACTIVATION_RECOVERY_THRESHOLD_MS;
                if (pendingWakeSurfaceRecovery || idleTooLong) {
                    pendingWakeSurfaceRecovery = false;
                    scheduleWakeSurfaceRecovery(idleTooLong ? "windowActivatedAfterIdle" : "windowActivatedAfterWake");
                }
            }
        });

        // 3. 物理尺寸事件：普通窗口尺寸变化时在主线程微调原生红绿灯位置（采用 120ms 防抖，彻底避免 live resize / zoom 动画高频轰炸 AppKit 队列导致卡顿掉帧）
        window.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                if (cachedMainWindowPtr != null) {
                    RESIZE_LOCK.lock();
                    try {
                        if (pendingResizeAdjustmentFuture != null && !pendingResizeAdjustmentFuture.isDone()) {
                            pendingResizeAdjustmentFuture.cancel(false);
                        }
                        pendingResizeAdjustmentFuture = fsScheduler.schedule(() -> {
                            dispatchOnMainQueue(ctx -> {
                                if (cachedMainWindowPtr != null && !isWindowFullScreen(cachedMainWindowPtr)) {
                                    adjustWindowButtonsDirectly(cachedMainWindowPtr);
                                }
                            });
                        }, 120, TimeUnit.MILLISECONDS);
                    } finally {
                        RESIZE_LOCK.unlock();
                    }
                }
            }
        });

        if (window.isShowing() || window.isDisplayable()) {
            SwingUtilities.invokeLater(() -> triggerInitialAdjustment(window));
        }
    }

    /**
     * 为 macOS 对话框统一配置沉浸式全窗口内容、透明标题栏，并实现红绿灯在指定标题栏高度内数学级垂直居中。
     *
     * @param dialog         目标 Swing 对话框
     * @param titleBarHeight 标题栏高度（标准为 34px）
     */
    public static void applyDialogTrafficLights(JDialog dialog, int titleBarHeight) {
        applyStandaloneWindowTrafficLights(dialog, titleBarHeight);
    }

    /**
     * 为任意独立的 Swing 顶层窗口（{@link JDialog} 或 {@link JFrame}）配置 macOS 沉浸式全窗口内容、
     * 透明标题栏以及红绿灯在指定标题栏高度内数学级垂直居中。
     *
     * @param window         目标 Swing 顶层窗口（需实现 {@link RootPaneContainer}）
     * @param titleBarHeight 标题栏高度（标准为 34px）
     */
    public static void applyStandaloneWindowTrafficLights(Window window, int titleBarHeight) {
        if (!IS_MAC || window == null) {
            return;
        }

        // 1. 设置 macOS 窗口沉浸属性
        JRootPane rootPane = (window instanceof RootPaneContainer rpc) ? rpc.getRootPane() : null;
        if (rootPane != null) {
            rootPane.putClientProperty("apple.awt.fullWindowContent", true);
            rootPane.putClientProperty("apple.awt.transparentTitleBar", true);
            rootPane.putClientProperty("apple.awt.windowTitleVisible", false);
            rootPane.putClientProperty(FlatClientProperties.TITLE_BAR_SHOW_TITLE, false);
        }

        if (!nativeInitialized) {
            return;
        }

        // 计算目标 Y 坐标：标准红绿灯物理直径为 14px，居中目标 Y = (titleBarHeight - 14.0) / 2.0
        double targetY = Math.max(0.0, (titleBarHeight - 14.0) / 2.0);
        javaWindowTargetYMap.put(window, targetY);

        // 注册关闭自动反注册监听器，杜绝窗口销毁后在全局 Map 中常驻导致的内存泄漏
        window.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                javaWindowTargetYMap.remove(window);
                Pointer winPtr = findNSWindowPointer(window);
                if (winPtr != null) {
                    windowTargetYMap.remove(winPtr);
                }
                window.removeWindowListener(this);
            }
        });

        // 确保 NSTitlebarView layout 拦截器已安装
        installTitlebarLayoutSwizzle();

        window.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && window.isShowing()) {
                SwingUtilities.invokeLater(() -> triggerStandaloneWindowAdjustment(window, targetY));
            }
        });

        window.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                if (window.isShowing()) {
                    RESIZE_LOCK.lock();
                    try {
                        if (pendingResizeAdjustmentFuture != null && !pendingResizeAdjustmentFuture.isDone()) {
                            pendingResizeAdjustmentFuture.cancel(false);
                        }
                        pendingResizeAdjustmentFuture = fsScheduler.schedule(() -> {
                            dispatchOnMainQueue(ctx -> {
                                Pointer winPtr = findNSWindowPointer(window);
                                if (winPtr != null) {
                                    windowTargetYMap.put(winPtr, targetY);
                                    adjustWindowButtonsDirectly(winPtr);
                                }
                            });
                        }, 120, TimeUnit.MILLISECONDS);
                    } finally {
                        RESIZE_LOCK.unlock();
                    }
                }
            }
        });

        if (window.isShowing()) {
            SwingUtilities.invokeLater(() -> triggerStandaloneWindowAdjustment(window, targetY));
        }
    }

    private static void triggerStandaloneWindowAdjustment(Window window, double targetY) {
        dispatchOnMainQueue(context -> {
            try {
                Pointer winPtr = findNSWindowPointer(window);
                if (winPtr != null) {
                    windowTargetYMap.put(winPtr, targetY);
                    // 确保即使在窗口 Peer 创建后动态挂载（如 JOptionPane / 独立 JFrame），也强制启用 FullSizeContentView 与透明标题栏
                    Pointer sel_styleMask = getSelector("styleMask");
                    Pointer sel_setStyleMask = getSelector("setStyleMask:");
                    long mask = ((Number) objc_msgSend.invoke(long.class, new Object[]{winPtr, sel_styleMask})).longValue();
                    if ((mask & (1L << 15)) == 0) {
                        objc_msgSend.invoke(void.class, new Object[]{winPtr, sel_setStyleMask, mask | (1L << 15)});
                    }
                    Pointer sel_setTitlebarTransparent = getSelector("setTitlebarAppearsTransparent:");
                    objc_msgSend.invoke(void.class, new Object[]{winPtr, sel_setTitlebarTransparent, (byte) 1});
                    Pointer sel_setTitleVisibility = getSelector("setTitleVisibility:");
                    objc_msgSend.invoke(void.class, new Object[]{winPtr, sel_setTitleVisibility, 1L});

                    syncWindowAppearance(winPtr);
                    adjustWindowButtonsDirectly(winPtr);
                }
            } catch (Throwable t) {
                log.debug("独立窗口红绿灯初始化微调跳过: {}", t.getMessage());
            }
        });
    }

    /**
     * 派发至 macOS 原生主线程 (Thread 0 / AppKit RunLoop) 执行初始化与 Swizzle 挂载。
     */
    private static void triggerInitialAdjustment(Window window) {
        if (window == null) {
            return;
        }
        // 1. 立即派发至主线程执行
        dispatchOnMainQueue(context -> doInitOnMainThread(window));

        // 2. 安装多阶段无延迟极速预热重试，确保当 Metal CALayer 异步挂载完成时立即锁定透明度与重绘
        scheduleEarlyTranslucencyWarmup(window);
    }

    /**
     * 极速预热调度：在窗口刚映射后的关键微秒周期内（25ms, 75ms, 150ms, 300ms），
     * 确保 OpenJDK Metal 渲染管线建立后第一时间将 CALayer 设为透光并刷新 Swing 渲染，杜绝任何黑框滞留。
     */
    private static void scheduleEarlyTranslucencyWarmup(Window window) {
        long[] delaysMs = {25, 75, 150, 300};
        for (long delay : delaysMs) {
            fsScheduler.schedule(() -> {
                if (window != null && window.isDisplayable()) {
                    dispatchOnMainQueue(context -> {
                        Pointer ptr = (cachedMainWindowPtr != null) ? cachedMainWindowPtr : findNSWindowPointer(window);
                        if (ptr != null) {
                            if (cachedMainWindowPtr == null) {
                                cachedMainWindowPtr = ptr;
                            }
                            enableWindowTranslucency(ptr);
                            adjustWindowButtonsDirectly(ptr);
                            SwingUtilities.invokeLater(() -> {
                                if (window instanceof MainWindow mw && mw.getContentPane() != null) {
                                    mw.getContentPane().repaint();
                                }
                                window.repaint();
                            });
                        }
                    });
                }
            }, delay, TimeUnit.MILLISECONDS);
        }
    }

    /**
     * 运行在 macOS 主线程上的底层初始化逻辑。
     */
    private static void doInitOnMainThread(Window window) {
        try {
            Pointer windowPtr = findNSWindowPointer(window);
            if (windowPtr == null) {
                return;
            }
            cachedMainWindowPtr = windowPtr;
            activeJavaWindow = window;

            // 1. 同步 macOS 原生深色/浅色外观模式 (NSAppearance)
            syncWindowAppearance(windowPtr);

            // 2. 确保支持 macOS 原生 Spaces 全屏模式 (NSWindowCollectionBehaviorFullScreenPrimary)
            enableNativeFullScreenSpace(windowPtr);

            // 3. 注册全屏进出原生通知观察者 (生命周期无延时精准同步)
            registerFSNotificationObserver(windowPtr);

            // 4. 安装 NSTitlebarView 的全局 layout 拦截钩子 (窗口模式下 0 延迟同步对齐)
            installTitlebarLayoutSwizzle();

            // 5. 执行一次直接定位
            adjustWindowButtonsDirectly(windowPtr);

            // 6. 开启 macOS 底层 NSWindow 原生透明度支持 (配合 Java 60% Alpha 渲染穿透)
            enableWindowTranslucency(windowPtr);

            // 7. 立即在 Swing 队列触发一次精确重绘，使首帧透通像素即刻透射毛玻璃
            SwingUtilities.invokeLater(() -> {
                if (window != null) {
                    if (window instanceof MainWindow mw && mw.getContentPane() != null) {
                        mw.getContentPane().repaint();
                    }
                    window.repaint();
                }
            });

        } catch (Throwable t) {
            log.debug("macOS 窗口控制器初始化跳过: {}", t.getMessage());
        }
    }

    /**
     * 深度拦截并抑制 NSToolbarFullScreenWindow 的所有显示途径。
     * <p>
     * 架构关键：
     * NSToolbarFullScreenWindow 继承自 NSWindow，其本身并未直接实现 orderWindow:relativeTo:、
     * makeKeyAndOrderFront:、orderFront: 等基础显示方法。
     * 若直接调用 method_setImplementation 会顺着继承链篡改全局根类 NSWindow 的核心实现，
     * 导致包括主窗口在内的所有窗口调用 setVisible(true) / orderFront 时被误杀变成空操作，
     * 表现为应用启动假死/窗口无法显示。
     * 因此必须使用 class_addMethod 将空实现方法安全附加到 NSToolbarFullScreenWindow 本类上，
     * 绝不波及任何普通窗口与父类 NSWindow！
     */
    private static void installToolbarSuppression() {
        if (toolbarSuppressionInstalled || !nativeInitialized) {
            return;
        }
        MAC_LOCK.lock();
        try {
            if (toolbarSuppressionInstalled || !nativeInitialized) {
                return;
            }
            Pointer cls = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSToolbarFullScreenWindow"});
            if (cls == null) {
                return;
            }

            addOrOverrideToolbarMethod(cls, "orderWindow:relativeTo:", swizzledOrderWindow, "v32@0:8q16q24");
            addOrOverrideToolbarMethod(cls, "makeKeyAndOrderFront:", swizzledOrder, "v24@0:8@16");
            addOrOverrideToolbarMethod(cls, "orderFront:", swizzledOrder, "v24@0:8@16");
            addOrOverrideToolbarMethod(cls, "_effectiveTitlebarAlphaValue", swizzledEffectiveAlpha, "d16@0:8");
            addOrOverrideToolbarMethod(cls, "setAlphaValue:", swizzledSetAlpha, "v24@0:8d16");

            toolbarSuppressionInstalled = true;
            log.info("已成功启用 macOS NSToolbarFullScreenWindow 深度抑制引擎 (class_addMethod 子类隔离模式)");
        } catch (Throwable t) {
            log.debug("安装 NSToolbarFullScreenWindow 抑制引擎跳过: {}", t.getMessage());
        } finally {
            MAC_LOCK.unlock();
        }
    }

    private static void addOrOverrideToolbarMethod(Pointer cls, String selName, Callback callback, String fallbackEncoding) {
        Pointer sel = getSelector(selName);
        Pointer origMethod = (Pointer) class_getInstanceMethod.invoke(Pointer.class, new Object[]{cls, sel});
        String encoding = fallbackEncoding;
        if (origMethod != null && method_getTypeEncoding != null) {
            Pointer encPtr = (Pointer) method_getTypeEncoding.invoke(Pointer.class, new Object[]{origMethod});
            if (encPtr != null) {
                encoding = encPtr.getString(0);
            }
        }
        boolean added = ((Boolean) class_addMethod.invoke(boolean.class, new Object[]{cls, sel, callback, encoding})).booleanValue();
        if (!added && origMethod != null) {
            // 仅当 cls 本身已直接声明该方法（而非继承自父类）导致 class_addMethod 返回 false 时，才在此类自身方法上替换实现
            method_setImplementation.invoke(Pointer.class, new Object[]{origMethod, callback});
        }
    }

    /**
     * 向 NSNotificationCenter 注册全屏状态变更观察者。
     */
    private static void registerFSNotificationObserver(Pointer winPtr) {
        if (fsObserverInstalled || !nativeInitialized || winPtr == null) {
            return;
        }
        MAC_LOCK.lock();
        try {
            if (fsObserverInstalled || !nativeInitialized || winPtr == null) {
                return;
            }
            Pointer superCls = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSObject"});
            Pointer obsCls = (Pointer) objc_allocateClassPair.invoke(Pointer.class, new Object[]{superCls, "BoviniFSObserver", 0L});
            if (obsCls != null) {
                Pointer sel_enter = getSelector("windowDidEnterFullScreen:");
                Pointer sel_willExit = getSelector("windowWillExitFullScreen:");
                Pointer sel_exit = getSelector("windowDidExitFullScreen:");
                class_addMethod.invoke(boolean.class, new Object[]{obsCls, sel_enter, enterFullScreenNotificationCallback, "v@:@"});
                class_addMethod.invoke(boolean.class, new Object[]{obsCls, sel_willExit, willExitFullScreenNotificationCallback, "v@:@"});
                class_addMethod.invoke(boolean.class, new Object[]{obsCls, sel_exit, exitFullScreenNotificationCallback, "v@:@"});
                objc_registerClassPair.invoke(void.class, new Object[]{obsCls});

                Pointer sel_alloc = getSelector("alloc");
                Pointer sel_init = getSelector("init");
                Pointer observer = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{obsCls, sel_alloc});
                observer = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{observer, sel_init});
                fsObserverInstance = observer;

                Pointer clsNotifCenter = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSNotificationCenter"});
                Pointer sel_defaultCenter = getSelector("defaultCenter");
                Pointer notifCenter = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsNotifCenter, sel_defaultCenter});

                Pointer clsNSString = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSString"});
                Pointer sel_stringWithUTF8 = getSelector("stringWithUTF8String:");
                Pointer enterStr = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsNSString, sel_stringWithUTF8, "NSWindowDidEnterFullScreenNotification"});
                Pointer willExitStr = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsNSString, sel_stringWithUTF8, "NSWindowWillExitFullScreenNotification"});
                Pointer exitStr = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsNSString, sel_stringWithUTF8, "NSWindowDidExitFullScreenNotification"});

                Pointer sel_addObserver = getSelector("addObserver:selector:name:object:");
                objc_msgSend.invoke(void.class, new Object[]{notifCenter, sel_addObserver, observer, sel_enter, enterStr, winPtr});
                objc_msgSend.invoke(void.class, new Object[]{notifCenter, sel_addObserver, observer, sel_willExit, willExitStr, winPtr});
                objc_msgSend.invoke(void.class, new Object[]{notifCenter, sel_addObserver, observer, sel_exit, exitStr, winPtr});

                fsObserverInstalled = true;
                log.info("已成功挂载 macOS 原生全屏生命周期监听器 (NSNotificationCenter)");
            }
        } catch (Throwable t) {
            log.debug("注册全屏通知观察者失败: {}", t.getMessage());
        } finally {
            MAC_LOCK.unlock();
        }
    }

    /**
     * 确保窗口支持 macOS 原生 Space 全屏 (NSWindowCollectionBehaviorFullScreenPrimary = 128L)。
     */
    public static void enableNativeFullScreenSpace(Pointer windowPtr) {
        if (windowPtr == null) {
            return;
        }
        try {
            Pointer sel_collectionBehavior = getSelector("collectionBehavior");
            Pointer sel_setCollectionBehavior = getSelector("setCollectionBehavior:");
            long behavior = ((Number) objc_msgSend.invoke(long.class, new Object[]{windowPtr, sel_collectionBehavior})).longValue();
            // 清除 NSWindowCollectionBehaviorFullScreenNone (512L)
            // 确保设置 NSWindowCollectionBehaviorFullScreenPrimary (128L)
            behavior = (behavior & ~512L) | 128L;
            objc_msgSend.invoke(void.class, new Object[]{windowPtr, sel_setCollectionBehavior, behavior});
            log.info("已配置 macOS 窗口支持原生 Spaces 全屏模式 (collectionBehavior: {})", behavior);
        } catch (Throwable t) {
            log.debug("配置 NSWindow collectionBehavior 跳过: {}", t.getMessage());
        }
    }

    /**
     * 兼容性保留方法：禁用原生 Space 全屏（向后兼容）。
     */
    public static void disableNativeFullScreenSpace(Pointer windowPtr) {
    }

    /**
     * 配置底层 NSWindow 原生透明透光与微信同款毛玻璃 (NSVisualEffectView) 视效支持。
     * <p>
     * 1. 将底层 NSWindow 标记为非不透明 (setOpaque:NO) 并设置透明背景色 (clearColor)；
     * 2. 将 AWTView 的 CoreAnimation 渲染图层 (layer 与 cglLayer) 标记为非不透明 (setOpaque:NO)，
     *    彻底打通 OpenJDK 21 Metal 渲染器对透明通道的透射；
     * 3. 在底层 NSThemeFrame 挂载 NSVisualEffectView (Sidebar 材质 + BehindWindow 模糊模式)，
     *    实现完全对标 macOS 微信与原生系统应用的高保真磨砂透视桌面效果。
     *
     * @param windowPtr 底层 NSWindow 原生指针
     */
    public static void enableWindowTranslucency(Pointer windowPtr) {
        if (!nativeInitialized || windowPtr == null) {
            return;
        }
        try {
            // 1. NSWindow 原生透明配置
            Pointer sel_setOpaque = getSelector("setOpaque:");
            objc_msgSend.invoke(void.class, new Object[]{windowPtr, sel_setOpaque, (byte) 0});

            Pointer clsNSColor = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSColor"});
            Pointer sel_clearColor = getSelector("clearColor");
            Pointer clearColor = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsNSColor, sel_clearColor});
            Pointer sel_setBackgroundColor = getSelector("setBackgroundColor:");
            objc_msgSend.invoke(void.class, new Object[]{windowPtr, sel_setBackgroundColor, clearColor});

            // 2. AWTView 图层 (CALayer / MTLLayer / cglLayer) 透光打通
            Pointer sel_contentView = getSelector("contentView");
            Pointer contentView = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{windowPtr, sel_contentView});
            if (contentView != null) {
                Pointer sel_setWantsLayer = getSelector("setWantsLayer:");
                objc_msgSend.invoke(void.class, new Object[]{contentView, sel_setWantsLayer, (byte) 1});

                Pointer sel_layer = getSelector("layer");
                Pointer layer = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{contentView, sel_layer});
                if (layer != null) {
                    objc_msgSend.invoke(void.class, new Object[]{layer, sel_setOpaque, (byte) 0});
                    Pointer sel_setBackgroundColorLayer = getSelector("setBackgroundColor:");
                    objc_msgSend.invoke(void.class, new Object[]{layer, sel_setBackgroundColorLayer, (Pointer) null});

                    // 穿透配置所有 sublayers (针对 OpenJDK 21/Metal CAMetalLayer)
                    Pointer sel_sublayers = getSelector("sublayers");
                    Pointer sublayers = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{layer, sel_sublayers});
                    if (sublayers != null) {
                        Pointer sel_count = getSelector("count");
                        long subCount = ((Number) objc_msgSend.invoke(long.class, new Object[]{sublayers, sel_count})).longValue();
                        Pointer sel_objectAtIndex = getSelector("objectAtIndex:");
                        for (long s = 0; s < subCount; s++) {
                            Pointer sub = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{sublayers, sel_objectAtIndex, s});
                            if (sub != null) {
                                objc_msgSend.invoke(void.class, new Object[]{sub, sel_setOpaque, (byte) 0});
                                objc_msgSend.invoke(void.class, new Object[]{sub, sel_setBackgroundColorLayer, (Pointer) null});
                            }
                        }
                    }
                }

                Pointer sel_cglLayer = getSelector("cglLayer");
                Pointer cglLayer = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{contentView, sel_cglLayer});
                if (cglLayer != null) {
                    objc_msgSend.invoke(void.class, new Object[]{cglLayer, sel_setOpaque, (byte) 0});
                }

                // 3. 挂载 macOS 微信同款 NSVisualEffectView 毛玻璃视图
                installVisualEffectBackground(contentView);
            }

            Pointer sel_invalidateShadow = getSelector("invalidateShadow");
            objc_msgSend.invoke(void.class, new Object[]{windowPtr, sel_invalidateShadow});

            if (loggedTranslucencyWindows.add(windowPtr)) {
                log.info("已成功配置 macOS 底层 NSWindow 原生窗口透明度与 NSVisualEffectView 毛玻璃视效");
            } else {
                log.debug("已刷新 macOS 底层 NSWindow 原生窗口透明度与 NSVisualEffectView 毛玻璃视效");
            }
        } catch (Throwable t) {
            log.debug("配置 NSWindow 毛玻璃透明度失败: {}", t.getMessage());
        }
    }

    /**
     * 注册 macOS 熄屏唤醒、系统睡眠唤醒与锁屏解锁原生监听（基于 JDK 21 Desktop AppEventListener）。
     * <p>
     * 解决 macOS 长时间熄屏/休眠期间 WindowServer 回收 Apple Metal ({@code CAMetalLayer} / {@code VolatileImage})
     * 显存后备缓冲区，导致唤醒后窗口仅剩底层 {@code NSVisualEffectView} 半透明黑底与零星重绘按钮的渲染丢失问题。
     */
    private static void installWakeRecoveryListeners() {
        if (!IS_MAC || GraphicsEnvironment.isHeadless() || wakeRecoveryListenersInstalled) {
            return;
        }
        MAC_LOCK.lock();
        try {
            if (wakeRecoveryListenersInstalled) {
                return;
            }
            if (!Desktop.isDesktopSupported()) {
                return;
            }
            Desktop desktop = Desktop.getDesktop();
            desktop.addAppEventListener(new ScreenSleepListener() {
                @Override
                public void screenAboutToSleep(ScreenSleepEvent e) {
                    pendingWakeSurfaceRecovery = true;
                    log.debug("检测到 macOS 显示器即将熄屏，已标记唤醒后执行 Metal 表面恢复");
                }

                @Override
                public void screenAwoke(ScreenSleepEvent e) {
                    pendingWakeSurfaceRecovery = true;
                    scheduleWakeSurfaceRecovery("screenAwoke");
                }
            });
            desktop.addAppEventListener(new SystemSleepListener() {
                @Override
                public void systemAboutToSleep(SystemSleepEvent e) {
                    pendingWakeSurfaceRecovery = true;
                    log.debug("检测到 macOS 系统即将休眠，已标记唤醒后执行 Metal 表面恢复");
                }

                @Override
                public void systemAwoke(SystemSleepEvent e) {
                    pendingWakeSurfaceRecovery = true;
                    scheduleWakeSurfaceRecovery("systemAwoke");
                }
            });
            desktop.addAppEventListener(new UserSessionListener() {
                @Override
                public void userSessionDeactivated(UserSessionEvent e) {
                    pendingWakeSurfaceRecovery = true;
                }

                @Override
                public void userSessionActivated(UserSessionEvent e) {
                    pendingWakeSurfaceRecovery = true;
                    scheduleWakeSurfaceRecovery("userSessionActivated");
                }
            });
            wakeRecoveryListenersInstalled = true;
            log.info("已注册 macOS 熄屏/休眠/锁屏唤醒 Metal 渲染表面自动恢复引擎");
        } catch (Throwable t) {
            log.debug("注册 macOS 唤醒恢复监听失败: {}", t.getMessage());
        } finally {
            MAC_LOCK.unlock();
        }
    }

    /**
     * 调度三段式唤醒表面恢复（0ms / 200ms / 650ms），覆盖 macOS 亮屏后显示器重配置与 Metal 管线重建的异步窗口期。
     */
    static void scheduleWakeSurfaceRecovery(String reason) {
        if (!IS_MAC || GraphicsEnvironment.isHeadless()) {
            return;
        }
        log.info("触发 macOS 唤醒渲染表面自动恢复 (reason={})", reason);
        WAKE_RECOVERY_LOCK.lock();
        try {
            for (ScheduledFuture<?> f : pendingWakeRecoveryFutures) {
                if (f != null && !f.isDone()) {
                    f.cancel(false);
                }
            }
            pendingWakeRecoveryFutures.clear();
            long[] delaysMs = {0L, 200L, 650L};
            for (long delay : delaysMs) {
                pendingWakeRecoveryFutures.add(fsScheduler.schedule(() -> {
                    try {
                        recoverAllDisplayableWindowSurfaces(reason);
                    } catch (Throwable t) {
                        log.debug("执行 macOS 表面恢复脉冲异常: {}", t.getMessage());
                    }
                }, delay, TimeUnit.MILLISECONDS));
            }
        } finally {
            WAKE_RECOVERY_LOCK.unlock();
        }
    }

    private static void recoverAllDisplayableWindowSurfaces(String reason) {
        if (IS_MAC && nativeInitialized && cachedMainWindowPtr != null) {
            dispatchOnMainQueue(ctx -> refreshNativeLayerDisplay(cachedMainWindowPtr));
        }
        SwingUtilities.invokeLater(() -> {
            for (Window w : Window.getWindows()) {
                if (w != null && w.isDisplayable() && w.isShowing()) {
                    recoverWindowSurface(w);
                }
            }
        });
    }

    /**
     * 刷新指定 Swing 窗口的离屏双缓冲与全树重绘，修复 macOS 长时间熄屏/休眠后 Metal VolatileImage 表面失效导致的窗口空白穿透。
     *
     * @param window 目标 Swing 窗口（可为 null，安全空操作）
     */
    public static void recoverWindowSurface(Window window) {
        if (window == null) {
            return;
        }
        Runnable task = () -> {
            if (!window.isDisplayable()) {
                return;
            }
            if (window instanceof RootPaneContainer rpc && rpc.getRootPane() != null) {
                JRootPane root = rpc.getRootPane();
                RepaintManager rm = RepaintManager.currentManager(root);
                if (rm != null) {
                    // 触发 RepaintManager.clearImages() 立即 flush 并丢弃被 macOS 休眠回收的 Metal VolatileImage 后备纹理，
                    // 迫使下一帧重新向 Apple Metal 管线申请全新干净的离屏渲染表面
                    Dimension origMaxSize = rm.getDoubleBufferMaximumSize();
                    rm.setDoubleBufferMaximumSize(new Dimension(0, 0));
                    rm.setDoubleBufferMaximumSize(origMaxSize);
                    rm.markCompletelyDirty(root);
                }
                root.revalidate();
                root.repaint(0, 0, root.getWidth(), root.getHeight());
                if (rm != null) {
                    rm.paintDirtyRegions();
                }
            }
            window.invalidate();
            window.validate();
            window.repaint();
        };
        if (SwingUtilities.isEventDispatchThread()) {
            task.run();
        } else {
            SwingUtilities.invokeLater(task);
        }
        if (IS_MAC && nativeInitialized && window == activeJavaWindow && cachedMainWindowPtr != null) {
            dispatchOnMainQueue(ctx -> refreshNativeLayerDisplay(cachedMainWindowPtr));
        }
    }

    /**
     * 在 AppKit 主线程刷新 NSWindow、CAMetalLayer 与 NSVisualEffectView 的透明属性和显示脏标记。
     */
    private static void refreshNativeLayerDisplay(Pointer windowPtr) {
        if (!nativeInitialized || windowPtr == null) {
            return;
        }
        try {
            enableWindowTranslucency(windowPtr);
            Pointer sel_contentView = getSelector("contentView");
            Pointer contentView = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{windowPtr, sel_contentView});
            Pointer sel_setNeedsDisplay = getSelector("setNeedsDisplay:");
            if (contentView != null) {
                objc_msgSend.invoke(void.class, new Object[]{contentView, sel_setNeedsDisplay, (byte) 1});
                Pointer sel_superview = getSelector("superview");
                Pointer themeFrame = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{contentView, sel_superview});
                if (themeFrame != null) {
                    objc_msgSend.invoke(void.class, new Object[]{themeFrame, sel_setNeedsDisplay, (byte) 1});
                }
            }
            if (cachedVisualEffectView != null) {
                objc_msgSend.invoke(void.class, new Object[]{cachedVisualEffectView, sel_setNeedsDisplay, (byte) 1});
            }
            if (!isWindowFullScreen(windowPtr)) {
                adjustWindowButtonsDirectly(windowPtr);
            }
        } catch (Throwable t) {
            log.debug("刷新 AppKit 原生图层显示状态异常: {}", t.getMessage());
        }
    }

    /**
     * 在 AWTView 底层父视图 (NSThemeFrame) 中安全嵌入 NSVisualEffectView 毛玻璃视图。
     */
    private static void installVisualEffectBackground(Pointer contentView) {
        try {
            Pointer sel_superview = getSelector("superview");
            Pointer themeFrame = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{contentView, sel_superview});
            if (themeFrame == null) {
                return;
            }

            // 检查是否已安装 NSVisualEffectView 杜绝重复注入
            Pointer sel_subviews = getSelector("subviews");
            Pointer subviews = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{themeFrame, sel_subviews});
            if (subviews != null) {
                Pointer sel_count = getSelector("count");
                long count = ((Number) objc_msgSend.invoke(long.class, new Object[]{subviews, sel_count})).longValue();
                Pointer sel_objectAtIndex = getSelector("objectAtIndex:");
                Pointer sel_className = getSelector("className");
                Pointer sel_UTF8String = getSelector("UTF8String");
                for (long i = 0; i < count; i++) {
                    Pointer view = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{subviews, sel_objectAtIndex, i});
                    if (view != null) {
                        Pointer clsObj = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{view, sel_className});
                        Pointer utf8 = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsObj, sel_UTF8String});
                        if (utf8 != null && "NSVisualEffectView".equals(utf8.getString(0))) {
                            cachedVisualEffectView = view;
                            // 动态更新已挂载视图的材质、外观与透光度
                            Pointer sel_setMaterial = getSelector("setMaterial:");
                            objc_msgSend.invoke(void.class, new Object[]{view, sel_setMaterial, AppConstants.DEFAULT_MAC_EFFECT_VIEW_MATERIAL});
                            Pointer sel_setAlphaValue = getSelector("setAlphaValue:");
                            objc_msgSend.invoke(void.class, new Object[]{view, sel_setAlphaValue, AppConstants.DEFAULT_MAC_EFFECT_VIEW_ALPHA});
                            syncWindowAppearance(view);
                            return; // 已挂载，直接复用并更新
                        }
                    }
                }
            }

            // 实例化 NSVisualEffectView
            Pointer clsVEV = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSVisualEffectView"});
            if (clsVEV == null) {
                return;
            }
            Pointer sel_alloc = getSelector("alloc");
            Pointer vevAlloc = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsVEV, sel_alloc});

            // 获取 themeFrame 边界矩形
            Pointer sel_bounds = getSelector("bounds");
            NSRectStruct bounds = MacAppKitBridge.INSTANCE.objc_msgSend(themeFrame, sel_bounds);

            Pointer sel_initWithFrame = getSelector("initWithFrame:");
            Pointer vev = MacAppKitBridge.INSTANCE.objc_msgSend(vevAlloc, sel_initWithFrame, bounds);
            if (vev == null) {
                return;
            }

            // 1. 设置自适应宽高掩码: NSViewWidthSizable (2) | NSViewHeightSizable (16) = 18
            Pointer sel_setAutoresizingMask = getSelector("setAutoresizingMask:");
            objc_msgSend.invoke(void.class, new Object[]{vev, sel_setAutoresizingMask, 18L});

            // 2. 材质设置为 NSVisualEffectMaterialSidebar (7) 或 UnderWindowBackground (2)
            Pointer sel_setMaterial = getSelector("setMaterial:");
            objc_msgSend.invoke(void.class, new Object[]{vev, sel_setMaterial, AppConstants.DEFAULT_MAC_EFFECT_VIEW_MATERIAL});

            // 3. 混合模式设置为 NSVisualEffectBlendingModeBehindWindow (0) - 穿透桌面并实时高斯模糊
            Pointer sel_setBlendingMode = getSelector("setBlendingMode:");
            objc_msgSend.invoke(void.class, new Object[]{vev, sel_setBlendingMode, 0L});

            // 4. 视效状态设置为 NSVisualEffectStateActive (1) - 窗口失焦依然保持优雅毛玻璃
            Pointer sel_setState = getSelector("setState:");
            objc_msgSend.invoke(void.class, new Object[]{vev, sel_setState, 1L});

            // 5. 设置毛玻璃视图的 Alpha 通道 (减薄深色磨砂遮罩，让桌面壁纸高光与色彩充分透出)
            Pointer sel_setAlphaValue = getSelector("setAlphaValue:");
            objc_msgSend.invoke(void.class, new Object[]{vev, sel_setAlphaValue, AppConstants.DEFAULT_MAC_EFFECT_VIEW_ALPHA});

            // 5.1 同步 NSAppearance 深浅外观至毛玻璃视图，防止系统浅色模式下毛玻璃退化为灰白底
            syncWindowAppearance(vev);

            // 6. 插入到 themeFrame 中 contentView 的下方 (NSWindowBelow = -1)
            Pointer sel_addSubviewPositioned = getSelector("addSubview:positioned:relativeTo:");
            objc_msgSend.invoke(void.class, new Object[]{themeFrame, sel_addSubviewPositioned, vev, -1L, contentView});

            cachedVisualEffectView = vev;
            log.info("已成功在底层 NSThemeFrame 嵌入高透毛玻璃 NSVisualEffectView (material={}, alpha={})",
                    AppConstants.DEFAULT_MAC_EFFECT_VIEW_MATERIAL, AppConstants.DEFAULT_MAC_EFFECT_VIEW_ALPHA);
        } catch (Throwable t) {
            log.debug("挂载 NSVisualEffectView 视图异常: {}", t.getMessage());
        }
    }

    /**
     * 动态设置底层 NSVisualEffectView 毛玻璃视图的不透明度 (AlphaValue)。
     *
     * @param alpha 不透明度 (0.0 ~ 1.0)，值越小穿透壁纸越亮、透明度越高
     */
    public static void setVisualEffectAlpha(double alpha) {
        if (!IS_MAC || !nativeInitialized) {
            return;
        }
        final double clampedAlpha = Math.clamp(alpha, 0.0, 1.0);
        dispatchOnMainQueue(context -> {
            try {
                if (cachedVisualEffectView != null) {
                    Pointer sel_setAlphaValue = getSelector("setAlphaValue:");
                    objc_msgSend.invoke(void.class, new Object[]{cachedVisualEffectView, sel_setAlphaValue, clampedAlpha});
                    log.info("动态调整 NSVisualEffectView Alpha 为: {}", clampedAlpha);
                }
            } catch (Throwable t) {
                log.debug("动态调整 NSVisualEffectView Alpha 失败: {}", t.getMessage());
            }
        });
    }

    /**
     * 动态设置底层 NSVisualEffectView 毛玻璃材质 (Material)。
     *
     * @param material 材质代号 (例如 7 = Sidebar, 2 = UnderWindowBackground)
     */
    public static void setVisualEffectMaterial(long material) {
        if (!IS_MAC || !nativeInitialized) {
            return;
        }
        dispatchOnMainQueue(context -> {
            try {
                if (cachedVisualEffectView != null) {
                    Pointer sel_setMaterial = getSelector("setMaterial:");
                    objc_msgSend.invoke(void.class, new Object[]{cachedVisualEffectView, sel_setMaterial, material});
                    log.info("动态调整 NSVisualEffectView Material 为: {}", material);
                }
            } catch (Throwable t) {
                log.debug("动态调整 NSVisualEffectView Material 失败: {}", t.getMessage());
            }
        });
    }

    /**
     * 获取当前底层 NSVisualEffectView 原生视图指针引用。
     */
    public static Pointer getCachedVisualEffectView() {
        return cachedVisualEffectView;
    }

    /**
     * 配置 Swing 目标窗口底层 NSWindow 原生透明透光支持。
     *
     * @param window 目标 Swing 窗口
     */
    public static void enableWindowTranslucency(Window window) {
        if (!IS_MAC || !nativeInitialized || window == null) {
            return;
        }
        dispatchOnMainQueue(context -> {
            Pointer ptr = (cachedMainWindowPtr != null) ? cachedMainWindowPtr : findNSWindowPointer(window);
            if (ptr != null) {
                enableWindowTranslucency(ptr);
            }
        });
    }

    /**
     * 检查目标底层 NSWindow 是否处于全屏模式。
     */
    public static boolean isWindowFullScreen(Pointer windowPtr) {
        if (windowPtr == null) {
            return false;
        }
        try {
            Pointer sel_styleMask = getSelector("styleMask");
            long mask = ((Number) objc_msgSend.invoke(long.class, new Object[]{windowPtr, sel_styleMask})).longValue();
            // NSWindowStyleMaskFullScreen = 1 << 14 = 16384L
            return (mask & (1L << 14)) != 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 当窗口全屏状态变更时的原生架构处理核心（IDEA 全屏模式实现引擎）。
     *
     * @param window       目标 Swing 窗口
     * @param isFullScreen true: 进入全屏; false: 退出全屏返回普通窗口
     */
    public static void onFullScreenChanged(Window window, boolean isFullScreen) {
        if (!IS_MAC || !nativeInitialized || window == null) {
            return;
        }
        activeJavaWindow = window;
        dispatchOnMainQueue(context -> {
            try {
                Pointer windowPtr = (cachedMainWindowPtr != null) ? cachedMainWindowPtr : findNSWindowPointer(window);
                if (windowPtr == null) {
                    return;
                }
                cachedMainWindowPtr = windowPtr;

                if (isFullScreen) {
                    // 1. 抑制 macOS 系统全屏下拉黑条窗口
                    hideToolbarFullScreenWindows();

                    // 2. 在主窗口 contentView 内嵌挂载高保真矢量红绿灯视图
                    installFullScreenButtons(windowPtr, window);

                    // 3. Space 切换过渡动画延迟巡检
                    scheduleDelayedToolbarSuppression();
                } else {
                    // 退出全屏：移除 contentView 上的全屏嵌入控件，交还原生 NSTitlebarView 接管渲染
                    removeFullScreenButtons(windowPtr);
                    adjustWindowButtonsDirectly(windowPtr);
                }
            } catch (Throwable t) {
                log.debug("macOS 全屏状态切换处理异常: {}", t.getMessage());
            }
        });
    }

    /**
     * 抑制并隐藏已存在的系统全屏下拉黑条窗口 (NSToolbarFullScreenWindow)。
     */
    public static void hideToolbarFullScreenWindows() {
        try {
            Pointer nsAppClass = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSApplication"});
            Pointer sel_sharedApp = getSelector("sharedApplication");
            Pointer sharedApp = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{nsAppClass, sel_sharedApp});

            Pointer sel_windows = getSelector("windows");
            Pointer windowsArray = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{sharedApp, sel_windows});

            Pointer sel_count = getSelector("count");
            long count = ((Number) objc_msgSend.invoke(long.class, new Object[]{windowsArray, sel_count})).longValue();

            Pointer toolbarClass = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSToolbarFullScreenWindow"});
            Pointer sel_objectAtIndex = getSelector("objectAtIndex:");
            Pointer sel_isKindOfClass = getSelector("isKindOfClass:");
            Pointer sel_contentView = getSelector("contentView");
            Pointer sel_setHidden = getSelector("setHidden:");
            Pointer sel_setAlphaValue = getSelector("setAlphaValue:");
            Pointer sel_setIgnoresMouseEvents = getSelector("setIgnoresMouseEvents:");

            for (long i = 0; i < count; i++) {
                Pointer w = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{windowsArray, sel_objectAtIndex, i});
                if (w != null && toolbarClass != null) {
                    Number isKind = (Number) objc_msgSend.invoke(byte.class, new Object[]{w, sel_isKindOfClass, toolbarClass});
                    if (isKind != null && isKind.byteValue() != 0) {
                        Pointer contentView = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{w, sel_contentView});
                        if (contentView != null) {
                            objc_msgSend.invoke(void.class, new Object[]{contentView, sel_setHidden, (byte) 1});
                        }
                        objc_msgSend.invoke(void.class, new Object[]{w, sel_setAlphaValue, 0.0});
                        objc_msgSend.invoke(void.class, new Object[]{w, sel_setIgnoresMouseEvents, (byte) 1});
                    }
                }
            }
        } catch (Throwable t) {
            log.debug("隐藏全屏工具栏窗口失败: {}", t.getMessage());
        }
    }

    /**
     * 在全屏 Space 切换动画期间调度延迟巡检抑制。
     */
    private static void scheduleDelayedToolbarSuppression() {
        int[] delays = {150, 400, 800};
        for (int delay : delays) {
            fsScheduler.schedule(() -> {
                dispatchOnMainQueue(ctx -> hideToolbarFullScreenWindows());
            }, delay, TimeUnit.MILLISECONDS);
        }
    }

    /**
     * 动态注册高保真全屏红绿灯矢量视图类 BoviniFSButtonsView。
     */
    private static Pointer getOrCreateFSButtonsViewClass() {
        if (!nativeInitialized) {
            return null;
        }
        Pointer existingCls = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"BoviniFSButtonsView"});
        if (existingCls != null) {
            return existingCls;
        }
        MAC_LOCK.lock();
        try {
            existingCls = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"BoviniFSButtonsView"});
            if (existingCls != null) {
                return existingCls;
            }
            try {
                Pointer superCls = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSView"});
                Pointer newCls = (Pointer) objc_allocateClassPair.invoke(Pointer.class, new Object[]{superCls, "BoviniFSButtonsView", 0L});
                if (newCls != null) {
                    Pointer sel_drawRect = getSelector("drawRect:");
                    Pointer sel_mouseEntered = getSelector("mouseEntered:");
                    Pointer sel_mouseExited = getSelector("mouseExited:");
                    Pointer sel_mouseDown = getSelector("mouseDown:");

                    class_addMethod.invoke(boolean.class, new Object[]{newCls, sel_drawRect, fsDrawRectCallback, "v@:{CGRect={CGPoint=dd}{CGSize=dd}}"});
                    class_addMethod.invoke(boolean.class, new Object[]{newCls, sel_mouseEntered, fsMouseEnteredCallback, "v@:@"});
                    class_addMethod.invoke(boolean.class, new Object[]{newCls, sel_mouseExited, fsMouseExitedCallback, "v@:@"});
                    class_addMethod.invoke(boolean.class, new Object[]{newCls, sel_mouseDown, fsMouseDownCallback, "v@:@"});

                    objc_registerClassPair.invoke(void.class, new Object[]{newCls});
                    log.info("已成功注册 macOS 原生全屏高保真红绿灯视图类 BoviniFSButtonsView");
                    return newCls;
                }
            } catch (Throwable t) {
                log.warn("动态注册 BoviniFSButtonsView 失败，降级采用标准 NSView: {}", t.getMessage());
            }
            return (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSView"});
        } finally {
            MAC_LOCK.unlock();
        }
    }

    /**
     * 在主窗口 contentView 内嵌挂载高保真红绿灯控制器（完全复刻 IntelliJ IDEA 全屏实现）。
     */
    private static void installFullScreenButtons(Pointer win, Window javaWindow) {
        if (win == null) {
            return;
        }
        // 核心安全前置校验：若窗口当前并未真正处于 macOS 原生 Spaces 全屏模式，严禁挂载全屏红绿灯，并彻底清理残留
        if (!isWindowFullScreen(win)) {
            removeFullScreenButtons(win);
            return;
        }
        try {
            removeFullScreenButtons(win);

            Pointer sel_contentView = getSelector("contentView");
            Pointer contentView = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{win, sel_contentView});
            if (contentView == null) {
                return;
            }

            Pointer sel_frame = getSelector("frame");
            NSRectStruct contentFrame = MacAppKitBridge.INSTANCE.objc_msgSend(contentView, sel_frame);
            double contentHeight = (contentFrame != null && contentFrame.height > 0) ? contentFrame.height : javaWindow.getHeight();

            // 容器高度 22px，顶栏高 42px，垂直中心为 21px
            // 视图放置于 y = contentHeight - 32.0，其内部 12px 按钮垂直居中在 21px 中心线
            // 视图放置于 x = 9.0，其内部 12px 按钮位于 x=4.0，首个按钮物理原点严格在 13.0px
            double viewX = 9.0;
            double viewY = contentHeight - 32.0;
            double viewWidth = 62.0;
            double viewHeight = 22.0;

            Pointer clsFSView = getOrCreateFSButtonsViewClass();
            Pointer sel_alloc = getSelector("alloc");
            Pointer sel_initWithFrame = getSelector("initWithFrame:");
            Pointer allocated = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsFSView, sel_alloc});

            fullScreenButtonsView = MacAppKitBridge.INSTANCE.objc_msgSend(allocated, sel_initWithFrame,
                    new NSRectStruct(viewX, viewY, viewWidth, viewHeight));

            // autoresizingMask = NSViewMinYMargin | NSViewMaxXMargin = 8 | 4 = 12
            Pointer sel_setAutoresizingMask = getSelector("setAutoresizingMask:");
            objc_msgSend.invoke(void.class, new Object[]{fullScreenButtonsView, sel_setAutoresizingMask, 12L});

            // 启用图层并设置最顶层 zPosition = 1000.0，杜绝 Swing 绘制图层遮蔽
            Pointer sel_setWantsLayer = getSelector("setWantsLayer:");
            objc_msgSend.invoke(void.class, new Object[]{fullScreenButtonsView, sel_setWantsLayer, (byte) 1});
            Pointer sel_layer = getSelector("layer");
            Pointer layer = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{fullScreenButtonsView, sel_layer});
            if (layer != null) {
                Pointer sel_setZPosition = getSelector("setZPosition:");
                objc_msgSend.invoke(void.class, new Object[]{layer, sel_setZPosition, 1000.0});
            }

            // 挂载 NSTrackingArea 侦听鼠标进入/离开
            Pointer clsNSTrackingArea = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSTrackingArea"});
            Pointer trackingAreaAlloc = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{clsNSTrackingArea, sel_alloc});
            Pointer sel_initWithRect = getSelector("initWithRect:options:owner:userInfo:");

            // NSTrackingMouseEnteredAndExited (0x01) | NSTrackingMouseMoved (0x02) | NSTrackingActiveAlways (0x80) | NSTrackingInVisibleRect (0x200)
            long trackingOptions = 0x01L | 0x02L | 0x80L | 0x200L;
            Pointer trackingArea = MacAppKitBridge.INSTANCE.objc_msgSend(
                    trackingAreaAlloc,
                    sel_initWithRect,
                    new NSRectStruct(0, 0, viewWidth, viewHeight),
                    trackingOptions,
                    fullScreenButtonsView,
                    null);

            if (trackingArea != null) {
                Pointer sel_addTrackingArea = getSelector("addTrackingArea:");
                objc_msgSend.invoke(void.class, new Object[]{fullScreenButtonsView, sel_addTrackingArea, trackingArea});
            }

            fsButtonsHovered = false;

            Pointer sel_addSubview = getSelector("addSubview:");
            objc_msgSend.invoke(void.class, new Object[]{contentView, sel_addSubview, fullScreenButtonsView});
            log.info("已在全屏工作区内成功挂载高保真红绿灯控制器 (x={}, y={})", viewX, viewY);
        } catch (Throwable t) {
            log.debug("挂载全屏红绿灯控制器失败: {}", t.getMessage());
        }
    }

    /**
     * 移除全屏嵌入式红绿灯控制器。
     */
    private static void removeFullScreenButtons() {
        removeFullScreenButtons(cachedMainWindowPtr);
    }

    private static void removeFullScreenButtons(Pointer win) {
        if (fullScreenButtonsView == null) {
            return;
        }
        MAC_LOCK.lock();
        try {
            if (fullScreenButtonsView == null) {
                return;
            }
            // 1. 立即设置 setHidden:YES，切断当前渲染管线
            Pointer sel_setHidden = getSelector("setHidden:");
            objc_msgSend.invoke(void.class, new Object[]{fullScreenButtonsView, sel_setHidden, (byte) 1});

            // 2. 切断 CoreAnimation 图层关联
            Pointer sel_layer = getSelector("layer");
            Pointer layer = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{fullScreenButtonsView, sel_layer});
            if (layer != null) {
                Pointer sel_removeFromSuperlayer = getSelector("removeFromSuperlayer");
                objc_msgSend.invoke(void.class, new Object[]{layer, sel_removeFromSuperlayer});
            }

            // 3. 移除绑定的所有 NSTrackingArea，杜绝事件追踪残留
            Pointer sel_trackingAreas = getSelector("trackingAreas");
            Pointer trackingAreas = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{fullScreenButtonsView, sel_trackingAreas});
            if (trackingAreas != null) {
                Pointer sel_count = getSelector("count");
                long tCount = ((Number) objc_msgSend.invoke(long.class, new Object[]{trackingAreas, sel_count})).longValue();
                Pointer sel_objectAtIndex = getSelector("objectAtIndex:");
                Pointer sel_removeTrackingArea = getSelector("removeTrackingArea:");
                for (long t = tCount - 1; t >= 0; t--) {
                    Pointer ta = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{trackingAreas, sel_objectAtIndex, t});
                    if (ta != null) {
                        objc_msgSend.invoke(void.class, new Object[]{fullScreenButtonsView, sel_removeTrackingArea, ta});
                    }
                }
            }

            // 4. 从父视图移除
            Pointer sel_removeFromSuperview = getSelector("removeFromSuperview");
            objc_msgSend.invoke(void.class, new Object[]{fullScreenButtonsView, sel_removeFromSuperview});
            log.info("已彻底移除全屏嵌入式红绿灯控制器");
        } catch (Throwable t) {
            log.debug("移除全屏红绿灯控制器失败: {}", t.getMessage());
        } finally {
            fullScreenButtonsView = null;
            fsButtonsHovered = false;
            MAC_LOCK.unlock();
        }
    }

    /**
     * 挂载 NSTitlebarView 的 layout 方法拦截器 (Method Swizzling)。
     */
    private static void installTitlebarLayoutSwizzle() {
        if (swizzleInstalled) {
            return;
        }
        MAC_LOCK.lock();
        try {
            if (swizzleInstalled) {
                return;
            }
            Pointer titlebarCls = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSTitlebarView"});
            if (titlebarCls == null) {
                return;
            }

            Pointer sel_layout = getSelector("layout");
            Pointer layoutMethod = (Pointer) class_getInstanceMethod.invoke(Pointer.class, new Object[]{titlebarCls, sel_layout});
            if (layoutMethod == null) {
                return;
            }

            originalLayoutImp = (Pointer) method_getImplementation.invoke(Pointer.class, new Object[]{layoutMethod});
            if (originalLayoutImp == null) {
                return;
            }

            // 核心钩子：AppKit 原生布局完成之后，立即在同一渲染帧内无缝重定位三颗红绿灯按钮
            swizzledLayoutCallback = (self, op) -> {
                try {
                    Function.getFunction(originalLayoutImp).invoke(void.class, new Object[]{self, op});
                    repositionButtonsInTitlebarView(self);
                } catch (Throwable t) {
                    log.trace("swizzledLayoutCallback 异常: {}", t.getMessage());
                }
            };

            method_setImplementation.invoke(Pointer.class, new Object[]{layoutMethod, swizzledLayoutCallback});
            swizzleInstalled = true;
            log.info("已成功启用 macOS NSTitlebarView 零抖动原生渲染引擎拦截器");

        } catch (Throwable t) {
            log.debug("安装 NSTitlebarView layout 拦截器失败: {}", t.getMessage());
        } finally {
            MAC_LOCK.unlock();
        }
    }

    /**
     * 在 NSTitlebarView 的 layout 内部直接微调按钮坐标，与 GPU 渲染 100% 同步，零抖动。
     */
    private static void repositionButtonsInTitlebarView(Pointer titlebarView) {
        if (titlebarView == null) {
            return;
        }
        try {
            Pointer sel_window = getSelector("window");
            Pointer windowPtr = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{titlebarView, sel_window});
            if (windowPtr == null) {
                return;
            }

            Pointer sel_standardWindowButton = getSelector("standardWindowButton:");
            Pointer sel_setTranslates = getSelector("setTranslatesAutoresizingMaskIntoConstraints:");

            Pointer closeBtn = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{windowPtr, sel_standardWindowButton, (long) BUTTON_CLOSE_INDEX});
            Pointer minBtn = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{windowPtr, sel_standardWindowButton, (long) BUTTON_MINIATURIZE_INDEX});
            Pointer zoomBtn = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{windowPtr, sel_standardWindowButton, (long) BUTTON_ZOOM_INDEX});

            if (closeBtn == null && minBtn == null && zoomBtn == null) {
                return;
            }

            // 1. 检查本地坐标系朝向
            Pointer sel_isFlipped = getSelector("isFlipped");
            Number flippedNum = (Number) objc_msgSend.invoke(byte.class, new Object[]{titlebarView, sel_isFlipped});
            boolean isFlipped = flippedNum != null && flippedNum.byteValue() != 0;

            Pointer sel_frame = getSelector("frame");
            NSRectStruct tbFrame = MacAppKitBridge.INSTANCE.objc_msgSend(titlebarView, sel_frame);
            double tbHeight = (tbFrame != null && tbFrame.height > 0) ? tbFrame.height : 32.0;

            // 2. 动态计算 Y 坐标：区分主窗口与对话框窗口
            double targetY;
            if (cachedMainWindowPtr != null && windowPtr.equals(cachedMainWindowPtr)) {
                // 主窗口保持基于 42px 顶栏的微调坐标
                targetY = isFlipped
                        ? (DEFAULT_TITLEBAR_BASE_Y + currentOffsetY)
                        : (DEFAULT_TITLEBAR_BASE_Y - currentOffsetY);
            } else {
                // 对话框窗口：目标是将红绿灯垂直居中于 34px (或指定的 titleBarHeight) 的自定义标题栏区域内
                // 标准红绿灯高度为 14px，其理论目标上边距 targetTopMargin = (titleBarHeight - 14.0) / 2.0 (34px 时为 10.0px)
                Double registeredTopMargin = windowTargetYMap.get(windowPtr);
                double targetTopMargin = (registeredTopMargin != null) ? registeredTopMargin : 10.0;
                // AppKit 坐标系统转换并加入 1.0pt 视觉中线光学修正：
                // 1. macOS 原生按钮 Frame 为 14x14pt，但内部色彩圆形直径为 12x12pt (带 1pt 上下留白)；
                // 2. 标题文字（如中文字符“设置”）基于字体基线排版，视觉重心较理论 Frame 略高约 1.0pt；
                // 3. 标题栏底边含有 1px 分割线，使得实际标题栏内容区高度为 33px。
                // 向上平移 1.0pt 使红绿灯色彩圆形中线与文字视觉中线达到绝对齐平。
                double opticalOffset = 1.0;
                targetY = isFlipped
                        ? Math.max(0.0, targetTopMargin - opticalOffset)
                        : Math.max(0.0, tbHeight - targetTopMargin - 14.0 + opticalOffset);
            }

            // 3. 精确设定按钮物理像素原点（单个按钮独立安全设定，防止对话框缺失部分按钮导致全部失效）
            Pointer sel_setFrameOrigin = getSelector("setFrameOrigin:");
            if (closeBtn != null) {
                objc_msgSend.invoke(void.class, new Object[]{closeBtn, sel_setTranslates, (byte) 1});
                callSetFrameOrigin(closeBtn, sel_setFrameOrigin, DEFAULT_FIRST_BUTTON_X, targetY);
            }
            if (minBtn != null) {
                objc_msgSend.invoke(void.class, new Object[]{minBtn, sel_setTranslates, (byte) 1});
                callSetFrameOrigin(minBtn, sel_setFrameOrigin, DEFAULT_FIRST_BUTTON_X + DEFAULT_BUTTON_SPACING, targetY);
            }
            if (zoomBtn != null) {
                objc_msgSend.invoke(void.class, new Object[]{zoomBtn, sel_setTranslates, (byte) 1});
                callSetFrameOrigin(zoomBtn, sel_setFrameOrigin, DEFAULT_FIRST_BUTTON_X + (DEFAULT_BUTTON_SPACING * 2), targetY);
            }

            if (log.isDebugEnabled() && closeBtn != null) {
                NSRectStruct finalBtnFrame = MacAppKitBridge.INSTANCE.objc_msgSend(closeBtn, sel_frame);
                log.debug("微调红绿灯完成: windowPtr={}, isMain={}, tbHeight={}, targetY={}, closeBtnFrame=[{}, {}, {}, {}]",
                        windowPtr, (cachedMainWindowPtr != null && windowPtr.equals(cachedMainWindowPtr)),
                        tbHeight, targetY,
                        (finalBtnFrame != null ? finalBtnFrame.x : -1),
                        (finalBtnFrame != null ? finalBtnFrame.y : -1),
                        (finalBtnFrame != null ? finalBtnFrame.width : -1),
                        (finalBtnFrame != null ? finalBtnFrame.height : -1));
            }

        } catch (Throwable t) {
            log.trace("repositionButtonsInTitlebarView 异常: {}", t.getMessage());
        }
    }

    /**
     * 直接调整指定 NSWindow 的红绿灯位置。
     */
    private static void adjustWindowButtonsDirectly(Pointer windowPtr) {
        try {
            Pointer sel_standardWindowButton = getSelector("standardWindowButton:");
            Pointer sel_superview = getSelector("superview");

            Pointer closeBtn = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{windowPtr, sel_standardWindowButton, (long) BUTTON_CLOSE_INDEX});
            if (closeBtn != null) {
                Pointer titlebarView = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{closeBtn, sel_superview});
                if (titlebarView != null) {
                    repositionButtonsInTitlebarView(titlebarView);
                }
            }
        } catch (Throwable t) {
            log.trace("adjustWindowButtonsDirectly 异常: {}", t.getMessage());
        }
    }

    /**
     * 主题实时热切换后，通过 GCD 主线程队列将当前深浅外观模式安全同步至 macOS NSApplication、所有活跃 NSWindow 及主窗口毛玻璃视图。
     */
    public static void syncAllWindowsAppearance() {
        if (!IS_MAC || !nativeInitialized || GraphicsEnvironment.isHeadless()) {
            return;
        }
        final boolean dark = ThemeUtils.isDark();
        final String appearanceName = dark ? APPEARANCE_DARK_AQUA : APPEARANCE_AQUA;
        System.setProperty("apple.awt.application.appearance", appearanceName);

        dispatchOnMainQueue(ctx -> {
            try {
                Pointer nsStringClass = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSString"});
                Pointer sel_stringWithUTF8 = getSelector("stringWithUTF8String:");
                Pointer appearanceNameStr = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{nsStringClass, sel_stringWithUTF8, appearanceName});

                Pointer nsAppearanceClass = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSAppearance"});
                Pointer sel_appearanceNamed = getSelector("appearanceNamed:");
                Pointer appearance = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{nsAppearanceClass, sel_appearanceNamed, appearanceNameStr});
                if (appearance == null) {
                    return;
                }
                Pointer sel_setAppearance = getSelector("setAppearance:");

                // 1. 同步 NSApplication 全局外观（使菜单栏、系统原生弹框即时响应）
                Pointer nsAppClass = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSApplication"});
                Pointer sel_sharedApp = getSelector("sharedApplication");
                Pointer nsApp = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{nsAppClass, sel_sharedApp});
                if (nsApp != null) {
                    objc_msgSend.invoke(void.class, new Object[]{nsApp, sel_setAppearance, appearance});

                    // 2. 遍历 [NSApp windows] 同步全部活跃原生窗口
                    Pointer sel_windows = getSelector("windows");
                    Pointer windowsArray = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{nsApp, sel_windows});
                    if (windowsArray != null) {
                        Pointer sel_count = getSelector("count");
                        Pointer sel_objectAtIndex = getSelector("objectAtIndex:");
                        long count = ((Number) objc_msgSend.invoke(long.class, new Object[]{windowsArray, sel_count})).longValue();
                        for (long i = 0; i < count; i++) {
                            Pointer winPtr = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{windowsArray, sel_objectAtIndex, i});
                            if (winPtr != null) {
                                objc_msgSend.invoke(void.class, new Object[]{winPtr, sel_setAppearance, appearance});
                            }
                        }
                    }
                }

                // 3. 同步缓存的主窗口毛玻璃背景视图
                if (cachedVisualEffectView != null) {
                    objc_msgSend.invoke(void.class, new Object[]{cachedVisualEffectView, sel_setAppearance, appearance});
                }
            } catch (Throwable t) {
                log.debug("全局同步 macOS NSAppearance 外观模式跳过: {}", t.getMessage());
            }
        });
    }

    /**
     * 立即同步当前应用深浅主题至 macOS {@code NSApplication}（确保原生访达 {@code NSOpenPanel}/{@code NSSavePanel}
     * 与系统原生菜单/弹窗始终与 BoviniShell 深浅主题严格一致）。
     */
    public static void syncApplicationAppearance() {
        if (!IS_MAC || GraphicsEnvironment.isHeadless()) {
            return;
        }
        final boolean dark = ThemeUtils.isDark();
        final String appearanceName = dark ? APPEARANCE_DARK_AQUA : APPEARANCE_AQUA;
        System.setProperty("apple.awt.application.appearance", appearanceName);
        if (!nativeInitialized) {
            return;
        }
        dispatchOnMainQueue(ctx -> applyApplicationAppearanceOnMainThread(appearanceName));
    }

    private static void applyApplicationAppearanceOnMainThread(String appearanceName) {
        try {
            Pointer nsStringClass = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSString"});
            Pointer sel_stringWithUTF8 = getSelector("stringWithUTF8String:");
            Pointer appearanceNameStr = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{nsStringClass, sel_stringWithUTF8, appearanceName});

            Pointer nsAppearanceClass = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSAppearance"});
            Pointer sel_appearanceNamed = getSelector("appearanceNamed:");
            Pointer appearance = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{nsAppearanceClass, sel_appearanceNamed, appearanceNameStr});
            if (appearance == null) {
                return;
            }
            Pointer sel_setAppearance = getSelector("setAppearance:");
            Pointer nsAppClass = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSApplication"});
            Pointer sel_sharedApp = getSelector("sharedApplication");
            Pointer nsApp = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{nsAppClass, sel_sharedApp});
            if (nsApp != null) {
                objc_msgSend.invoke(void.class, new Object[]{nsApp, sel_setAppearance, appearance});
            }
        } catch (Throwable t) {
            log.debug("同步 macOS NSApplication 外观模式跳过: {}", t.getMessage());
        }
    }

    /**
     * 将当前应用深色模式同步至底层 NSApplication 与 NSWindow 的 NSAppearance。
     */
    private static void syncWindowAppearance(Pointer windowPtr) {
        try {
            boolean dark = ThemeUtils.isDark();
            String appearanceName = dark ? APPEARANCE_DARK_AQUA : APPEARANCE_AQUA;
            System.setProperty("apple.awt.application.appearance", appearanceName);

            Pointer nsStringClass = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSString"});
            Pointer sel_stringWithUTF8 = getSelector("stringWithUTF8String:");
            Pointer appearanceNameStr = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{nsStringClass, sel_stringWithUTF8, appearanceName});

            Pointer nsAppearanceClass = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSAppearance"});
            Pointer sel_appearanceNamed = getSelector("appearanceNamed:");
            Pointer appearance = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{nsAppearanceClass, sel_appearanceNamed, appearanceNameStr});

            if (appearance != null) {
                Pointer sel_setAppearance = getSelector("setAppearance:");
                // 同步至 NSApplication 全局外观，确保原生访达 NSOpenPanel / NSSavePanel 与应用主题完全一致
                Pointer nsAppClass = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSApplication"});
                Pointer sel_sharedApp = getSelector("sharedApplication");
                Pointer nsApp = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{nsAppClass, sel_sharedApp});
                if (nsApp != null) {
                    objc_msgSend.invoke(void.class, new Object[]{nsApp, sel_setAppearance, appearance});
                }
                objc_msgSend.invoke(void.class, new Object[]{windowPtr, sel_setAppearance, appearance});
                if (cachedVisualEffectView != null && windowPtr.equals(cachedMainWindowPtr)) {
                    objc_msgSend.invoke(void.class, new Object[]{cachedVisualEffectView, sel_setAppearance, appearance});
                }
            }
        } catch (Throwable t) {
            log.debug("同步 NSAppearance 外观模式跳过: {}", t.getMessage());
        }
    }

    /**
     * 针对 macOS ARM64 / x86_64 ABI，以安全兼容方式调用 setFrameOrigin:
     * 内置坐标防抖比对机制：若目标坐标与当前物理坐标完全一致，跳过底层调用，杜绝触发 AppKit needsLayout 级联重新排版。
     */
    private static void callSetFrameOrigin(Pointer button, Pointer sel_setFrameOrigin, double x, double y) {
        if (button == null || sel_setFrameOrigin == null) {
            return;
        }
        try {
            Pointer sel_frame = getSelector("frame");
            NSRectStruct currentFrame = MacAppKitBridge.INSTANCE.objc_msgSend(button, sel_frame);
            if (currentFrame != null
                    && Math.abs(currentFrame.x - x) < 0.2
                    && Math.abs(currentFrame.y - y) < 0.2) {
                // 物理坐标已精确对齐，直接跳过 setFrameOrigin: 杜绝重排振荡
                return;
            }
            MacAppKitBridge.INSTANCE.objc_msgSend(button, sel_setFrameOrigin, new NSPointStruct(x, y));
        } catch (Throwable t) {
            log.trace("callSetFrameOrigin 异常: {}", t.getMessage());
        }
    }

    /**
     * 获取指定名称的 Objective-C Selector 指针。
     */
    private static Pointer getSelector(String name) {
        return (Pointer) sel_registerName.invoke(Pointer.class, new Object[]{name});
    }

    /**
     * 从当前 NSApplication 中定位与当前 Java Window 匹配的 NSWindow 底层指针。
     */
    private static Pointer findNSWindowPointer(Window window) {
        if (!nativeInitialized) {
            return null;
        }
        try {
            Pointer nsAppClass = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSApplication"});
            Pointer sel_sharedApp = getSelector("sharedApplication");
            Pointer sharedApp = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{nsAppClass, sel_sharedApp});

            Pointer sel_windows = getSelector("windows");
            Pointer windowsArray = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{sharedApp, sel_windows});

            Pointer sel_count = getSelector("count");
            long count = ((Number) objc_msgSend.invoke(long.class, new Object[]{windowsArray, sel_count})).longValue();

            Pointer sel_objectAtIndex = getSelector("objectAtIndex:");
            Pointer sel_isVisible = getSelector("isVisible");
            Pointer sel_className = getSelector("className");
            Pointer sel_UTF8String = getSelector("UTF8String");
            Pointer sel_title = getSelector("title");

            String expectedTitle = null;
            if (window instanceof Frame) {
                expectedTitle = ((Frame) window).getTitle();
            } else if (window instanceof Dialog) {
                expectedTitle = ((Dialog) window).getTitle();
            }

            Pointer firstVisible = null;
            Pointer nonMainCandidate = null;

            for (long i = 0; i < count; i++) {
                Pointer win = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{windowsArray, sel_objectAtIndex, i});
                if (win != null) {
                    Pointer classNameObj = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{win, sel_className});
                    Pointer utf8Ptr = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{classNameObj, sel_UTF8String});
                    String className = utf8Ptr != null ? utf8Ptr.getString(0) : "";

                    // 严格跳过全屏下拉黑条与鼠标探测虚拟窗口
                    if (className.contains("FullScreen") || className.contains("Detection")) {
                        continue;
                    }

                    // 1. 若设置了标题且匹配，则为最精确目标（此时无论底层窗口是否已完成显示映射直接返回，
                    // 确保在 addNotify() 阶段即可提前绑定透明度与毛玻璃，彻底杜绝首帧纯黑闪屏）
                    if (expectedTitle != null && !expectedTitle.isEmpty()) {
                        Pointer titleObj = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{win, sel_title});
                        if (titleObj != null) {
                            Pointer titleUtf8 = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{titleObj, sel_UTF8String});
                            if (titleUtf8 != null && expectedTitle.equals(titleUtf8.getString(0))) {
                                return win;
                            }
                        }
                    }

                    boolean visible = ((Number) objc_msgSend.invoke(byte.class, new Object[]{win, sel_isVisible})).byteValue() != 0;
                    if (!visible && count > 1) {
                        continue;
                    }

                    if (firstVisible == null) {
                        firstVisible = win;
                    }

                    // 如果当前查找的是非主窗口（例如对话框），记录非主窗口指针备选
                    if (cachedMainWindowPtr != null && !win.equals(cachedMainWindowPtr)) {
                        nonMainCandidate = win;
                    }
                }
            }

            if (window != null && activeJavaWindow != null && !window.equals(activeJavaWindow)) {
                return nonMainCandidate;
            }
            if (window instanceof Dialog) {
                return nonMainCandidate;
            }
            return firstVisible;
        } catch (Throwable t) {
            log.debug("查找 NSWindow 指针失败: {}", t.getMessage());
        }
        return null;
    }

    /**
     * GCD (libdispatch) 调度接口，确保 AppKit 几何与约束调用 100% 运行在系统主线程。
     */
    public interface LibDispatch extends Library {
        LibDispatch INSTANCE = Native.load("System", LibDispatch.class);

        void dispatch_async_f(Pointer queue, Pointer context, DispatchCallback work);

        interface DispatchCallback extends Callback {
            void callback(Pointer context);
        }
    }

    /**
     * JNA 桥接接口，用于向 Objective-C 发送携带复杂参数与结构体的值传递消息。
     */
    public interface MacAppKitBridge extends Library {
        MacAppKitBridge INSTANCE = Native.load("objc", MacAppKitBridge.class);

        void objc_msgSend(Pointer receiver, Pointer selector, NSPointStruct point);

        Pointer objc_msgSend(Pointer receiver, Pointer selector, NSRectStruct rect);

        Pointer objc_msgSend(Pointer receiver, Pointer selector, NSRectStruct rect, long options, Pointer owner, Pointer userInfo);

        NSRectStruct objc_msgSend(Pointer receiver, Pointer selector);
    }

    /**
     * macOS NSPoint 结构体定义 (按值传递给 AppKit)。
     */
    @Structure.FieldOrder({"x", "y"})
    public static class NSPointStruct extends Structure implements Structure.ByValue {
        public double x;
        public double y;

        public NSPointStruct() {
        }

        public NSPointStruct(double x, double y) {
            this.x = x;
            this.y = y;
        }
    }

    /**
     * macOS NSRect 结构体定义 (按值传递给 AppKit)。
     */
    @Structure.FieldOrder({"x", "y", "width", "height"})
    public static class NSRectStruct extends Structure implements Structure.ByValue {
        public double x;
        public double y;
        public double width;
        public double height;

        public NSRectStruct() {
        }

        public NSRectStruct(double x, double y, double width, double height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }
    }
}
