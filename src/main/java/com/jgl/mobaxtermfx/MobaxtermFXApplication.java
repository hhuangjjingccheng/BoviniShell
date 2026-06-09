package com.jgl.mobaxtermfx;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.scene.control.Dialog;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ButtonBar;
import javafx.scene.layout.GridPane;
import javafx.geometry.Insets;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import com.jgl.mobaxtermfx.config.AppConfig;
import com.jgl.mobaxtermfx.config.AppConfigManager;
import com.jgl.mobaxtermfx.config.AppConstants;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.Optional;
import java.util.ResourceBundle;

/**
 * JavaFX 应用程序的实际主类，继承自 Application。
 * 负责加载主界面布局文件并显示主窗口。
 */
public class MobaxtermFXApplication extends Application {
    
    /**
     * JavaFX 生命周期的入口点
     * @param stage JavaFX 中的主舞台（主窗口）
     */
    @Override
    public void start(Stage stage) throws IOException {
        File configFile = new File("app_config.json");
        if (!configFile.exists()) {
            // 首次打开，提示用户选择语言
            Dialog<String> langDialog = new Dialog<>();
            langDialog.setTitle("Select Language / 选择语言");
            langDialog.setHeaderText("Welcome! Please select your language.\n欢迎！请选择您的首选界面语言。");

            ButtonType okButtonType = new ButtonType("OK / 确定", ButtonBar.ButtonData.OK_DONE);
            langDialog.getDialogPane().getButtonTypes().add(okButtonType);

            GridPane grid = new GridPane();
            grid.setHgap(10);
            grid.setVgap(10);
            grid.setPadding(new Insets(20, 100, 10, 10));

            ResourceBundle tempBundle = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME, Locale.getDefault());
            String zhLang = tempBundle.getString("index.settings.lang.zh");
            String enLang = tempBundle.getString("index.settings.lang.en");

            ComboBox<String> langComboBox = new ComboBox<>();
            langComboBox.getItems().addAll(zhLang, enLang);
            if (Locale.getDefault().getLanguage().equals("zh")) {
                langComboBox.getSelectionModel().select(zhLang);
            } else {
                langComboBox.getSelectionModel().select(enLang);
            }

            grid.add(new Label("Language / 语言: "), 0, 0);
            grid.add(langComboBox, 1, 0);
            langDialog.getDialogPane().setContent(grid);

            langDialog.setResultConverter(dialogButton -> {
                if (dialogButton == okButtonType) {
                    return langComboBox.getValue();
                }
                return null;
            });

            Optional<String> result = langDialog.showAndWait();
            AppConfig newConfig = new AppConfig();
            result.ifPresent(lang -> {
                String newLang = lang.contains("English") || lang.equals(enLang) ? AppConstants.LANG_EN_US : AppConstants.LANG_ZH_CN;
                newConfig.setLanguage(newLang);
            });
            AppConfigManager.saveConfig(newConfig);
        }

        // 加载全局配置并设置默认语言环境
        AppConfig config = AppConfigManager.loadConfig();
        if (AppConstants.LANG_EN_US.equals(config.getLanguage()) || "en".equals(config.getLanguage())) {
            Locale.setDefault(new Locale("en", "US"));
        } else {
            Locale.setDefault(new Locale("zh", "CN"));
        }

        // 通过 FXMLLoader 加载 FXML 布局文件，并注入相应的资源字典（用于多语言）
        FXMLLoader fxmlLoader = new FXMLLoader(MobaxtermFXApplication.class.getResource("/fxml/main-layout.fxml"));
        fxmlLoader.setResources(ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME));
        
        // 创建主场景，设置默认分辨率为 800x600
        Scene scene = new Scene(fxmlLoader.load(), 800, 600);
        
        // 加载全局 CSS 样式表
        scene.getStylesheets().add(MobaxtermFXApplication.class.getResource("/styles.css").toExternalForm());
        
        // 设置窗口标题
        stage.setTitle("MobaXtermFX");
        // 将场景附加到舞台
        stage.setScene(scene);
        // 显示主窗口
        stage.show();
    }
}
