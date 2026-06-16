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
        alert.setTitle("System Error");
        if (t instanceof AppException) {
            alert.setHeaderText("Application Error");
        } else {
            alert.setHeaderText("An unexpected error occurred.");
        }

        try {
            FXMLLoader loader = new FXMLLoader(ExceptionAlertUtils.class.getResource("/fxml/exception-dialog.fxml"));
            // Mock a ResourceBundle or use the real one if needed, we'll just try to use AppConstants.RESOURCE_BUNDLE_NAME
            try {
                loader.setResources(ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME, Locale.getDefault()));
            } catch (Exception ignored) {
            }
            
            DialogPane fxmlDialogPane = loader.load();
            ExceptionDialogController controller = loader.getController();
            controller.setException(t);

            // Inherit the button types from the custom DialogPane if any, or just use OK
            fxmlDialogPane.getButtonTypes().addAll(ButtonType.OK);
            
            // Override the default DialogPane with our FXML-loaded one
            // Set the header text and header node from the old dialog pane, as FXML dialog pane might override it
            fxmlDialogPane.setHeaderText(alert.getHeaderText());
            alert.setDialogPane(fxmlDialogPane);

        } catch (IOException e) {
            // Fallback to basic text if FXML loading fails
            alert.setContentText(t.getMessage());
        }

        alert.showAndWait();
    }
}

