package com.jgl.fxshell.exception;

import com.jgl.fxshell.config.AppConstants;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;

import java.io.IOException;
import java.util.Locale;
import java.util.ResourceBundle;

/**
 * 异常弹窗工具类。
 * 用于在 UI 层优雅地展示异常信息给用户。
 */
public class ExceptionAlertUtils {

    /**
     * 显示错误对话框，如果在非 UI 线程调用会自动切换到 UI 线程。
     *
     * @param t 抛出的异常
     */
    public static void showErrorDialog(Throwable t) {
        if (Platform.isFxApplicationThread()) {
            showDialogInternal(t);
        } else {
            Platform.runLater(() -> showDialogInternal(t));
        }
    }

    private static void showDialogInternal(Throwable t) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        
        // 关键：将主窗口设置为 Alert 的 Owner，确保报错弹窗始终居中显示在主窗口的正中心
        if (com.jgl.fxshell.MobaxtermFXApplication.getPrimaryStage() != null) {
            alert.initOwner(com.jgl.fxshell.MobaxtermFXApplication.getPrimaryStage());
        }

        alert.setTitle("System Error");
        if (t instanceof AppException) {
            alert.setHeaderText("Application Error");
        } else {
            alert.setHeaderText("An unexpected error occurred.");
        }

        try {
            FXMLLoader loader = new FXMLLoader(ExceptionAlertUtils.class.getResource("/fxml/exception-dialog.fxml"));
            // Mock 一个 ResourceBundle 或在需要时使用真实的，我们只需尝试使用 AppConstants.RESOURCE_BUNDLE_NAME
            try {
                loader.setResources(ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME, Locale.getDefault()));
            } catch (Exception ignored) {
            }
            
            DialogPane fxmlDialogPane = loader.load();
            ExceptionDialogController controller = loader.getController();
            controller.setException(t);

            // 如果有的话，从自定义 DialogPane 继承按钮类型，或者直接使用 OK
            fxmlDialogPane.getButtonTypes().addAll(ButtonType.OK);
            
            // 用我们 FXML 加载的 DialogPane 覆盖默认的 DialogPane
            // 从旧的 dialog pane 设置头部文本和头部节点，因为 FXML dialog pane 可能会覆盖它
            fxmlDialogPane.setHeaderText(alert.getHeaderText());
            alert.setDialogPane(fxmlDialogPane);

        } catch (IOException e) {
            // 如果 FXML 加载失败，回退到基础文本
            alert.setContentText(t.getMessage());
        }

        alert.showAndWait();
    }
}

