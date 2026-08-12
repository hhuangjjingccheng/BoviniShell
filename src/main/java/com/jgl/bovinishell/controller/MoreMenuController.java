package com.jgl.bovinishell.controller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.jgl.bovinishell.config.AppConstants;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.layout.BorderPane;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;

/**
 * “更多”菜单的控制器。
 * 负责处理主界面顶部“更多”菜单（如设置、插件、主题、关于等）的点击事件和弹窗逻辑。
 */
public class MoreMenuController {
    private static final Logger log = LoggerFactory.getLogger(MoreMenuController.class);


    private Runnable onSettingsClosedCallback;
    private Window ownerWindow;

    /**
     * 设置当设置对话框关闭时的回调方法。
     * @param callback 回调的可执行对象
     */
    public void setOnSettingsClosedCallback(Runnable callback) {
        this.onSettingsClosedCallback = callback;
    }

    /**
     * 设置当前菜单所属的父窗口，用于弹窗的所有者绑定。
     * @param ownerWindow 父窗口实例
     */
    public void setOwnerWindow(Window ownerWindow) {
        this.ownerWindow = ownerWindow;
    }

    /**
     * 处理“检查更新”按钮点击事件，弹出更新提示框。
     */
    @FXML
    public void onUpdateClick() {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        ThemeUtils.applyCurrentTheme(alert);
        alert.setTitle(I18nUtils.getString(I18nKeys.MORE_MENU_UPDATE_CHECK_TITLE));
        alert.setHeaderText(null);
        alert.setContentText(I18nUtils.getString(I18nKeys.MORE_MENU_UPDATE_CHECK_CONTENT));
        alert.showAndWait();
    }

    /**
     * 处理“设置”按钮点击事件，打开设置对话框。
     */
    @FXML
    public void onSettingsClick() {
        openSettingsDialog(I18nUtils.getString(I18nKeys.SETTINGS_TREE_PLUGINS));
    }

    /**
     * 处理“插件”按钮点击事件，打开设置对话框并定位到插件页。
     */
    @FXML
    public void onPluginsClick() {
        openSettingsDialog(I18nUtils.getString(I18nKeys.SETTINGS_TREE_PLUGINS));
    }

    /**
     * 处理“主题”按钮点击事件，打开设置对话框并定位到外观设置页。
     */
    @FXML
    public void onThemeClick() {
        openSettingsDialog(I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCE));
    }

    /**
     * 处理“快捷键”按钮点击事件，打开设置对话框并定位到编辑器设置页。
     */
    @FXML
    public void onKeymapClick() {
        openSettingsDialog(I18nUtils.getString(I18nKeys.SETTINGS_TREE_EDITOR));
    }

    /**
     * 打开设置对话框并根据传入的目标菜单自动选中。
     * @param targetMenu 期望在设置窗口中高亮的菜单名称
     */
    private void openSettingsDialog(String targetMenu) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/settings-dialog.fxml"));
            loader.setResources(I18nUtils.getBundle());
            BorderPane page = loader.load();
            
            Stage dialogStage = new Stage();
            dialogStage.setTitle(I18nUtils.getString(I18nKeys.INDEX_SETTINGS_TITLE));
            dialogStage.initModality(Modality.WINDOW_MODAL);
            if (ownerWindow != null) {
                dialogStage.initOwner(ownerWindow);
            }
            
            Scene scene = new Scene(page);
            ThemeUtils.applyCurrentTheme(scene);
            dialogStage.setScene(scene);
            
            SettingsDialogController controller = loader.getController();
            controller.init();
            if (targetMenu != null) {
                controller.selectMenu(targetMenu);
            }
            
            dialogStage.showAndWait();
            
            if (onSettingsClosedCallback != null) {
                onSettingsClosedCallback.run();
            }
        } catch (IOException e) {
            log.error("Exception occurred: ", e);
        }
    }
}
