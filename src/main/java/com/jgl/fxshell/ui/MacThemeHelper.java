package com.jgl.fxshell.ui;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;

/**
 * 通过 JNA 与 macOS 原生 API 交互的工具类。
 * 专门用于强制设置应用程序的全局 NSAppearance，
 * 从而覆盖 macOS 系统全局的深色/浅色模式，让标题栏和菜单匹配应用的内部主题。
 */
public class MacThemeHelper {
    private static final Logger log = LoggerFactory.getLogger(MacThemeHelper.class);

    // 将 JNA 接口封装在内部类中，确保在非 Mac 平台上绝不会加载此类，避免 UnsatisfiedLinkError
    private static class MacFoundation {
        interface Foundation extends Library {
            Foundation INSTANCE = Native.load("Foundation", Foundation.class);
            
            Pointer objc_getClass(String className);
            Pointer sel_registerName(String selectorName);
            
            Pointer objc_msgSend(Pointer receiver, Pointer selector);
            Pointer objc_msgSend(Pointer receiver, Pointer selector, Pointer arg1);
            Pointer objc_msgSend(Pointer receiver, Pointer selector, String arg1);
        }
    }

    /**
     * 强制设置 macOS 应用程序的外观。
     * 
     * @param isDark true 强制使用深色 (Dark Aqua)，false 强制使用浅色 (Light Aqua)。
     *               传入 null 则重置为系统默认外观。
     */
    public static void setAppearance(Boolean isDark) {
        if (!System.getProperty("os.name", "").toLowerCase().contains("mac")) {
            return;
        }
        try {
            // 加载 Foundation 库 (AppKit 在 Java UI 应用中通常已自动加载)
            MacFoundation.Foundation f = MacFoundation.Foundation.INSTANCE;
            
            // 获取 NSApplication 类以及 sharedApplication 方法
            Pointer nsApplicationClass = f.objc_getClass("NSApplication");
            Pointer sharedApplicationSel = f.sel_registerName("sharedApplication");
            Pointer nsApp = f.objc_msgSend(nsApplicationClass, sharedApplicationSel);
            
            if (nsApp == null || Pointer.nativeValue(nsApp) == 0) return;

            Pointer setAppearanceSel = f.sel_registerName("setAppearance:");

            if (isDark == null) {
                // 传入 nil 重置为系统默认外观
                f.objc_msgSend(nsApp, setAppearanceSel, Pointer.NULL);
                return;
            }

            // 获取 NSAppearance 类以及 appearanceNamed: 方法
            Pointer nsAppearanceClass = f.objc_getClass("NSAppearance");
            Pointer appearanceNamedSel = f.sel_registerName("appearanceNamed:");
            
            // 获取 NSString 类以及 stringWithUTF8String: 方法
            Pointer nsStringClass = f.objc_getClass("NSString");
            Pointer stringWithUTF8StringSel = f.sel_registerName("stringWithUTF8String:");
            
            // 为外观名称创建 NSString
            String appearanceName = isDark ? "NSAppearanceNameDarkAqua" : "NSAppearanceNameAqua";
            Pointer nsAppearanceNameString = f.objc_msgSend(nsStringClass, stringWithUTF8StringSel, appearanceName);
            
            // 获取特定的外观实例
            Pointer appearance = f.objc_msgSend(nsAppearanceClass, appearanceNamedSel, nsAppearanceNameString);
            
            // 将该外观设置到 NSApp 上
            f.objc_msgSend(nsApp, setAppearanceSel, appearance);
            
        } catch (Throwable t) {
            log.error("通过 JNA 设置 macOS 外观失败: {}", t.getMessage(), t);
        }
    }
}
