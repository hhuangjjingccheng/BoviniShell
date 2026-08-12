package com.jgl.bovinishell.utils;

import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;

import java.util.Optional;

/**
 * 对话框工具类。
 * 封装了 JavaFX 原生 Alert 对话框的常用操作。
 */
public class DialogUtils {

    /**
     * 显示信息提示框 (Information)
     * @param messageKey 国际化词条名称，非具体字符串
     */
    public static void showInformation(String messageKey) {
        showInformationDirectly(I18nUtils.getString(messageKey));
    }

    /**
     * 显示警告提示框 (Warning)
     * @param messageKey 国际化词条名称，非具体字符串
     */
    public static void showWarning(String messageKey) {
        showWarningDirectly(I18nUtils.getString(messageKey));
    }

    /**
     * 显示错误提示框 (Error)
     * @param messageKey 国际化词条名称，非具体字符串
     */
    public static void showError(String messageKey) {
        showErrorDirectly(I18nUtils.getString(messageKey));
    }

    /**
     * 弹出确认对话框 (Confirmation)，阻塞等待用户选择
     * @param messageKey 国际化词条名称，非具体字符串
     * @return 返回 true 表示点击了 OK，返回 false 表示点击了取消
     */
    public static boolean showConfirmation(String messageKey) {
        return showConfirmationDirectly(I18nUtils.getString(messageKey));
    }

    // --- 内部真实调用方法，限制访问修饰符，避免被滥用传入硬编码字符串 ---

    /**
     * 直接显示信息提示框，可以在非 JavaFX 线程调用。
     *
     * @param message 提示信息内容
     */
    public static void showInformationDirectly(String message) {
        if (Platform.isFxApplicationThread()) {
            showAlert(Alert.AlertType.INFORMATION, message);
        } else {
            Platform.runLater(() -> showAlert(Alert.AlertType.INFORMATION, message));
        }
    }

    /**
     * 直接显示警告提示框，可以在非 JavaFX 线程调用。
     *
     * @param message 警告信息内容
     */
    public static void showWarningDirectly(String message) {
        if (Platform.isFxApplicationThread()) {
            showAlert(Alert.AlertType.WARNING, message);
        } else {
            Platform.runLater(() -> showAlert(Alert.AlertType.WARNING, message));
        }
    }

    /**
     * 直接显示错误提示框，可以在非 JavaFX 线程调用。
     *
     * @param message 错误信息内容
     */
    public static void showErrorDirectly(String message) {
        if (Platform.isFxApplicationThread()) {
            showAlert(Alert.AlertType.ERROR, message);
        } else {
            Platform.runLater(() -> showAlert(Alert.AlertType.ERROR, message));
        }
    }

    /**
     * 直接弹出确认对话框，必须在 JavaFX 应用线程调用，否则抛出异常。
     *
     * @param message 确认信息内容
     * @return 返回 true 表示点击了 OK，返回 false 表示点击了取消
     */
    public static boolean showConfirmationDirectly(String message) {
        // 确认框是阻塞的，并且期望返回结果，必须在 JavaFX 应用线程上原生运行
        if (!Platform.isFxApplicationThread()) {
            throw new IllegalStateException("DialogUtils.showConfirmation must be called on JavaFX Application Thread");
        }
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.OK, ButtonType.CANCEL);
        alert.setHeaderText(null);
        Optional<ButtonType> result = alert.showAndWait();
        return result.isPresent() && result.get() == ButtonType.OK;
    }

    /**
     * 内部显示警告框的辅助方法。
     *
     * @param type 警告框类型
     * @param message 提示信息内容
     */
    private static void showAlert(Alert.AlertType type, String message) {
        Alert alert = new Alert(type, message, ButtonType.OK);
        alert.setHeaderText(null);
        alert.showAndWait();
    }
}
