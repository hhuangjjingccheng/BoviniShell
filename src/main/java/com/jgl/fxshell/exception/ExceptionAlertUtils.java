package com.jgl.fxshell.exception;

import com.jgl.fxshell.config.AppConstants;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Locale;
import java.util.ResourceBundle;

/**
 * 异常弹窗工具类。
 * 用于在 UI 层优雅地展示三类系统异常（ProgramException, ServerException, OtherException）给用户。
 */
public class ExceptionAlertUtils {
    private static final Logger log = LoggerFactory.getLogger(ExceptionAlertUtils.class);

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

        if (com.jgl.fxshell.MobaxtermFXApplication.getPrimaryStage() != null) {
            alert.initOwner(com.jgl.fxshell.MobaxtermFXApplication.getPrimaryStage());
        }

        BaseException baseEx;
        if (t instanceof BaseException) {
            baseEx = (BaseException) t;
        } else {
            baseEx = new OtherException(ErrorCode.OTHER_UNCAUGHT_RUNTIME_ERROR, t);
        }

        ExceptionCategory category = baseEx.getCategory();
        alert.setTitle("FXShell - " + category.getDisplayName());
        alert.setHeaderText("[" + category.getDisplayName() + "] " + category.getEnglishName());

        try {
            FXMLLoader loader = new FXMLLoader(ExceptionAlertUtils.class.getResource("/fxml/exception-dialog.fxml"));
            try {
                loader.setResources(ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME, Locale.getDefault()));
            } catch (Exception ignored) {
            }

            DialogPane fxmlDialogPane = loader.load();
            ExceptionDialogController controller = loader.getController();
            controller.setException(baseEx);

            fxmlDialogPane.getButtonTypes().addAll(ButtonType.OK);
            fxmlDialogPane.setHeaderText(alert.getHeaderText());
            alert.setDialogPane(fxmlDialogPane);

        } catch (IOException e) {
            log.error("Failed to load exception-dialog.fxml", e);
            alert.setContentText("[" + category.getDisplayName() + "] " + baseEx.getMessage());
        }

        alert.showAndWait();
    }
}
