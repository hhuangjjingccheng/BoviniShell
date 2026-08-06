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

/**
 * JavaFX 应用程序的实际主类，继承自 Application。
 * 负责加载主界面布局文件并显示主窗口。
 */
public class BoviniShellApplication extends Application {
    private static final Logger log = LoggerFactory.getLogger(BoviniShellApplication.class);

    
    private static Stage primaryStage;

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
            
            handleFirstTimeLanguageSetup();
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
     * 检查配置文件是否存在，如果不存在则弹出首次启动的语言选择对话框。
     */
    private void handleFirstTimeLanguageSetup() {
        File configFile = new File(AppConfigManager.CONFIG_FILE);
        if (configFile.exists()) {
            return;
        }

        // 首次打开，提示用户选择语言
        Dialog<String> langDialog = new Dialog<>();
        langDialog.setTitle(I18nUtils.getString(I18nKeys.LANG_DIALOG_TITLE));

        ButtonType okButtonType = new ButtonType(I18nUtils.getString(I18nKeys.LANG_DIALOG_OK), ButtonBar.ButtonData.OK_DONE);
        langDialog.getDialogPane().getButtonTypes().add(okButtonType);

        try {
            FXMLLoader fxmlLoader = new FXMLLoader(BoviniShellApplication.class.getResource("/fxml/language-dialog.fxml"));
            fxmlLoader.setResources(I18nUtils.getBundle());
            VBox dialogContent = fxmlLoader.load();
            
            javafx.scene.control.ToggleButton langZhBtn = (javafx.scene.control.ToggleButton) fxmlLoader.getNamespace().get("langZhBtn");
            javafx.scene.control.ToggleButton langEnBtn = (javafx.scene.control.ToggleButton) fxmlLoader.getNamespace().get("langEnBtn");
            javafx.scene.control.ToggleButton themeDarkBtn = (javafx.scene.control.ToggleButton) fxmlLoader.getNamespace().get("themeDarkBtn");
            javafx.scene.control.ToggleButton themeLightBtn = (javafx.scene.control.ToggleButton) fxmlLoader.getNamespace().get("themeLightBtn");
            
            String zhLang = I18nUtils.getString(I18nKeys.INDEX_SETTINGS_LANG_ZH);
            String enLang = I18nUtils.getString(I18nKeys.INDEX_SETTINGS_LANG_EN);
            langZhBtn.setText(zhLang);
            langEnBtn.setText(enLang);

            javafx.scene.control.ToggleGroup langGroup = new javafx.scene.control.ToggleGroup();
            langZhBtn.setToggleGroup(langGroup);
            langEnBtn.setToggleGroup(langGroup);

            if (Locale.getDefault().getLanguage().equals("zh")) {
                langZhBtn.setSelected(true);
            } else {
                langEnBtn.setSelected(true);
            }

            String darkTheme = I18nUtils.getString(I18nKeys.SETTINGS_THEMES_DARK);
            String lightTheme = I18nUtils.getString(I18nKeys.SETTINGS_THEMES_LIGHT);
            themeDarkBtn.setText(darkTheme);
            themeLightBtn.setText(lightTheme);

            javafx.scene.control.ToggleGroup themeGroup = new javafx.scene.control.ToggleGroup();
            themeDarkBtn.setToggleGroup(themeGroup);
            themeLightBtn.setToggleGroup(themeGroup);

            boolean isSystemDark = MacThemeHelper.isSystemDarkMode();
            if (isSystemDark) {
                themeDarkBtn.setSelected(true);
            } else {
                themeLightBtn.setSelected(true);
            }

            langDialog.getDialogPane().setContent(dialogContent);
            // 固定对话框内容区尺寸
            langDialog.getDialogPane().setPrefWidth(360);
            langDialog.getDialogPane().setMinWidth(360);
            langDialog.getDialogPane().setPrefHeight(220);
            langDialog.getDialogPane().setMinHeight(220);
            String initialTheme = themeDarkBtn.isSelected() ? AppConstants.THEME_DARK : AppConstants.THEME_LIGHT;
            ThemeUtils.applySpecificTheme(langDialog, initialTheme);

            // 当主题切换时，实时动态预览弹窗的深浅模式
            themeGroup.selectedToggleProperty().addListener((obs, oldVal, newVal) -> {
                String selectedThemeId = (newVal == themeDarkBtn) ? AppConstants.THEME_DARK : AppConstants.THEME_LIGHT;
                ThemeUtils.applySpecificTheme(langDialog, selectedThemeId);
            });

            langDialog.setResultConverter(dialogButton -> {
                if (dialogButton == okButtonType) {
                    return langEnBtn.isSelected() ? enLang : zhLang;
                }
                return null;
            });

            Optional<String> result = langDialog.showAndWait();
            
            // 如果用户点击了窗口右上角关闭按钮（X），说明取消了初始化设置，直接退出应用
            if (result.isEmpty()) {
                System.exit(0);
                return;
            }
            
            // 重要：必须先 loadConfig，这样能触发 LocalDataManager 拷贝 app_config.json 模板！
            // 如果直接 new AppConfig() 然后 save，会把磁盘上的配置文件覆盖成空模板。
            AppConfig newConfig = AppConfigManager.loadConfig();
            
            result.ifPresent(lang -> {
                String newLang = lang.contains("English") || lang.equals(enLang) ? AppConstants.LANG_EN_US : AppConstants.LANG_ZH_CN;
                newConfig.setLanguage(newLang);
            });

            String newTheme = themeDarkBtn.isSelected() ? AppConstants.THEME_DARK : AppConstants.THEME_LIGHT;
            newConfig.setTheme(newTheme);
            AppConfigManager.saveConfig(newConfig);
        } catch (IOException e) {
            throw new com.jgl.bovinishell.exception.ProgramException(com.jgl.bovinishell.exception.ErrorCode.PROGRAM_FILE_IO_ERROR, e);
        }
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
     * 辅助方法：统一加载主界面布局、资源字典和全局样式表，消除重复代码。
     */
    public static Scene createMainScene() throws IOException {
        FXMLLoader fxmlLoader = new FXMLLoader(BoviniShellApplication.class.getResource("/fxml/main-layout.fxml"));
        fxmlLoader.setResources(I18nUtils.getBundle());
        Scene scene = new Scene(fxmlLoader.load(), 1000, 800);
        
        // Add global shortcut (⌘+A) for AI Command Palette via EventFilter to prevent bleeding to SwingNode
        scene.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, event -> {
            if (new javafx.scene.input.KeyCodeCombination(javafx.scene.input.KeyCode.A, javafx.scene.input.KeyCombination.SHORTCUT_DOWN).match(event)) {
                // Allow "Select All" in JavaFX TextInputs
                javafx.scene.Node focusOwner = scene.getFocusOwner();
                if (focusOwner instanceof javafx.scene.control.TextInputControl) {
                    return;
                }
                
                if (com.jgl.bovinishell.controller.MainController.getInstance() != null) {
                    com.jgl.bovinishell.controller.MainController.getInstance().toggleAiCommandPalette();
                }
                // Consume the event so it doesn't propagate to SwingNode (JediTerm) and leak the 'a' character
                event.consume();
            }
        });
        
        ThemeUtils.applyCurrentTheme(scene);
        
        return scene;
    }
}
