package com.jgl.bovinishell.keymanager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.layout.VBox;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.ui.MacThemeHelper;

import java.io.IOException;

/**
 * 密钥管理对话框 (Key Manager Dialog)。
 * 负责展示已导入的 SSH 密钥列表，提供导入、移除、复制公钥以及生成新密钥等功能。
 */
public class KeyManagerDialog {
    private static final Logger log = LoggerFactory.getLogger(KeyManagerDialog.class);

    /**
     * 显示密钥管理主对话框。
     * @param owner 所属窗口
     */
    public static void show(javafx.stage.Window owner) {
        try {
            FXMLLoader loader = new FXMLLoader(KeyManagerDialog.class.getResource("/fxml/key-manager-dialog.fxml"));
            loader.setResources(I18nUtils.getBundle());
            VBox content = loader.load();

            javafx.stage.Stage dialogStage = new javafx.stage.Stage();
            if (owner != null) {
                dialogStage.initOwner(owner);
            }
            dialogStage.initModality(javafx.stage.Modality.WINDOW_MODAL);
            dialogStage.setTitle(I18nUtils.getString(I18nKeys.KEYMANAGER_TITLE));

            javafx.scene.Scene scene = new javafx.scene.Scene(content);
            ThemeUtils.applyCurrentTheme(scene);
            if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
                boolean isDark = com.jgl.bovinishell.config.AppConstants.THEME_DARK.equalsIgnoreCase(ThemeUtils.getEffectiveTheme());
                MacThemeHelper.setAppearance(isDark);
            }
            dialogStage.setScene(scene);

            KeyManagerDialogController controller = loader.getController();
            controller.setEnvironment(I18nUtils.getBundle());
            // Need to pass the stage to the controller so it can close it, or we handle it inside
            controller.setDialogStage(dialogStage);

            dialogStage.showAndWait();
        } catch (IOException e) {
            log.error("Exception occurred: ", e);
        }
    }
}
