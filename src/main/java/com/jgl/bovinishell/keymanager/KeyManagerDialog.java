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
import javafx.stage.Window;
import javafx.stage.Stage;
import javafx.stage.Modality;
import javafx.scene.Scene;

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
    public static void show(Window owner) {
        try {
            FXMLLoader loader = new FXMLLoader(KeyManagerDialog.class.getResource("/fxml/key-manager-dialog.fxml"));
            loader.setResources(I18nUtils.getBundle());
            VBox content = loader.load();

            Stage dialogStage = new Stage();
            if (owner != null) {
                dialogStage.initOwner(owner);
            }
            dialogStage.initModality(Modality.WINDOW_MODAL);
            dialogStage.setTitle(I18nUtils.getString(I18nKeys.KEYMANAGER_TITLE));

            Scene scene = new Scene(content);
            ThemeUtils.applyCurrentTheme(scene);
            if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
                boolean isDark = com.jgl.bovinishell.config.AppConstants.THEME_DARK.equalsIgnoreCase(ThemeUtils.getEffectiveTheme());
                MacThemeHelper.setAppearance(isDark);
            }
            dialogStage.setScene(scene);

            KeyManagerDialogController controller = loader.getController();
            controller.setEnvironment(I18nUtils.getBundle());
            // 必须将 stage 传递给控制器，以便控制器能够关闭对话框，或者在内部进行处理
            controller.setDialogStage(dialogStage);

            dialogStage.showAndWait();
        } catch (IOException e) {
            log.error("Exception occurred: ", e);
        }
    }
}
