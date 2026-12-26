package com.jgl.bovinishell;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AotCacheManager;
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
import com.jgl.bovinishell.mcp.server.EmbeddedMcpHttpServer;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.ssh.SshClientManager;
import com.jgl.bovinishell.sync.CloudSyncService;
import com.jgl.bovinishell.sync.model.SyncResult;
import com.jgl.bovinishell.terminal.buffer.MmapScrollbackBuffer;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.MainWindow;
import com.jgl.bovinishell.ui.dialog.ExceptionDialog;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.ui.render.GpuRenderPipeline;
import com.jgl.bovinishell.updater.AutoUpdateService;
import com.jgl.bovinishell.updater.ReleaseInfo;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowsWindowUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 程序的独立启动器类。
 * <p>
 * 直接启动 Swing 主窗口，完成环境预热与依赖注入容器初始化。
 */
public class BoviniShellLauncher {
    static {
        // 在任何 Logger 加载前，向系统属性中注入真机的应用数据日志路径，并确保目录存在
        if (System.getProperty("bovinishell.log.dir") == null && !AppConstants.isUnitTestEnvironment()) {
            String logDir = AppConstants.LOG_DIR;
            File dir = new File(logDir);
            if (!dir.exists()) {
                dir.mkdirs();
            }
            System.setProperty("bovinishell.log.dir", logDir);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(BoviniShellLauncher.class);

    /**
     * 应用程序入口主方法。
     *
     * @param args 启动命令行参数
     */
    public static void main(String[] args) {
        final long launchStartNanos = System.nanoTime();

        // 若以 JDK 25 Project Leyden AOT 训练模式启动，则仅预热核心首屏类与配置后干净退出，由 JVM 落盘 .aot 缓存
        if (AotCacheManager.isTrainingMode()) {
            AotCacheManager.runTrainingPass();
            return;
        }

        // 最先引导跨平台 GPU 硬件加速渲染管线（必须早于任何 AWT/Swing 工具包初始化）
        GpuRenderPipeline.bootstrapHardwarePipeline();

        // 初始化应用上下文（Guice 依赖注入容器）
        AppContext.init();

        // 启动时自动清理：扫描终端回滚缓存目录，自动清理历史非正常退出残留的孤儿 .mmap 缓存文件
        MmapScrollbackBuffer.cleanupOrphanBackingFiles();

        // 立即从持久化配置中读取并初始化全局语言与原生外观，必须早于任何 AWT/Swing/ImageIO 类初始化
        ConfigRepository configRepo = AppContext.getService(ConfigRepository.class);
        AppConfig startupConfig = configRepo != null ? configRepo.loadConfig() : null;
        Locale startupLocale = (startupConfig != null && AppConstants.LANG_EN_US.equalsIgnoreCase(startupConfig.getLanguage()))
                ? Locale.of("en", "US") : Locale.of("zh", "CN");
        I18nUtils.setLocale(startupLocale);

        // macOS 原生外观适配：必须在任何 AWT/Swing/ImageIO 类加载（含壁纸预热）之前设置，
        // 否则 NSApplicationAWT 会以默认浅色外观初始化，导致原生访达 NSOpenPanel / NSSavePanel 呈浅色白底。
        if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
            System.setProperty("apple.laf.useScreenMenuBar", "true");
            System.setProperty("apple.awt.application.name", "BoviniShell");
            String appearance = (startupConfig == null || !AppConstants.THEME_LIGHT.equalsIgnoreCase(startupConfig.getTheme()))
                    ? "NSAppearanceNameDarkAqua" : "NSAppearanceNameAqua";
            System.setProperty("apple.awt.application.appearance", appearance);
        }

        // 核心架构优化：在完成原生外观属性注入后并发预热与预加载所有已配置的区域壁纸（IO 线程池多核并行解码），
        // 杜绝首次冷启动窗口渲染竞争、白底闪烁或卡顿延迟
        AreaWallpaperRenderer.preloadAllConfiguredWallpapers();
        // 注册全局未捕获异常处理器
        Thread.setDefaultUncaughtExceptionHandler(new GlobalExceptionHandler());
        log.info("Starting BoviniShell Launcher on Java {}...", System.getProperty("java.version"));

        // 监听全局通知事件，对 ERROR 类型的通知进行弹窗提示（被动断连等常规通知仅记录在通知栏，不弹堆栈报错框）
        EventBusManager.subscribe(NewNotificationEvent.class, event -> {
            NotificationItem item = event.getItem();
            if (shouldPopupExceptionDialog(item)) {
                BaseException ex = new ServerException(
                        ErrorCode.SERVER_TIMEOUT,
                        item.getTitle() + (item.getSubtitle() != null ? "\n" + item.getSubtitle() : "")
                );
                ExceptionDialog.showDialog(null, ex);
            }
        });
        // 注册 JVM 退出钩子，先立即停止嵌入式 MCP Server 与全局 SshClient 释放活动通道，再安全关闭全局线程池
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                EmbeddedMcpHttpServer mcpServer = AppContext.getService(EmbeddedMcpHttpServer.class);
                if (mcpServer != null) {
                    mcpServer.stop();
                }
            } catch (Exception e) {
                log.debug("停止嵌入式 MCP Server 异常: {}", e.getMessage());
            }
            SshClientManager.shutdown();
            AppExecutors.shutdown();
        }, "bovini-shutdown-hook"));

        // 若用户在配置中开启了本地嵌入式 MCP Server，则在后台按配置自动启动
        if (startupConfig != null && startupConfig.getMcp() != null && startupConfig.getMcp().isEnabled()
                && !AppConstants.isUnitTestEnvironment()) {
            AppExecutors.executeVirtual(() -> {
                try {
                    EmbeddedMcpHttpServer mcpServer = AppContext.getService(EmbeddedMcpHttpServer.class);
                    if (mcpServer != null) {
                        mcpServer.syncWithConfig(startupConfig.getMcp());
                    }
                } catch (Exception e) {
                    log.warn("自动启动嵌入式 MCP Server 异常: {}", e.getMessage());
                }
            });
        }

        // 在主线程预加载并注册全局中英文思源黑体与 JetBrains Mono 字体
        FontUtils.initGlobalFonts();

        // 启动 Swing 应用程序（在 EDT 中）
        SwingUtilities.invokeLater(() -> {
            try {
                // Windows 平台必须在构造 MainWindow (JFrame) 之前初始化 FlatLaf 与原生窗口装饰，
                // 确保 JRootPane 诞生即挂载 FlatRootPaneUI 与 DWM 无边框融合标题栏，彻底消除系统白底标题栏闪烁。
                if (WindowsWindowUtils.isWindows()) {
                    ThemeUtils.initLookAndFeel();
                }
                MainWindow mainWindow = new MainWindow();
                // macOS 预创建 AWT Peer 并立即打通底层 NSWindow 原生透明度与毛玻璃视图，
                // 彻底杜绝首次启动在 setVisible(true) 到异步主线程初始化之间的纯黑底色闪烁与延迟
                if (MacWindowUtils.isMac()) {
                    mainWindow.addNotify();
                    MacWindowUtils.enableWindowTranslucency(mainWindow);
                }
                mainWindow.setVisible(true);
                long firstFrameMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - launchStartNanos);
                log.info("BoviniShell main window visible in {} ms (Java {}, AOT cache={})",
                        firstFrameMs, System.getProperty("java.version"), AotCacheManager.resolveCacheFile());

                // 首帧展示后立即通过虚拟线程异步预热 Ed25519 / BouncyCastleProvider，
                // 避免首屏渲染前阻塞加载重量级密码学提供者（SshClientManager / KeyManagerService / NationalSmCrypto 均内置幂等守卫）
                AppExecutors.executeVirtual(() -> {
                    try {
                        KeyManagerService.ensureEdDSASupport();
                    } catch (Throwable t) {
                        log.warn("异步预热 Ed25519/BouncyCastleProvider 异常: {}", t.getMessage());
                    }
                });

                // 启动完成后延迟 15 秒检查并按需在后台静默重建 JDK 25 Leyden AOT 缓存（完成方案 B 热更新闭环）
                AotCacheManager.scheduleBackgroundRebuildIfNeeded();

                // 启动完成后延迟 3 秒触发内存优化周期：
                // 回收引导加载阶段产生的大量临时对象，配合 JVM 堆收缩参数促使物理内存及时退还给操作系统
                AppExecutors.scheduler().schedule(() -> {
                    try {
                        long beforeUsed = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024 * 1024);
                        System.gc();
                        long afterUsed = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024 * 1024);
                        long afterTotal = Runtime.getRuntime().totalMemory() / (1024 * 1024);
                        log.info("Post-startup memory trim complete: used reduced from {}MB to {}MB (heap committed: {}MB)",
                                beforeUsed, afterUsed, afterTotal);
                    } catch (Throwable t) {
                        log.debug("Post-startup memory trim warning: {}", t.getMessage());
                    }
                }, 3, TimeUnit.SECONDS);

                // 启动完成后延迟 4 秒静默执行无服务器云端同步更新检查（若用户已启用云同步与启动自动同步）
                if (startupConfig != null
                        && startupConfig.getCloudSync().isEnabled()
                        && startupConfig.getCloudSync().isSyncOnStartup()
                        && !AppConstants.isUnitTestEnvironment()) {
                    AppExecutors.scheduler().schedule(() -> {
                        try {
                            CloudSyncService syncService = AppContext.getService(CloudSyncService.class);
                            if (syncService != null) {
                                SyncResult res = syncService.checkOrPullOnStartup();
                                if (res.actionType() == SyncResult.ActionType.REMOTE_AHEAD) {
                                    String nowTime = LocalDateTime.now()
                                            .format(DateTimeFormatter.ofPattern("yyyy/M/d HH:mm"));
                                    NotificationItem notifyItem = new NotificationItem(
                                            I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_NOTIFY_REMOTE_UPDATED_TITLE, res.revision()),
                                            res.message(),
                                            nowTime,
                                            I18nUtils.getString(I18nKeys.CLOUD_SYNC_NOTIFY_ACTION),
                                            () -> SwingUtilities.invokeLater(() ->
                                                    SettingsDialog.showDialog(mainWindow, SettingsDialog.CARD_CLOUD_SYNC)),
                                            NotificationItem.NotificationType.INFO
                                    );
                                    EventBusManager.post(new NewNotificationEvent(notifyItem));
                                }
                            }
                        } catch (Exception ex) {
                            log.warn("启动阶段云同步自动检查异常: {}", ex.getMessage());
                        }
                    }, AppConstants.CLOUD_SYNC_STARTUP_DELAY_SECONDS, TimeUnit.SECONDS);
                }

                // 参考 IntelliJ IDEA 自动更新检测机制：启动后 6 秒首次静默检测，随后每 4 小时定期后台巡检一次
                if (!AppConstants.isUnitTestEnvironment()) {
                    AtomicReference<String> lastNotifiedUpdateVersion = new AtomicReference<>("");
                    AppExecutors.scheduler().scheduleWithFixedDelay(() -> {
                        try {
                            AppConfig latestCfg = configRepo != null ? configRepo.loadConfig() : startupConfig;
                            if (latestCfg != null && !latestCfg.isAutoCheckUpdate()) {
                                return;
                            }
                            AutoUpdateService.getInstance().checkForUpdates().thenAccept(result -> {
                                if (result.success() && result.updateAvailable() && result.latestRelease() != null) {
                                    ReleaseInfo rel = result.latestRelease();
                                    String detectedVer = rel.getVersion() != null ? rel.getVersion() : "";
                                    if (!detectedVer.equals(lastNotifiedUpdateVersion.getAndSet(detectedVer))) {
                                        String nowTime = LocalDateTime.now()
                                                .format(DateTimeFormatter.ofPattern("yyyy/M/d HH:mm"));
                                        NotificationItem item = new NotificationItem(
                                                I18nUtils.getString(I18nKeys.UPDATE_NOTIFICATION_TITLE, detectedVer),
                                                I18nUtils.getString(I18nKeys.UPDATE_NOTIFICATION_BODY),
                                                nowTime,
                                                I18nUtils.getString(I18nKeys.UPDATE_NOTIFICATION_ACTION),
                                                () -> SwingUtilities.invokeLater(() ->
                                                        SettingsDialog.showDialog(mainWindow, SettingsDialog.CARD_ABOUT)),
                                                NotificationItem.NotificationType.INFO
                                        );
                                        EventBusManager.post(new NewNotificationEvent(item));
                                    }
                                }
                            });
                        } catch (Exception ex) {
                            log.debug("定时自动检查更新跳过: {}", ex.getMessage());
                        }
                    }, 6, 4 * 3600L, TimeUnit.SECONDS);
                }
            } catch (Exception e) {
                log.error("Launch error: {}", e.getMessage(), e);
                BaseException ex = new ProgramException(
                        ErrorCode.OTHER_UNCAUGHT_RUNTIME_ERROR, "Launch error: " + e.getMessage(), e);
                if (!GraphicsEnvironment.isHeadless() && !AppConstants.isUnitTestEnvironment()) {
                    try {
                        new ExceptionDialog(null, ex).setVisible(true);
                    } catch (Throwable dialogErr) {
                        log.error("Failed to display launch error dialog: {}", dialogErr.getMessage(), dialogErr);
                    }
                }
                System.exit(1);
            }
        });
    }

    /**
     * 判断一条全局通知是否需要弹出模态 {@link ExceptionDialog}。
     * <ul>
     *   <li>仅 {@link NotificationItem.NotificationType#ERROR} 级别允许弹窗；</li>
     *   <li>普通 SSH 被动断开连接通知仅在通知栏展示并触发终端重连横幅，不弹出带 Java 堆栈的报错弹窗。</li>
     * </ul>
     */
    static boolean shouldPopupExceptionDialog(NotificationItem item) {
        if (item == null || item.getType() != NotificationItem.NotificationType.ERROR) {
            return false;
        }
        if (item.isSuppressExceptionDialog()) {
            return false;
        }
        String title = item.getTitle();
        if (title != null && title.equals(I18nUtils.getString(I18nKeys.NOTIFICATION_SSH_DISCONNECTED))) {
            return false;
        }
        return true;
    }
}
