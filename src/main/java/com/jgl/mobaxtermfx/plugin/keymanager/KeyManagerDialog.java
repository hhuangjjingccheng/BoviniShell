package com.jgl.mobaxtermfx.plugin.keymanager;

import com.jgl.mobaxtermfx.config.AppConstants;
import com.jgl.mobaxtermfx.controller.MainController;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.util.ResourceBundle;

/**
 * 密钥管理对话框 (Key Manager Dialog)。
 * 负责展示已导入的 SSH 密钥列表，提供导入、移除、复制公钥以及生成新密钥等功能。
 */
public class KeyManagerDialog {
    /**
     * 表示 BUNDLE 的字段。
     */
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);

    /**
     * 显示密钥管理主对话框。
     * @param mainController 主界面控制器
     */
    public static void show(MainController mainController) {
        try {
            FXMLLoader loader = new FXMLLoader(KeyManagerDialog.class.getResource("/fxml/key-manager-dialog.fxml"));
            VBox content = loader.load();

            Dialog<Void> dialog = new Dialog<>();
            dialog.setTitle(BUNDLE.getString("keymanager.title"));

            ButtonType closeButtonType = new ButtonType(BUNDLE.getString("keymanager.btn.close"), ButtonBar.ButtonData.CANCEL_CLOSE);
            dialog.getDialogPane().getButtonTypes().add(closeButtonType);

            dialog.getDialogPane().setContent(content);

            KeyManagerDialogController controller = loader.getController();
            controller.setEnvironment(BUNDLE);

            dialog.showAndWait();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
