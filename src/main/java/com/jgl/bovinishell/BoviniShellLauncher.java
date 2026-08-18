package com.jgl.bovinishell;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.model.NotificationItem;

import java.io.File;
import com.jgl.bovinishell.exception.BaseException;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.GlobalExceptionHandler;
import com.jgl.bovinishell.exception.ProgramException;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.ui.MainWindow;
import com.jgl.bovinishell.ui.dialog.ExceptionDialog;
import javax.swing.SwingUtilities;

/**
 * 程序的独立启动器类。
 * <p>
 * 现在直接启动 Swing 主窗口，不再需要 JavaFX Application.launch()。
 */

public class BoviniShellLauncher {
    /**
     * 执行 main 相关的操作逻辑。
     */
    public static void main(String[] args) {
        // macOS 原生外观适配：必须在 AWT/Swing 初始化之前设置（详见 https://www.formdev.com/flatlaf/macos/）。
        // FlatLaf 已内置 macOS 原生支持，窗口标题栏外观由系统驱动，无需 JNA / BouncyCastle 等额外依赖。
        if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
            System.setProperty("apple.laf.useScreenMenuBar", "true");
            System.setProperty("apple.awt.application.name", "BoviniShell");
            // 标题栏外观：按启动时的主题配置固定为 dark/light。
            AppConfig startupConfig = AppConfigManager.loadConfig();
            String appearance = AppConstants.THEME_DARK.equalsIgnoreCase(startupConfig.getTheme())
                    ? "NSAppearanceNameDarkAqua" : "NSAppearanceNameAqua";
            System.setProperty("apple.awt.application.appearance", appearance);
        }
        // 注册全局未捕获异常处理器
        Thread.setDefaultUncaughtExceptionHandler(new GlobalExceptionHandler());
        // 在任何类（特别是 Logger）加载前，向 System Property 中注入跨平台的应用数据日志路径
        System.setProperty("bovinishell.log.dir", AppConstants.APP_DATA_DIR + File.separator + "logs");
        // 注册 Ed25519（EdDSA）支持：Apache SSHD 的 Ed25519 依赖 net.i2p.crypto:eddsa，
        // 必须在任何 sshd 密钥写入/加载（含 SSH 连接时的主机密钥校验）之前完成注册。
        com.jgl.bovinishell.keymanager.KeyManagerService.ensureEdDSASupport();
        // 初始化应用上下文（Guice 依赖注入容器）
        AppContext.init();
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
            com.jgl.bovinishell.core.AppExecutors.shutdown();
            com.jgl.bovinishell.ssh.SshClientManager.shutdown();
        }, "bovini-shutdown-hook"));

        // 启动 Swing 应用程序（在 EDT 中）
        SwingUtilities.invokeLater(() -> {
            try {
                new MainWindow().setVisible(true);
            } catch (Exception e) {
                BaseException ex = new ProgramException(
                        ErrorCode.OTHER_UNCAUGHT_RUNTIME_ERROR, "启动失败: " + e.getMessage(), e);
                ExceptionDialog.showDialog(null, ex);
                System.exit(1);
            }
        });
    }
}
