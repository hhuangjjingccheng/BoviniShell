package com.jgl.bovinishell;

import java.io.File;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.utils.BCSecurityInitializer;
import javafx.application.Application;

/**
 * 程序的独立启动器类。
 * 
 * 为什么我们需要这个类？
 * 从 Java 11 开始，JavaFX 被移出了 JDK 核心库。如果我们在没有使用 module-info.java (即运行在普通 ClassPath 模式下) 
 * 时直接运行继承了 Application 的主类，JVM 会因为找不到 JavaFX 的模块而报错。
 * 因此我们需要一个不继承 Application 的普通的 main 方法类作为启动入口，然后再通过它间接调用真正的 JavaFX 主类。
 */
public class Launcher {

    /**
     * 执行 main 相关的操作逻辑。*/
    public static void main(String[] args) {
        // =========================================================================
        // [macOS 专有极客黑科技] 修改 macOS 菜单栏显示的默认程序名称
        // 原因分析：Java 9+ 的 JavaFX 彻底脱离了 AWT，底层运行的是全新的 Glass 视窗系统。
        // Glass 中的 MacApplication.m 在初始化时，会先尝试读取 Info.plist 中的 CFBundleName，
        // 如果是在本地开发环境 (非打包形态)，读不到 Info.plist，它就会退化使用 Cocoa 的
        // [[NSProcessInfo processInfo] processName]，这会导致应用名强行显示为底层的二进制进程名 "java"。
        // 传统的 -Xdock:name 和 apple.awt.application.name 都已经被 Glass 彻底无视。
        //
        // 破局方案：在 JavaFX Glass 初始化（Application.launch）之前，通过 JNA C API
        // 直接向 Objective-C 的运行库发送消息，强行把当前进程的内部名称从 "java" 篡改为 "BoviniShell"。
        // =========================================================================
        if (System.getProperty("os.name").toLowerCase().contains("mac")) {
            try {
                com.sun.jna.Pointer nsProcessInfoClass = com.jgl.bovinishell.mac.Objc.getClass("NSProcessInfo");
                com.sun.jna.Pointer processInfo = com.jgl.bovinishell.mac.Objc.msgSend(nsProcessInfoClass, com.jgl.bovinishell.mac.Objc.sel("processInfo"));

                com.sun.jna.Pointer nsStringClass = com.jgl.bovinishell.mac.Objc.getClass("NSString");
                com.sun.jna.Pointer nameStr = com.jgl.bovinishell.mac.Objc.msgSend(nsStringClass, com.jgl.bovinishell.mac.Objc.sel("stringWithUTF8String:"), "BoviniShell");

                com.jgl.bovinishell.mac.Objc.msgSendVoid(processInfo, com.jgl.bovinishell.mac.Objc.sel("setProcessName:"), nameStr);
                System.out.println("[macOS Hack] 成功通过 JNA 将 NSProcessInfo processName 篡改为 BoviniShell");
            } catch (Throwable e) {
                System.err.println("[macOS Hack] 修改应用名称失败: " + e.getMessage());
            }
        }

        // 在任何类（特别是 Logger）加载前，向 System Property 中注入跨平台的应用数据日志路径
        System.setProperty("bovinishell.log.dir", AppConstants.APP_DATA_DIR + File.separator + "logs");
        
        // 强制开启 JavaFX 高分屏 (High-DPI) 支持，解决在 Windows 下界面和字体模糊的问题
        System.setProperty("prism.allowhidpi", "true");
        
        // 修复 macOS Retina/HiDPI 屏幕上字体模糊的问题：
        // 1. 关闭 LCD 子像素文本渲染 (lcdtext)：该渲染模式为低DPI设计，在 Retina 屏幕（逻辑分辨率=物理分辨率/2）
        //    上 RGB 子像素对齐失效，反而导致文字边缘模糊。在 HiDPI 上应使用灰度抗锯齿 (grayscale AA)。
        System.setProperty("prism.lcdtext", "false");
        // 2. 使用 T2K 文字渲染引擎，它在 HiDPI 屏幕上具有更好的字体轮廓清晰度
        System.setProperty("prism.text", "t2k");

        // 初始化 BouncyCastle 并绕过 JCE 签名验证（必须在任何 SSH/加密操作之前）
        BCSecurityInitializer.init();

        // 启动实际的 JavaFX 应用程序
        Application.launch(BoviniShellApplication.class, args);
    }
}
