package com.jgl.bovinishell.exception;

import com.jgl.bovinishell.BoviniShellApplication;
import com.jgl.bovinishell.config.AppConstants;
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
import java.util.Optional;
import java.util.Map;
import java.util.HashMap;
import java.io.StringWriter;
import java.io.PrintWriter;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import com.google.gson.Gson;
import com.jgl.bovinishell.config.NotificationManager;
import com.jgl.bovinishell.utils.ThemeUtils;

import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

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

    /**
     * 内部显示对话框的方法。
     *
     * @param t 抛出的异常
     */
    private static void showDialogInternal(Throwable t) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);

        if (BoviniShellApplication.getPrimaryStage() != null) {
            alert.initOwner(BoviniShellApplication.getPrimaryStage());
        }

        BaseException baseEx;
        if (t instanceof BaseException) {
            baseEx = (BaseException) t;
        } else {
            baseEx = new OtherException(ErrorCode.OTHER_UNCAUGHT_RUNTIME_ERROR, t);
        }

        ExceptionCategory category = baseEx.getCategory();
        alert.setTitle("BoviniShell - " + category.getDisplayName());
        alert.setHeaderText("[" + category.getDisplayName() + "] " + category.getEnglishName());

        try {
            FXMLLoader loader = new FXMLLoader(ExceptionAlertUtils.class.getResource("/fxml/exception-dialog.fxml"));
            try {
                loader.setResources(ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME, Locale.getDefault()));
            } catch (Exception ignored) {
                // 忽略资源包加载异常
            }

            DialogPane fxmlDialogPane = loader.load();
            ExceptionDialogController controller = loader.getController();
            controller.setException(baseEx);

            ButtonType sendButtonType = new ButtonType("发送日志", ButtonBar.ButtonData.CANCEL_CLOSE);
            fxmlDialogPane.getButtonTypes().setAll(sendButtonType);

            fxmlDialogPane.setHeaderText(alert.getHeaderText());
            ThemeUtils.applyCurrentTheme(fxmlDialogPane);
            alert.setDialogPane(fxmlDialogPane);

            ButtonBar buttonBar = (ButtonBar) fxmlDialogPane.lookup(".button-bar");
            if (buttonBar != null) {
                buttonBar.setButtonMinWidth(0);
            }

            Button sendBtn = (Button) fxmlDialogPane.lookupButton(sendButtonType);

            if (sendBtn != null) {
                // 定制发送日志按钮的样式
                sendBtn.setText("发送日志");
                sendBtn.getStyleClass().removeAll("button");
                sendBtn.getStyleClass().addAll("flat-btn", "flat-btn-success");
                sendBtn.setStyle("-fx-padding: 6 16; -fx-min-width: 90px; -fx-pref-width: 90px;");
                sendBtn.addEventFilter(ActionEvent.ACTION, ev -> {
                    ev.consume(); // 阻止默认关闭弹窗
                    openSendLogEmailDialog(t);
                });
            }

        } catch (IOException e) {
            log.error("Failed to load exception-dialog.fxml", e);
            alert.setContentText("[" + category.getDisplayName() + "] " + baseEx.getMessage());
        }

        alert.showAndWait();
    }

    /**
     * 弹出电子邮箱输入对话框（选填），允许用户选择直接发送或填入邮箱后发送错误日志。
     *
     * @param t 抛出的异常
     */
    private static void openSendLogEmailDialog(Throwable t) {
        Dialog<String> emailDialog = new Dialog<>();
        emailDialog.setTitle("发送错误日志");
        
        DialogPane dialogPane = emailDialog.getDialogPane();
        ThemeUtils.applyCurrentTheme(dialogPane);
        if (BoviniShellApplication.getPrimaryStage() != null) {
            emailDialog.initOwner(BoviniShellApplication.getPrimaryStage());
        }

        ButtonType sendBtnType = new ButtonType("发送", ButtonBar.ButtonData.OK_DONE);
        dialogPane.getButtonTypes().addAll(sendBtnType);

        VBox content = new VBox(14);
        content.setPadding(new Insets(20, 24, 16, 24));
        content.getStyleClass().add("dialog-vbox-root");

        Label titleLabel = new Label("发送错误日志到开发团队");
        titleLabel.setStyle("-fx-font-size: 13px; -fx-font-weight: bold;");

        Label subLabel = new Label("填写您的电子邮箱（选填），以便我们在修复问题后与您联系；也可以留空直接发送。");
        subLabel.setWrapText(true);
        subLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: -fx-color-text-muted;");

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setAlignment(Pos.CENTER_LEFT);

        Label emailLabel = new Label("电子邮箱（选填）：");
        emailLabel.setStyle("-fx-font-size: 12px;");
        TextField emailField = new TextField();
        emailField.setPromptText("如: yourname@example.com");
        emailField.setPrefWidth(220);
        emailField.getStyleClass().add("search-field-custom");

        Label errorTipLabel = new Label();
        errorTipLabel.setStyle("-fx-text-fill: #FF0000; -fx-font-size: 11px;");
        errorTipLabel.setVisible(false);
        errorTipLabel.setManaged(false);

        grid.add(emailLabel, 0, 0);
        grid.add(emailField, 1, 0);
        grid.add(errorTipLabel, 1, 1);

        content.getChildren().addAll(titleLabel, subLabel, grid);
        dialogPane.setContent(content);

        ThemeUtils.applyCurrentTheme(emailDialog);

        // 绑定按钮过滤器拦截非法的电子邮箱输入
        Button sendBtn = (Button) dialogPane.lookupButton(sendBtnType);
        if (sendBtn != null) {
            sendBtn.addEventFilter(ActionEvent.ACTION, event -> {
                String input = emailField.getText() != null ? emailField.getText().trim() : "";
                if (!input.isEmpty()) {
                    String emailRegex = "^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$";
                    if (!input.matches(emailRegex)) {
                        event.consume(); // 拦截点击，阻止对话框关闭
                        emailField.setStyle("-fx-border-color: #FF0000 !important;");
                        errorTipLabel.setText("* 邮箱格式不正确，请重新输入或留空直接发送");
                        errorTipLabel.setVisible(true);
                        errorTipLabel.setManaged(true);
                        return;
                    }
                }
                emailField.setStyle(null);
                errorTipLabel.setVisible(false);
                errorTipLabel.setManaged(false);
            });
        }

        // 输入变动时恢复默认样式
        emailField.textProperty().addListener((obs, oldVal, newVal) -> {
            emailField.setStyle(null);
            errorTipLabel.setVisible(false);
            errorTipLabel.setManaged(false);
        });

        emailDialog.setResultConverter(btn -> {
            if (btn == sendBtnType) {
                return emailField.getText() != null ? emailField.getText().trim() : "";
            }
            return null;
        });

        Optional<String> result = emailDialog.showAndWait();
        result.ifPresent(email -> sendLogToRemoteServer(t, email));
    }

    /**
     * 将错误堆栈、操作系统平台与邮箱打成 JSON 报文，异步 POST 请求发送至远程服务器。
     *
     * @param t 抛出的异常
     * @param email 用户输入的邮箱
     */
    private static void sendLogToRemoteServer(Throwable t, String email) {
        // 1. 判断操作系统平台
        String os = System.getProperty("os.name", "").toLowerCase();
        String platform = os.contains("mac") ? "mac" : (os.contains("win") ? "windows" : "linux");

        // 2. 提取完整错误日志
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        if (t != null) {
            t.printStackTrace(pw);
        }
        String errorLog = sw.toString();

        // 3. 构造 JSON
        Map<String, String> payload = new HashMap<>();
        payload.put("errorLog", errorLog);
        payload.put("platform", platform);
        payload.put("email", email != null ? email : "");
//        payload.put("create_time", String.valueOf(System.currentTimeMillis()));
        String jsonPayload = new Gson().toJson(payload);

        // 4. 异步 HTTP POST 发送
        try {
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(3))
                    .build();

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("http://47.116.42.175:9000/eum_bovinishell/insert"))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .timeout(Duration.ofSeconds(3))
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload, StandardCharsets.UTF_8))
                    .build();

            client.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenAccept(response -> {
                        Platform.runLater(() -> {
                            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                                NotificationManager.addInfo("日志发送", "日志发送成功！感谢您的反馈。");
                            } else {
                                NotificationManager.addError("日志发送", "日志发送失败，服务器响应 HTTP " + response.statusCode());
                            }
                        });
                    })
                    .exceptionally(ex -> {
                        Platform.runLater(() -> {
                            NotificationManager.addError("日志发送", "日志发送失败：无法连接至接收端服务 (http://127.0.0.1:9000/eum_bovinishell/insert)");
                        });
                        return null;
                    });
        } catch (Exception e) {
            log.error("Failed to execute log submission request", e);
            NotificationManager.addError("日志发送", "日志发送异常：" + e.getMessage());
        }
    }
}
