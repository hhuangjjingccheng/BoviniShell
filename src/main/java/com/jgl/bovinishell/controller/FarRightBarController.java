package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.keymanager.KeyManagerDialog;
import com.jgl.bovinishell.ui.icon.SvgIconData;
import com.jgl.bovinishell.utils.SvgUtils;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleButton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.jgl.bovinishell.utils.TooltipUtils;
import javafx.geometry.Pos;

/**
 * 最右侧工具栏控制器，负责处理快捷系统信息面板按钮等的事件交互。
 */
public class FarRightBarController {
    private static final Logger log = LoggerFactory.getLogger(FarRightBarController.class);
    
    @FXML private ToggleButton keyManagerBtn;
    @FXML private ToggleButton noticeBtn;
    @FXML private ToggleButton systemInfoBtn;

    private SvgIconData noticeIconData;

    /**
     * 初始化控制器。
     * @param mainController 绑定的主界面控制器
     */
    public void init(MainController mainController) {
        EventBusManager.subscribe(NewNotificationEvent.class, this::onNewNotification);
        if (keyManagerBtn != null) {
            SvgIconData keyIconData = SvgUtils.parseSvg("/icon/key.svg");
            Node keyIcon = SvgUtils.createSvgIconNode(keyIconData, "#FFFFFF", com.jgl.bovinishell.config.AppConfigManager.loadConfig().getSvgSize());
            keyManagerBtn.setGraphic(keyIcon);
            keyManagerBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            keyManagerBtn.setMaxWidth(Double.MAX_VALUE);
            keyManagerBtn.setToggleGroup(mainController.getSidebarToggleGroup());
            TooltipUtils.setupSidebarTooltip(keyManagerBtn, keyManagerBtn.getTooltip(), Pos.CENTER_LEFT);
        }

        if (noticeBtn != null) {
            noticeIconData = SvgUtils.parseSvg("/icon/notice-active.svg");
            Node noticeIcon = SvgUtils.createSvgIconNode(noticeIconData, "#FFFFFF", com.jgl.bovinishell.config.AppConfigManager.loadConfig().getSvgSize());
            
            noticeBtn.setGraphic(noticeIcon);
            noticeBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            noticeBtn.setMaxWidth(Double.MAX_VALUE);
            noticeBtn.setToggleGroup(mainController.getSidebarToggleGroup());
            TooltipUtils.setupSidebarTooltip(noticeBtn, noticeBtn.getTooltip(), Pos.CENTER_LEFT);
            
            noticeBtn.selectedProperty().addListener((obs, oldVal, newVal) -> {
                if (newVal) {
                    Node readIcon = SvgUtils.createSvgIconNode(noticeIconData, "#FFFFFF", com.jgl.bovinishell.config.AppConfigManager.loadConfig().getSvgSize());
                    noticeBtn.setGraphic(readIcon);
                }
            });
        }
        
        if (systemInfoBtn != null) {
            SvgIconData sysIconData = SvgUtils.parseSvg("/icon/boxicons--computer.svg");
            Node sysIcon = SvgUtils.createSvgIconNode(sysIconData, "#FFFFFF", com.jgl.bovinishell.config.AppConfigManager.loadConfig().getSvgSize());
            systemInfoBtn.setGraphic(sysIcon);
            systemInfoBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            systemInfoBtn.setMaxWidth(Double.MAX_VALUE);
            systemInfoBtn.setToggleGroup(mainController.getSidebarToggleGroup());
            TooltipUtils.setupSidebarTooltip(systemInfoBtn, systemInfoBtn.getTooltip(), Pos.CENTER_LEFT);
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
    
    public void onNewNotification(NewNotificationEvent event) {
        if (noticeBtn != null && !noticeBtn.isSelected()) {
            int unread = com.jgl.bovinishell.config.NotificationManager.getNotifications().size();
            if (unread > 0) {
                Node unreadIcon = SvgUtils.createSvgIconNode(noticeIconData, com.jgl.bovinishell.config.AppConstants.COLOR_DANGER, com.jgl.bovinishell.config.AppConfigManager.loadConfig().getSvgSize());
                noticeBtn.setGraphic(unreadIcon);
                noticeBtn.setText(String.valueOf(unread));
            }
        }
    }
}
