package com.jgl.fxshell.exception;

import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;

import java.io.PrintWriter;
import java.io.StringWriter;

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
        alert.setHeaderText("An unexpected error occurred.");
        
        String contentText = t.getMessage();
        if (t instanceof AppException) {
            AppException appEx = (AppException) t;
            // 可以在此处结合 I18nUtils 读取 messageKey
            contentText = "[" + appEx.getErrorCode().getCode() + "] " + appEx.getMessage();
            alert.setHeaderText("Application Error");
        }
        
        alert.setContentText(contentText != null ? contentText : "Unknown Error");

        // 创建可展开的详细堆栈信息面板
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        t.printStackTrace(pw);
        String exceptionText = sw.toString();

        Label label = new Label("The exception stacktrace was:");

        TextArea textArea = new TextArea(exceptionText);
        textArea.setEditable(false);
        textArea.setWrapText(true);

        textArea.setMaxWidth(Double.MAX_VALUE);
        textArea.setMaxHeight(Double.MAX_VALUE);
        GridPane.setVgrow(textArea, Priority.ALWAYS);
        GridPane.setHgrow(textArea, Priority.ALWAYS);

        GridPane expContent = new GridPane();
        expContent.setMaxWidth(Double.MAX_VALUE);
        expContent.add(label, 0, 0);
        expContent.add(textArea, 0, 1);

        // 将可展开内容加入 Alert
        alert.getDialogPane().setExpandableContent(expContent);

        alert.showAndWait();
    }
}
