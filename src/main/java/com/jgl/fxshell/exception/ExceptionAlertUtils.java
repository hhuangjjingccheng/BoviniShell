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
        com.jgl.fxshell.utils.ThemeUtils.applyCurrentTheme(alert);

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

            ButtonType sendButtonType = new ButtonType("发送日志", javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
            ButtonType closeButtonType = new ButtonType("关闭", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
            fxmlDialogPane.getButtonTypes().setAll(sendButtonType, closeButtonType);

            fxmlDialogPane.setHeaderText(alert.getHeaderText());
            com.jgl.fxshell.utils.ThemeUtils.applyCurrentTheme(fxmlDialogPane);
            alert.setDialogPane(fxmlDialogPane);

            javafx.scene.control.ButtonBar buttonBar = (javafx.scene.control.ButtonBar) fxmlDialogPane.lookup(".button-bar");
            if (buttonBar != null) {
                buttonBar.setButtonMinWidth(0);
            }

            javafx.scene.control.Button sendBtn = (javafx.scene.control.Button) fxmlDialogPane.lookupButton(sendButtonType);
            javafx.scene.control.Button closeBtn = (javafx.scene.control.Button) fxmlDialogPane.lookupButton(closeButtonType);

            if (sendBtn != null) {
                sendBtn.setText("发送日志");
                sendBtn.getStyleClass().removeAll("button");
                sendBtn.getStyleClass().addAll("flat-btn", "flat-btn-success");
                sendBtn.setStyle("-fx-padding: 6 16; -fx-min-width: 90px; -fx-pref-width: 90px;");
                // 暂时不做功能：点击时消耗事件不关闭弹窗
                sendBtn.addEventFilter(javafx.event.ActionEvent.ACTION, javafx.event.Event::consume);
            }

            if (closeBtn != null) {
                closeBtn.setText("关 闭");
                closeBtn.getStyleClass().removeAll("button");
                closeBtn.getStyleClass().addAll("flat-btn", "flat-btn-secondary");
                closeBtn.setStyle("-fx-padding: 6 8; -fx-min-width: 52px; -fx-pref-width: 52px; -fx-max-width: 52px;");
            }

        } catch (IOException e) {
            log.error("Failed to load exception-dialog.fxml", e);
            alert.setContentText("[" + category.getDisplayName() + "] " + baseEx.getMessage());
        }

        alert.showAndWait();
    }
}
