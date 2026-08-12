package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.utils.LicenseManager;
import com.jgl.bovinishell.utils.MachineUtils;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.VBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.LicenseActivatedEvent;
import com.google.gson.JsonObject;
import java.net.http.HttpClient;
import java.time.Duration;
import java.net.http.HttpRequest;
import java.net.URI;
import com.jgl.bovinishell.config.AppConstants;
import java.net.http.HttpResponse;
import javafx.application.Platform;
import com.google.gson.JsonParser;
import com.google.gson.JsonElement;

/**
 * 许可证设置页面控制器。
 * 负责处理软件的激活、机器码复制以及展示许可证状态等功能。
 */
public class SettingsLicenseController implements ISettingsPage {
    private static final Logger log = LoggerFactory.getLogger(SettingsLicenseController.class);

    @FXML private Label statusLabel;
    @FXML private TextField machineIdField;
    @FXML private Button copyBtn;
    @FXML private TextField licenseField;
    @FXML private Label msgLabel;
    @FXML private Button activateBtn;
    @FXML private VBox activationBox;

    private final BooleanProperty dirty = new SimpleBooleanProperty(false);
    
    private boolean originalActivatedState;

    /**
     * 初始化许可证设置页面。
     * 加载机器码，更新当前的激活状态标签，并监听许可证输入框的变化。
     */
    public void init() {
        machineIdField.setText(MachineUtils.getMachineId());
        
        originalActivatedState = LicenseManager.isActivated();
        updateStatusLabel(originalActivatedState);
        
        licenseField.textProperty().addListener((obs, oldVal, newVal) -> {
            msgLabel.setText("");
            if (newVal != null && !newVal.trim().isEmpty() && !originalActivatedState) {
                dirty.set(true);
            } else {
                dirty.set(false);
            }
        });
    }

    private void updateStatusLabel(boolean activated) {
        if (activated) {
            statusLabel.setText("已激活");
            statusLabel.setStyle("-fx-font-size: 14px; -fx-text-fill: #4caf50; -fx-font-weight: bold;");
            if (activationBox != null) {
                activationBox.setVisible(false);
                activationBox.setManaged(false);
            }
            licenseField.setDisable(true);
            activateBtn.setDisable(true);
            msgLabel.setText("软件已成功激活。");
            msgLabel.setStyle("-fx-text-fill: #4caf50;");
        } else {
            statusLabel.setText("未激活");
            statusLabel.setStyle("-fx-font-size: 14px; -fx-text-fill: #e57373; -fx-font-weight: bold;");
            if (activationBox != null) {
                activationBox.setVisible(true);
                activationBox.setManaged(true);
            }
            licenseField.setDisable(false);
            activateBtn.setDisable(false);
        }
    }

    @FXML
    private void onCopyMachineId(ActionEvent event) {
        Clipboard clipboard = Clipboard.getSystemClipboard();
        ClipboardContent content = new ClipboardContent();
        content.putString(machineIdField.getText());
        clipboard.setContent(content);
        msgLabel.setText("机器码已复制！");
        msgLabel.setStyle("-fx-text-fill: #4caf50;");
    }

    @FXML
    private void onActivate(ActionEvent event) {
        String key = licenseField.getText();
        if (key == null || key.trim().isEmpty()) {
            msgLabel.setText("请输入激活密钥");
            msgLabel.setStyle("-fx-text-fill: #e57373;");
            return;
        }
        
        // 如果输入看起来像是一个 JWT（包含点号），则立即尝试本地激活
        if (key.contains(".")) {
            if (LicenseManager.activate(key)) {
                updateStatusLabel(true);
                originalActivatedState = true;
                dirty.set(false); // Applied immediately
                EventBusManager.post(new LicenseActivatedEvent());
            } else {
                msgLabel.setText("无效的激活密钥！");
                msgLabel.setStyle("-fx-text-fill: #e57373;");
            }
            return;
        }

        // 否则，执行在线激活流程
        msgLabel.setText("正在激活中，请稍候...");
        msgLabel.setStyle("-fx-text-fill: #a9b7c6;");
        activateBtn.setDisable(true);
        licenseField.setDisable(true);

        String machineId = MachineUtils.getMachineId();
        
        JsonObject payload = new JsonObject();
        payload.addProperty("licenseKey", key.trim());
        payload.addProperty("machineId", machineId);
        
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
                
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(AppConstants.API_ACTIVATION_URL))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString()))
                .build();

        client.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenAccept(response -> {
                    Platform.runLater(() -> {
                        activateBtn.setDisable(false);
                        licenseField.setDisable(false);
                        
                        if (response.statusCode() == 200) {
                            try {
                                JsonObject respJson = JsonParser.parseString(response.body()).getAsJsonObject();
                                int code = respJson.has("code") ? respJson.get("code").getAsInt() : -1;
                                
                                if (code == 200 || code == 0) {
                                    String jwtToken = null;
                                    if (respJson.has("data")) {
                                        JsonElement dataElem = respJson.get("data");
                                        if (dataElem.isJsonObject() && dataElem.getAsJsonObject().has("jwtToken")) {
                                            jwtToken = dataElem.getAsJsonObject().get("jwtToken").getAsString();
                                        } else if (dataElem.isJsonPrimitive()) {
                                            jwtToken = dataElem.getAsString();
                                        }
                                    }
                                    
                                    if (jwtToken != null && !jwtToken.isEmpty()) {
                                        if (LicenseManager.activate(jwtToken)) {
                                            updateStatusLabel(true);
                                            originalActivatedState = true;
                                            dirty.set(false);
                                            EventBusManager.post(new LicenseActivatedEvent());
                                            msgLabel.setText("激活成功！");
                                            msgLabel.setStyle("-fx-text-fill: #4caf50;");
                                        } else {
                                            msgLabel.setText("服务器返回的证书无效！");
                                            msgLabel.setStyle("-fx-text-fill: #e57373;");
                                        }
                                    } else {
                                        msgLabel.setText("服务器返回数据格式异常！");
                                        msgLabel.setStyle("-fx-text-fill: #e57373;");
                                    }
                                } else {
                                    String msg = respJson.has("msg") ? respJson.get("msg").getAsString() : "未知错误";
                                    msgLabel.setText("激活失败：" + msg);
                                    msgLabel.setStyle("-fx-text-fill: #e57373;");
                                }
                            } catch (Exception e) {
                                log.error("Failed to parse activation response", e);
                                msgLabel.setText("解析服务器响应失败！");
                                msgLabel.setStyle("-fx-text-fill: #e57373;");
                            }
                        } else {
                            msgLabel.setText("网络请求失败，状态码：" + response.statusCode());
                            msgLabel.setStyle("-fx-text-fill: #e57373;");
                        }
                    });
                })
                .exceptionally(ex -> {
                    Platform.runLater(() -> {
                        activateBtn.setDisable(false);
                        licenseField.setDisable(false);
                        msgLabel.setText("网络连接失败，请检查网络设置！");
                        msgLabel.setStyle("-fx-text-fill: #e57373;");
                        log.error("Activation request failed", ex);
                    });
                    return null;
                });
    }

    /**
     * 获取配置是否发生修改的属性。
     *
     * @return 脏状态布尔属性
     */
    @Override
    public BooleanProperty dirtyProperty() {
        return dirty;
    }

    /**
     * 应用并保存当前的修改。
     */
    @Override
    public void applyChanges() {
        // 校验和保存逻辑已经在 onActivate 方法中完成。
        // 如果用户没有点击“激活”按钮，而是直接点击了主对话框中的“应用”，则在此处重新触发激活逻辑。
        if (dirty.get()) {
            onActivate(null);
        }
    }

    /**
     * 取消当前的修改并恢复初始状态。
     */
    @Override
    public void cancelChanges() {
        licenseField.clear();
        dirty.set(false);
        msgLabel.setText("");
    }
}
