package com.jgl.fxshell;

import java.io.File;
import com.jgl.fxshell.config.AppConstants;
import com.jgl.fxshell.utils.BCSecurityInitializer;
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
        // 在任何类（特别是 Logger）加载前，向 System Property 中注入跨平台的应用数据日志路径
        System.setProperty("fxshell.log.dir", AppConstants.APP_DATA_DIR + File.separator + "logs");
        
        // 强制开启 JavaFX 高分屏 (High-DPI) 支持，解决在 Windows 下界面和字体模糊的问题
        System.setProperty("prism.allowhidpi", "true");

        // 初始化 BouncyCastle 并绕过 JCE 签名验证（必须在任何 SSH/加密操作之前）
        BCSecurityInitializer.init();

        // 启动实际的 JavaFX 应用程序
        Application.launch(MobaxtermFXApplication.class, args);
    }
}
