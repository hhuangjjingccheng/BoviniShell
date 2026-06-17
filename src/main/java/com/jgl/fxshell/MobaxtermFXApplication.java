package com.jgl.fxshell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.jgl.fxshell.config.AppConfig;
import com.jgl.fxshell.config.AppConfigManager;
import com.jgl.fxshell.config.AppConstants;
import com.jgl.fxshell.exception.AppException;
import com.jgl.fxshell.exception.ErrorCode;
import com.jgl.fxshell.exception.GlobalExceptionHandler;
import com.jgl.fxshell.utils.I18nUtils;
import com.jgl.fxshell.core.AppContext;
import com.jgl.fxshell.ui.theme.ThemeExtensionPoint;
import java.util.List;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.Locale;
import java.util.Optional;
import com.jgl.fxshell.config.I18nKeys;

/**
 * JavaFX 应用程序的实际主类，继承自 Application。
 * 负责加载主界面布局文件并显示主窗口。
 */
public class MobaxtermFXApplication extends Application {
    private static final Logger log = LoggerFactory.getLogger(MobaxtermFXApplication.class);

    
    /**
     * JavaFX 生命周期的入口点
     * @param stage JavaFX 中的主舞台（主窗口）
     */
    @Override
    public void start(Stage stage) throws IOException {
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

        // Create the main scene using the helper method
        Scene scene = createMainScene();
        
        // 在较新的 macOS 系统中，原生窗口标题默认靠左显示（紧贴红黄绿按钮）。
        // JavaFX 原生不支持强制居中系统标题，可以采用空格占位的方式将其从视觉上推到中间。
        stage.setTitle("FXShell");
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
            FXMLLoader fxmlLoader = new FXMLLoader(MobaxtermFXApplication.class.getResource("/fxml/language-dialog.fxml"));
            fxmlLoader.setResources(I18nUtils.getBundle());
            VBox dialogContent = fxmlLoader.load();
            
            @SuppressWarnings("unchecked")
            ComboBox<String> langComboBox = (ComboBox<String>) fxmlLoader.getNamespace().get("langComboBox");
            
            String zhLang = I18nUtils.getString(I18nKeys.INDEX_SETTINGS_LANG_ZH);
            String enLang = I18nUtils.getString(I18nKeys.INDEX_SETTINGS_LANG_EN);

            langComboBox.getItems().addAll(zhLang, enLang);
            if (Locale.getDefault().getLanguage().equals("zh")) {
                langComboBox.getSelectionModel().select(zhLang);
            } else {
                langComboBox.getSelectionModel().select(enLang);
            }

            langDialog.getDialogPane().setContent(dialogContent);

            langDialog.setResultConverter(dialogButton -> {
                if (dialogButton == okButtonType) {
                    return langComboBox.getValue();
                }
                return null;
            });

            Optional<String> result = langDialog.showAndWait();
            
            // 重要：必须先 loadConfig，这样能触发 LocalDataManager 拷贝 default_app_config.json 模板！
            // 如果直接 new AppConfig() 然后 save，会把磁盘上的配置文件覆盖成空模板。
            AppConfig newConfig = AppConfigManager.loadConfig();
            
            result.ifPresent(lang -> {
                String newLang = lang.contains("English") || lang.equals(enLang) ? AppConstants.LANG_EN_US : AppConstants.LANG_ZH_CN;
                newConfig.setLanguage(newLang);
            });
            AppConfigManager.saveConfig(newConfig);
        } catch (IOException e) {
            throw new AppException(ErrorCode.FILE_IO_ERROR, e);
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
        FXMLLoader fxmlLoader = new FXMLLoader(MobaxtermFXApplication.class.getResource("/fxml/main-layout.fxml"));
        fxmlLoader.setResources(I18nUtils.getBundle());
        Scene scene = new Scene(fxmlLoader.load(), 1000, 800);
        
        String[] cssFiles = {
            "base.css", "layout.css", "tabs.css", "sidebar.css", 
            "components.css", "sftp.css", "notifications.css", "system-info.css"
        };
        for (String file : cssFiles) {
            URL cssUrl = MobaxtermFXApplication.class.getResource("/css/" + file);
            if (cssUrl != null) {
                scene.getStylesheets().add(cssUrl.toExternalForm());
            }
        }
        
        AppConfig config = AppConfigManager.loadConfig();
        
        // Apply theme from plugins
        List<ThemeExtensionPoint> themes = 
            AppContext.getPluginManager().getExtensions(ThemeExtensionPoint.class);
        for (ThemeExtensionPoint theme : themes) {
            if (theme.getThemeId().equals(config.getTheme())) {
                URL themeUrl = theme.getStylesheetUrl();
                if (themeUrl != null) {
                    scene.getStylesheets().add(themeUrl.toExternalForm());
                }
                break;
            }
        }
        
        return scene;
    }
}
