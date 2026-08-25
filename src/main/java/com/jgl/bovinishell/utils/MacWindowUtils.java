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
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.HierarchyEvent;

/**
 * macOS 原生窗口高阶控制器 (MacWindowUtils)
 * <p>
 * 基于 macOS AppKit / Objective-C Runtime (libobjc.A.dylib) 与 GCD 调度机制：
 * 1. 自动适配深色模式（NSAppearanceNameDarkAqua），确保红绿灯在深色背景下以高对比度、清晰的色彩正常渲染；
 * 2. 在 macOS 主线程 (Thread 0 / AppKit RunLoop) 上安全执行几何微调；
 * 3. 严格基于父视图 NSTitlebarView 的本地坐标系（Local Coordinates）计算 Y 轴位移，防止跨坐标系导致红绿灯飞出可视区域；
 * 4. 仅解除 3 颗按钮自身约束，保持父级容器自动贴顶吸附；
 * 5. 全生命周期注入窗口调整监听，确保窗口缩放、最大化、全屏切换后微移量持续生效。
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
    private static Pointer mainQueue;
    private static boolean nativeInitialized = false;

    static {
        if (IS_MAC) {
            try {
                objc_msgSend = Function.getFunction("objc", "objc_msgSend");
                objc_getClass = Function.getFunction("objc", "objc_getClass");
                sel_registerName = Function.getFunction("objc", "sel_registerName");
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
     * 为指定的 Swing 顶层窗口配置 macOS 原生深色模式与红绿灯向下微移对齐。
     *
     * @param window  Swing 窗口对象 (如 MainWindow / JFrame)
     * @param offsetY 向下垂直偏移像素量 (推荐 4 ~ 5 像素)
     */
    public static void applyTrafficLightsOffset(Window window, int offsetY) {
        if (!IS_MAC || !nativeInitialized || window == null) {
            return;
        }

        // 窗口首次就绪时应用
        window.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && window.isShowing()) {
                SwingUtilities.invokeLater(() -> adjustWindowButtons(window, offsetY));
            }
        });

        // 监听窗口尺寸变化与重绘，保持位置稳定
        window.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                adjustWindowButtons(window, offsetY);
            }

            @Override
            public void componentMoved(ComponentEvent e) {
                adjustWindowButtons(window, offsetY);
            }

            @Override
            public void componentShown(ComponentEvent e) {
                adjustWindowButtons(window, offsetY);
            }
        });

        if (window instanceof JFrame frame) {
            frame.addWindowStateListener(e -> SwingUtilities.invokeLater(() -> adjustWindowButtons(window, offsetY)));
            frame.getRootPane().addPropertyChangeListener("apple.awt.fullscreenMode", e -> {
                SwingUtilities.invokeLater(() -> adjustWindowButtons(window, offsetY));
            });
        }

        if (window.isShowing()) {
            SwingUtilities.invokeLater(() -> adjustWindowButtons(window, offsetY));
        }
    }

    /**
     * 派发至 macOS 原生主线程 (Thread 0 / AppKit RunLoop) 执行安全微调。
     */
    private static void adjustWindowButtons(Window window, int offsetY) {
        if (mainQueue == null) {
            return;
        }
        LibDispatch.INSTANCE.dispatch_async_f(mainQueue, null, context -> doAdjustWindowButtonsOnMainThread(window, offsetY));
    }

    /**
     * 运行在 macOS 主线程上的底层 AppKit 调整逻辑。
     */
    private static void doAdjustWindowButtonsOnMainThread(Window window, int offsetY) {
        try {
            Pointer windowPtr = findNSWindowPointer(window);
            if (windowPtr == null) {
                return;
            }

            // 1. 同步 macOS 原生深色/浅色外观模式 (NSAppearance)，确保深色模式下红绿灯高对比度正常渲染
            syncWindowAppearance(windowPtr);

            // 2. 提取红绿灯三颗标准控制按钮
            Pointer sel_standardWindowButton = getSelector("standardWindowButton:");
            Pointer sel_superview = getSelector("superview");
            Pointer sel_setTranslates = getSelector("setTranslatesAutoresizingMaskIntoConstraints:");

            Pointer closeBtn = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{windowPtr, sel_standardWindowButton, (long) BUTTON_CLOSE_INDEX});
            Pointer minBtn = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{windowPtr, sel_standardWindowButton, (long) BUTTON_MINIATURIZE_INDEX});
            Pointer zoomBtn = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{windowPtr, sel_standardWindowButton, (long) BUTTON_ZOOM_INDEX});

            if (closeBtn == null || minBtn == null || zoomBtn == null) {
                return;
            }

            // 3. 仅解除 3 颗按钮自身 AutoLayout 约束，绝不破坏父容器 NSTitlebarContainerView
            objc_msgSend.invoke(void.class, new Object[]{closeBtn, sel_setTranslates, (byte) 1});
            objc_msgSend.invoke(void.class, new Object[]{minBtn, sel_setTranslates, (byte) 1});
            objc_msgSend.invoke(void.class, new Object[]{zoomBtn, sel_setTranslates, (byte) 1});

            // 4. 获取直接父视图 NSTitlebarView 并检查本地坐标系朝向
            Pointer titlebarView = (Pointer) objc_msgSend.invoke(Pointer.class, new Object[]{closeBtn, sel_superview});
            boolean isFlipped = false;
            if (titlebarView != null) {
                Pointer sel_isFlipped = getSelector("isFlipped");
                Number flippedNum = (Number) objc_msgSend.invoke(byte.class, new Object[]{titlebarView, sel_isFlipped});
                isFlipped = flippedNum != null && flippedNum.byteValue() != 0;
            }

            // 5. 在 NSTitlebarView 本地 28px 坐标空间内精确计算 Y 轴目标位置
            double targetY = isFlipped
                    ? (DEFAULT_TITLEBAR_BASE_Y + offsetY)
                    : (DEFAULT_TITLEBAR_BASE_Y - offsetY);

            Pointer sel_setFrameOrigin = getSelector("setFrameOrigin:");
            // 6. 采用标准 ABI 传递本地坐标，精准向下微移
            callSetFrameOrigin(closeBtn, sel_setFrameOrigin, DEFAULT_FIRST_BUTTON_X, targetY);
            callSetFrameOrigin(minBtn, sel_setFrameOrigin, DEFAULT_FIRST_BUTTON_X + DEFAULT_BUTTON_SPACING, targetY);
            callSetFrameOrigin(zoomBtn, sel_setFrameOrigin, DEFAULT_FIRST_BUTTON_X + (DEFAULT_BUTTON_SPACING * 2), targetY);

        } catch (Throwable t) {
            log.debug("macOS 红绿灯位置调整微调跳过: {}", t.getMessage());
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
     * GCD (libdispatch) 调度接口，确保 AppKit 几何调用 100% 运行在系统主线程。
     */
    public interface LibDispatch extends Library {
        LibDispatch INSTANCE = Native.load("System", LibDispatch.class);

        void dispatch_async_f(Pointer queue, Pointer context, DispatchCallback work);

        interface DispatchCallback extends Callback {
            void callback(Pointer context);
        }
    }

    /**
     * JNA 桥接接口，用于向 Objective-C 发送携带 NSPoint 结构体的值传递消息。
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
