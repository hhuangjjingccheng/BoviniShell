package com.jgl.bovinishell.utils;

import com.sun.jna.Callback;
import com.sun.jna.Function;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Window;
import java.awt.event.HierarchyEvent;

/**
 * macOS 原生窗口高阶控制器 (MacWindowUtils)
 * <p>
 * 基于 macOS AppKit / Objective-C Runtime (libobjc.A.dylib) 与 Method Swizzling 架构：
 * 1. 深度拦截 NSTitlebarView 的 -[NSTitlebarView layout] 原生布局生命周期；
 * 2. 在 AppKit 每一帧渲染前（包含双击顶栏铺满全屏、窗口缩放、最大化/恢复动画）同步锁定红绿灯的精确像素坐标；
 * 3. 彻底消除由于 Java 异步事件与系统渲染时间差导致的“红绿灯抖动后复位”问题；
 * 4. 严格基于父视图 NSTitlebarView 本地 28px 局部坐标系计算垂直位移；
 * 5. 自动适配系统深色外观 (NSAppearanceNameDarkAqua)，保障深色主题下图标的高清对比度。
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
    private static Pointer mainQueue;
    private static boolean nativeInitialized = false;

    private static volatile double currentOffsetY = 2.0;
    private static volatile boolean swizzleInstalled = false;
    private static Pointer originalLayoutImp = null;
    private static LayoutCallback swizzledLayoutCallback = null;

    /**
     * NSTitlebarView layout 方法的回调签名。
     */
    public interface LayoutCallback extends Callback {
        void callback(Pointer self, Pointer op);
    }

    static {
        if (IS_MAC) {
            try {
                objc_msgSend = Function.getFunction("objc", "objc_msgSend");
                objc_getClass = Function.getFunction("objc", "objc_getClass");
                sel_registerName = Function.getFunction("objc", "sel_registerName");
                class_getInstanceMethod = Function.getFunction("objc", "class_getInstanceMethod");
                method_getImplementation = Function.getFunction("objc", "method_getImplementation");
                method_setImplementation = Function.getFunction("objc", "method_setImplementation");
                mainQueue = NativeLibrary.getInstance("System").getGlobalVariableAddress("_dispatch_main_q");
                nativeInitialized = true;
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
     * 为指定的 Swing 顶层窗口配置 macOS 原生深色模式与红绿灯零抖动微移对齐。
     *
     * @param window  Swing 窗口对象 (如 MainWindow / JFrame)
     * @param offsetY 向下垂直偏移像素量 (推荐 2 像素)
     */
    public static void applyTrafficLightsOffset(Window window, int offsetY) {
        if (!IS_MAC || !nativeInitialized || window == null) {
            return;
        }

        currentOffsetY = offsetY;

        // 窗口就绪时一次性注入原生 Swizzle 拦截与外观同步
        window.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && window.isShowing()) {
                SwingUtilities.invokeLater(() -> triggerInitialAdjustment(window));
            }
        });

        if (window instanceof JFrame frame) {
            frame.getRootPane().addPropertyChangeListener("apple.awt.fullscreenMode", e -> {
                SwingUtilities.invokeLater(() -> triggerInitialAdjustment(window));
            });
        }

        if (window.isShowing()) {
            SwingUtilities.invokeLater(() -> triggerInitialAdjustment(window));
        }
    }

    /**
     * 派发至 macOS 原生主线程 (Thread 0 / AppKit RunLoop) 执行初始化与 Swizzle 挂载。
     */
    private static void triggerInitialAdjustment(Window window) {
        if (mainQueue == null) {
            return;
        }
        LibDispatch.INSTANCE.dispatch_async_f(mainQueue, null, context -> doInitOnMainThread(window));
    }

    /**
     * 运行在 macOS 主线程上的底层初始化与 Swizzle 安装逻辑。
     */
    private static void doInitOnMainThread(Window window) {
        try {
            Pointer windowPtr = findNSWindowPointer(window);
            if (windowPtr == null) {
                return;
            }

            // 1. 同步 macOS 原生深色/浅色外观模式 (NSAppearance)
            syncWindowAppearance(windowPtr);

            // 2. 安装 NSTitlebarView 的全局 layout 拦截钩子 (确保每一帧 0 延迟同步对齐)
            installTitlebarLayoutSwizzle();

            // 3. 执行一次直接定位
            adjustWindowButtonsDirectly(windowPtr);

        } catch (Throwable t) {
            log.debug("macOS 窗口控制器初始化跳过: {}", t.getMessage());
        }
    }

    /**
     * 挂载 NSTitlebarView 的 layout 方法拦截器 (Method Swizzling)。
     */
    private static synchronized void installTitlebarLayoutSwizzle() {
        if (swizzleInstalled) {
            return;
        }
        try {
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
                } catch (Throwable ignored) {
                }
            };

            method_setImplementation.invoke(Pointer.class, new Object[]{layoutMethod, swizzledLayoutCallback});
            swizzleInstalled = true;
            log.info("已成功启用 macOS NSTitlebarView 零抖动原生渲染引擎拦截器");

        } catch (Throwable t) {
            log.debug("安装 NSTitlebarView layout 拦截器失败: {}", t.getMessage());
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

            if (closeBtn == null || minBtn == null || zoomBtn == null) {
                return;
            }

            // 1. 解除单体约束
            objc_msgSend.invoke(void.class, new Object[]{closeBtn, sel_setTranslates, (byte) 1});
            objc_msgSend.invoke(void.class, new Object[]{minBtn, sel_setTranslates, (byte) 1});
            objc_msgSend.invoke(void.class, new Object[]{zoomBtn, sel_setTranslates, (byte) 1});

            // 2. 检查本地坐标系朝向
            Pointer sel_isFlipped = getSelector("isFlipped");
            Number flippedNum = (Number) objc_msgSend.invoke(byte.class, new Object[]{titlebarView, sel_isFlipped});
            boolean isFlipped = flippedNum != null && flippedNum.byteValue() != 0;

            // 3. 在 28px 标题栏空间内微调 Y 坐标
            double targetY = isFlipped
                    ? (DEFAULT_TITLEBAR_BASE_Y + currentOffsetY)
                    : (DEFAULT_TITLEBAR_BASE_Y - currentOffsetY);

            // 4. 精确设定三颗按钮的物理像素原点
            Pointer sel_setFrameOrigin = getSelector("setFrameOrigin:");
            callSetFrameOrigin(closeBtn, sel_setFrameOrigin, DEFAULT_FIRST_BUTTON_X, targetY);
            callSetFrameOrigin(minBtn, sel_setFrameOrigin, DEFAULT_FIRST_BUTTON_X + DEFAULT_BUTTON_SPACING, targetY);
            callSetFrameOrigin(zoomBtn, sel_setFrameOrigin, DEFAULT_FIRST_BUTTON_X + (DEFAULT_BUTTON_SPACING * 2), targetY);

        } catch (Throwable ignored) {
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
        } catch (Throwable ignored) {
        }
    }

    /**
     * 将当前应用深色模式同步至底层 NSWindow 的 NSAppearance。
     */
    private static void syncWindowAppearance(Pointer windowPtr) {
        try {
            boolean dark = ThemeUtils.isDark();
            String appearanceName = dark ? APPEARANCE_DARK_AQUA : APPEARANCE_AQUA;

            Pointer nsStringClass = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSString"});
            Pointer sel_stringWithUTF8 = getSelector("stringWithUTF8String:");
            Pointer appearanceNameStr = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{nsStringClass, sel_stringWithUTF8, appearanceName});

            Pointer nsAppearanceClass = (Pointer) objc_getClass.invoke(Pointer.class, new Object[]{"NSAppearance"});
            Pointer sel_appearanceNamed = getSelector("appearanceNamed:");
            Pointer appearance = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{nsAppearanceClass, sel_appearanceNamed, appearanceNameStr});

            if (appearance != null) {
                Pointer sel_setAppearance = getSelector("setAppearance:");
                objc_msgSend.invoke(void.class, new Object[]{windowPtr, sel_setAppearance, appearance});
            }
        } catch (Throwable t) {
            log.debug("同步 NSAppearance 外观模式跳过: {}", t.getMessage());
        }
    }

    /**
     * 针对 macOS ARM64 / x86_64 ABI，以安全兼容方式调用 setFrameOrigin:
     */
    private static void callSetFrameOrigin(Pointer button, Pointer sel_setFrameOrigin, double x, double y) {
        if (button == null || sel_setFrameOrigin == null) {
            return;
        }
        try {
            MacAppKitBridge.INSTANCE.objc_msgSend(button, sel_setFrameOrigin, new NSPointStruct(x, y));
        } catch (Throwable ignored) {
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

            for (long i = 0; i < count; i++) {
                Pointer win = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{windowsArray, sel_objectAtIndex, i});
                if (win != null) {
                    boolean visible = ((Number) objc_msgSend.invoke(byte.class, new Object[]{win, sel_isVisible})).byteValue() != 0;
                    if (visible || count == 1) {
                        return win;
                    }
                }
            }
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
}
