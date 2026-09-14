package com.jgl.bovinishell;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.exception.BaseException;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.GlobalExceptionHandler;
import com.jgl.bovinishell.exception.ProgramException;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.keymanager.KeyManagerService;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.ssh.SshClientManager;
import com.jgl.bovinishell.ui.MainWindow;
import com.jgl.bovinishell.ui.dialog.ExceptionDialog;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.io.File;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * 程序的独立启动器类。
 * <p>
 * 直接启动 Swing 主窗口，完成环境预热与依赖注入容器初始化。
 */
public class BoviniShellLauncher {
    private static final Logger log = LoggerFactory.getLogger(BoviniShellLauncher.class);

    /**
     * 应用程序入口主方法。
     *
     * @param args 启动命令行参数
     */
    public static void main(String[] args) {
        // 初始化应用上下文（Guice 依赖注入容器）
        AppContext.init();

        // 立即从持久化配置中读取并初始化全局语言环境，确保在任何 UI、字体与组件加载之前生效
        AppConfig startupConfig = AppConfigManager.loadConfig();
        Locale startupLocale = (startupConfig != null && AppConstants.LANG_EN_US.equalsIgnoreCase(startupConfig.getLanguage()))
                ? Locale.of("en", "US") : Locale.of("zh", "CN");
        I18nUtils.setLocale(startupLocale);

        // macOS 原生外观适配：必须在 AWT/Swing 初始化之前设置（详见 https://www.formdev.com/flatlaf/macos/）。
        // FlatLaf 已内置 macOS 原生支持，窗口标题栏外观由系统驱动，无需 JNA / BouncyCastle 等额外依赖。
        if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
            System.setProperty("apple.laf.useScreenMenuBar", "true");
            System.setProperty("apple.awt.application.name", "BoviniShell");
            // 标题栏外观：按启动时的主题配置固定为 dark/light。
            String appearance = (startupConfig != null && AppConstants.THEME_DARK.equalsIgnoreCase(startupConfig.getTheme()))
                    ? "NSAppearanceNameDarkAqua" : "NSAppearanceNameAqua";
            System.setProperty("apple.awt.application.appearance", appearance);
        }
        // 注册全局未捕获异常处理器
        Thread.setDefaultUncaughtExceptionHandler(new GlobalExceptionHandler());
        // 在任何类（特别是 Logger）加载前，向 System Property 中注入跨平台的应用数据日志路径
        System.setProperty("bovinishell.log.dir", AppConstants.APP_DATA_DIR + File.separator + "logs");
        // 注册 Ed25519（EdDSA）支持：Apache SSHD 的 Ed25519 依赖 net.i2p.crypto:eddsa，
        // 必须在任何 sshd 密钥写入/加载（含 SSH 连接时的主机密钥校验）之前完成注册。
        KeyManagerService.ensureEdDSASupport();
        log.info("Starting BoviniShell Launcher on Java {}...", System.getProperty("java.version"));

        // 监听全局通知事件，对 ERROR 类型的通知进行弹窗提示
        EventBusManager.subscribe(NewNotificationEvent.class, event -> {
            NotificationItem item = event.getItem();
            if (item != null && item.getType() == NotificationItem.NotificationType.ERROR) {
                BaseException ex = new ServerException(
                        ErrorCode.SERVER_TIMEOUT,
                        item.getTitle() + (item.getSubtitle() != null ? "\n" + item.getSubtitle() : "")
                );
                ExceptionDialog.showDialog(null, ex);
            }
        });
        // 注册 JVM 退出钩子，安全关闭全局线程池与 SshClient
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            AppExecutors.shutdown();
            SshClientManager.shutdown();
        }, "bovini-shutdown-hook"));

        // 在主线程预加载并注册全局中英文思源黑体与 JetBrains Mono 字体
        FontUtils.initGlobalFonts();

        // 启动 Swing 应用程序（在 EDT 中）
        SwingUtilities.invokeLater(() -> {
            try {
                MainWindow mainWindow = new MainWindow();
                mainWindow.setVisible(true);

                // 启动 2.5 秒后（主窗口与所有组件完成首帧渲染、事件循环与主题就绪），在后台线程触发一次显式 Full GC 与物理堆收缩
                // 及时回收启动阶段类加载、字体解析、FlatLaf 预热与 Guice 容器初始化产生的近百兆临时对象，促使 JVM 将物理内存返还给操作系统
                AppExecutors.scheduler().schedule(() -> {
                    log.info("Triggering post-startup cleanup GC to reclaim initialization memory...");
                    System.gc();
                }, 2500, TimeUnit.MILLISECONDS);
            } catch (Exception e) {
                BaseException ex = new ProgramException(
                        ErrorCode.OTHER_UNCAUGHT_RUNTIME_ERROR, "Launch error: " + e.getMessage(), e);
                ExceptionDialog.showDialog(null, ex);
                System.exit(1);
            }
        });
    }
}
