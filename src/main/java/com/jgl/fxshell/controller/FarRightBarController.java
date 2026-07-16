package com.jgl.fxshell.controller;

import com.jgl.fxshell.config.I18nKeys;
import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.ToggleToolWindowEvent;
import com.jgl.fxshell.keymanager.KeyManagerDialog;
import com.jgl.fxshell.utils.I18nUtils;
import com.jgl.fxshell.utils.SvgUtils;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import com.google.common.eventbus.Subscribe;
import com.jgl.fxshell.core.event.NewNotificationEvent;
import javafx.application.Platform;

/**
 * 最右侧工具栏控制器，负责处理快捷系统信息面板按钮等的事件交互。
 */
public class FarRightBarController {
    private static final Logger log = LoggerFactory.getLogger(FarRightBarController.class);

    
    /**
     * 表示 mainController 的字段。
     */
    private MainController mainController;

    @FXML private ToggleButton keyManagerBtn;
    @FXML private ToggleButton noticeBtn;
    @FXML private ToggleButton systemInfoBtn;

    private Circle noticeRedDot;

    /**
     * 初始化控制器。
     * @param mainController 绑定的主界面控制器
     */
    public void init(MainController mainController) {
        EventBusManager.register(this);
        this.mainController = mainController;
        if (keyManagerBtn != null) {
            SvgUtils.SvgIconData keyIconData = SvgUtils.parseSvg("/icon/key.svg");
            Node keyIcon = SvgUtils.createSvgIconNode(keyIconData, "#7a7a7a", 22);
            keyManagerBtn.setGraphic(keyIcon);
            keyManagerBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            keyManagerBtn.setMaxWidth(Double.MAX_VALUE);
            keyManagerBtn.setToggleGroup(mainController.getSidebarToggleGroup());
        }

        if (noticeBtn != null) {
            SvgUtils.SvgIconData noticeIconData = SvgUtils.parseSvg("/icon/notice-active.svg");
            Node noticeIcon = SvgUtils.createSvgIconNode(noticeIconData, "#7a7a7a", 22);
            
            noticeRedDot = new Circle(4, Color.web("#f44336"));
            noticeRedDot.setManaged(false);
            noticeRedDot.setTranslateX(7);
            noticeRedDot.setTranslateY(-7);
            noticeRedDot.setVisible(false);
            
            StackPane stack = new StackPane(noticeIcon, noticeRedDot);
            
            noticeBtn.setGraphic(stack);
            noticeBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            noticeBtn.setMaxWidth(Double.MAX_VALUE);
            noticeBtn.setToggleGroup(mainController.getSidebarToggleGroup());
            
            noticeBtn.selectedProperty().addListener((obs, oldVal, newVal) -> {
                if (newVal) {
                    noticeRedDot.setVisible(false);
                }
            });
        }
        
        if (systemInfoBtn != null) {
            SvgUtils.SvgIconData sysIconData = SvgUtils.parseSvg("/icon/boxicons--computer.svg");
            Node sysIcon = SvgUtils.createSvgIconNode(sysIconData, "#7a7a7a", 22);
            systemInfoBtn.setGraphic(sysIcon);
            systemInfoBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            systemInfoBtn.setMaxWidth(Double.MAX_VALUE);
            systemInfoBtn.setToggleGroup(mainController.getSidebarToggleGroup());
        }
    }

    /**
     * 执行 openKeyManager 相关的操作逻辑。
     */
    @FXML
    protected void openKeyManager() {
        javafx.stage.Window owner = null;
        if (keyManagerBtn != null && keyManagerBtn.getScene() != null) {
            owner = keyManagerBtn.getScene().getWindow();
        }
        KeyManagerDialog.show(owner);
    }

    @FXML
    protected void openNotice() {
        EventBusManager.post(new ToggleToolWindowEvent("Notification"));
    }

    /**
     * 执行 openSystemInfo 相关的操作逻辑。
     */
    @FXML
    protected void openSystemInfo() {
        EventBusManager.post(new ToggleToolWindowEvent("SystemInfo"));
    }
    
    @Subscribe
    public void onNewNotification(NewNotificationEvent event) {
        if (noticeRedDot != null && !noticeBtn.isSelected()) {
            Platform.runLater(() -> noticeRedDot.setVisible(true));
        }
    }
}
