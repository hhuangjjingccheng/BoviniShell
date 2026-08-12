package com.jgl.bovinishell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.exception.GlobalExceptionHandler;
import com.jgl.bovinishell.ui.MacThemeHelper;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.core.AppContext;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.Optional;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.mac.MacWindowHacker;
import com.jgl.bovinishell.controller.MainController;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCombination;
import javafx.scene.Node;
import javafx.scene.control.TextInputControl;
import javafx.scene.text.Font;
import java.awt.FontFormatException;
import java.awt.GraphicsEnvironment;
import java.io.InputStream;
/**
 * JavaFX 应用程序的实际主类，继承自 Application。
 * 负责加载主界面布局文件并显示主窗口。
 */
public class BoviniShellApplication extends Application {
    private static final Logger log = LoggerFactory.getLogger(BoviniShellApplication.class);

    
    private static Stage primaryStage;

    /**
     * macOS 窗口改造器。以静态字段强引用，确保其内部的每帧状态调和守护循环
     * （AnimationTimer）在整个应用生命周期内不被 GC。
     */
    private static MacWindowHacker macWindowHacker;

    public static Stage getPrimaryStage() {
        return primaryStage;
    }

    /**
     * JavaFX 生命周期的入口点
     * @param stage JavaFX 中的主舞台（主窗口）
     */
    @Override
    public void start(Stage stage) throws IOException {
        primaryStage = stage;
        try {
            Thread.setDefaultUncaughtExceptionHandler(new GlobalExceptionHandler());
            
            // 初始化依赖注入与插件引擎
            AppContext.init();
            
            initializeConfigAndLocale();
        } catch (Exception e) {
            log.error("Exception occurred: ", e);
            throw e;
        }

        // 使用辅助方法创建主场景
        Scene scene = createMainScene();
        
        // 在较新的 macOS 系统中，原生窗口标题默认靠左显示（紧贴红黄绿按钮）。
        // JavaFX 原生不支持强制居中系统标题，可以采用空格占位的方式将其从视觉上推到中间。
        stage.setTitle("BoviniShell");
        
        // 应用 macOS 原生标题栏颜色及全系统初始主题
        if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
            String effectiveTheme = ThemeUtils.getEffectiveTheme();
            boolean isDark = AppConstants.THEME_DARK.equalsIgnoreCase(effectiveTheme);
            MacThemeHelper.setAppearance(isDark);
        }
        
        stage.setScene(scene);
        stage.show();

        // macOS 平台下：透明标题栏 + 内容铺满 + 原生全屏 + 红绿灯偏移对齐自定义顶部栏。
        // install() 内部启动每帧状态调和守护，进出全屏后红绿灯与窗口属性会被自动修复，不再复位。
        // 以静态字段持有，保证守护循环在整个应用生命周期内强可达。
        if (System.getProperty("os.name").toLowerCase().contains("mac")) {
            macWindowHacker = new MacWindowHacker(stage);
            macWindowHacker.install(8.0);
            // 无人值守自检：-Dbovini.trafficlight.selftest=true 时自动往返全屏并 dump 原生状态后退出
            if (Boolean.getBoolean("bovini.trafficlight.selftest")) {
                macWindowHacker.runTrafficLightSelfTest();
            }
        }
    }

    /**
     * 应用退出回调
     * 当用户关闭主窗口时触发。强制调用 System.exit(0) 终止可能遗留的非守护线程，防止产生幽灵进程。
     */
    @Override
    public void stop() throws Exception {
        super.stop();
        AppContext.shutdown();
        // 彻底关闭 JVM 进程
        System.exit(0);
    }


    /**
     * 加载全局配置并设置系统级别的默认语言环境（Locale）。
     */
    private void initializeConfigAndLocale() {
        AppConfig config = AppConfigManager.loadConfig();
        if (AppConstants.LANG_EN_US.equals(config.getLanguage()) || "en".equals(config.getLanguage())) {
            Locale.setDefault(Locale.of("en", "US"));
        } else {
            Locale.setDefault(Locale.of("zh", "CN"));
        }
    }

    /**
     * 在应用启动时将字体文件注册到 JavaFX 和 AWT 两套字体系统。
     * JavaFX 的 Font.loadFont() 只注册到 JavaFX 渲染管线；
     * AWT 的 GraphicsEnvironment.registerFont() 只注册到 Swing/AWT 渲染管线（供 JediTerm 使用）。
     */
    public static void loadAppFonts() {
        // 注册思源黑体到 JavaFX（UI 界面使用）
        Font.loadFont(BoviniShellApplication.class.getResourceAsStream("/font/SourceHanSansCN-Regular.otf"), 14);
        Font.loadFont(BoviniShellApplication.class.getResourceAsStream("/font/SourceHanSansCN-Medium.otf"), 14);

        // 注册 JetBrains Mono Nerd Font Mono 到 JavaFX（用于 CSS 引用）
        // Mono 变体将所有字形约束为单格宽度，终端渲染间距正常，无字符间距过宽问题
        Font.loadFont(BoviniShellApplication.class.getResourceAsStream("/font/JetBrainsMonoNerdFontMono-Regular.ttf"), 14);
        Font.loadFont(BoviniShellApplication.class.getResourceAsStream("/font/JetBrainsMonoNerdFontMono-Bold.ttf"), 14);

        // 同时将 JetBrains Mono Nerd Font Mono 注册到 AWT 字体系统，供 JediTerm (Swing) 的终端渲染使用
        GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
        try (InputStream regularStream = BoviniShellApplication.class.getResourceAsStream("/font/JetBrainsMonoNerdFontMono-Regular.ttf");
             InputStream boldStream   = BoviniShellApplication.class.getResourceAsStream("/font/JetBrainsMonoNerdFontMono-Bold.ttf")) {
            if (regularStream != null) {
                ge.registerFont(java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, regularStream));
            }
            if (boldStream != null) {
                ge.registerFont(java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, boldStream));
            }
        } catch (FontFormatException | IOException e) {
            log.warn("注册 JetBrains Mono Nerd Font 到 AWT 字体系统失败，终端将使用系统等宽字体回退", e);
        }
    }

    /**
     * 辅助方法：统一加载主界面布局、资源字典和全局样式表，消除重复代码。
     */
    public static Scene createMainScene() throws IOException {
        // 加载并注册内嵌字体资源
        loadAppFonts();

        FXMLLoader fxmlLoader = new FXMLLoader(BoviniShellApplication.class.getResource("/fxml/main-layout.fxml"));
        fxmlLoader.setResources(I18nUtils.getBundle());
        Scene scene = new Scene(fxmlLoader.load(), 1200, 960);
        
        // 通过 EventFilter 增加全局快捷键 (⌘+A) 唤起 AI 命令面板，避免事件泄漏到 SwingNode
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (new KeyCodeCombination(KeyCode.A, KeyCombination.SHORTCUT_DOWN).match(event)) {
                // 如果当前焦点在输入框中（例如全局搜索框或终端输入），则不要拦截
                Node focusOwner = scene.getFocusOwner();
                if (focusOwner instanceof TextInputControl) {
                    return;
                }
                
                if (MainController.getInstance() != null) {
                    MainController.getInstance().toggleAiCommandPalette();
                }
                // 消费该事件，使其不会传播到 SwingNode (JediTerm)，从而避免输入 'a' 字符泄漏
                event.consume();
            }
        });
        
        ThemeUtils.applyCurrentTheme(scene);
        
        return scene;
    }
}
