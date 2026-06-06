package com.jgl.mobaxtermfx;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;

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
        java.io.File configFile = new java.io.File("app_config.json");
        if (!configFile.exists()) {
            // 首次打开，提示用户选择语言
            javafx.scene.control.Dialog<String> langDialog = new javafx.scene.control.Dialog<>();
            langDialog.setTitle("Select Language / 选择语言");
            langDialog.setHeaderText("Welcome! Please select your language.\n欢迎！请选择您的首选界面语言。");

            javafx.scene.control.ButtonType okButtonType = new javafx.scene.control.ButtonType("OK / 确定", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
            langDialog.getDialogPane().getButtonTypes().add(okButtonType);

            javafx.scene.layout.GridPane grid = new javafx.scene.layout.GridPane();
            grid.setHgap(10);
            grid.setVgap(10);
            grid.setPadding(new javafx.geometry.Insets(20, 100, 10, 10));

            javafx.scene.control.ComboBox<String> langComboBox = new javafx.scene.control.ComboBox<>();
            langComboBox.getItems().addAll("中文 (zh_CN)", "English (en_US)");
            if (java.util.Locale.getDefault().getLanguage().equals("zh")) {
                langComboBox.getSelectionModel().select("中文 (zh_CN)");
            } else {
                langComboBox.getSelectionModel().select("English (en_US)");
            }

            grid.add(new javafx.scene.control.Label("Language / 语言: "), 0, 0);
            grid.add(langComboBox, 1, 0);
            langDialog.getDialogPane().setContent(grid);

            langDialog.setResultConverter(dialogButton -> {
                if (dialogButton == okButtonType) {
                    return langComboBox.getValue();
                }
                return null;
            });

            java.util.Optional<String> result = langDialog.showAndWait();
            com.jgl.mobaxtermfx.config.AppConfig newConfig = new com.jgl.mobaxtermfx.config.AppConfig();
            result.ifPresent(lang -> {
                String newLang = lang.contains("English") ? "en_US" : "zh_CN";
                newConfig.setLanguage(newLang);
            });
            com.jgl.mobaxtermfx.config.AppConfigManager.saveConfig(newConfig);
        }

        // 加载全局配置并设置默认语言
        com.jgl.mobaxtermfx.config.AppConfig config = com.jgl.mobaxtermfx.config.AppConfigManager.loadConfig();
        if ("en_US".equals(config.getLanguage()) || "en".equals(config.getLanguage())) {
            java.util.Locale.setDefault(new java.util.Locale("en", "US"));
        } else {
            java.util.Locale.setDefault(new java.util.Locale("zh", "CN"));
        }

        // 通过 FXMLLoader 加载 FXML 布局文件，它包含了我们在 SceneBuilder 中设计的 UI 结构
        FXMLLoader fxmlLoader = new FXMLLoader(MobaxtermFXApplication.class.getResource("index-view.fxml"));
        fxmlLoader.setResources(java.util.ResourceBundle.getBundle("messages"));
        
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
