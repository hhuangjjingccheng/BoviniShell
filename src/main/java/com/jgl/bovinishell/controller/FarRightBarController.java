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
    
    @FXML private ToggleButton aiChatBtn;
    @FXML private ToggleButton keyManagerBtn;
    @FXML private ToggleButton noticeBtn;
    @FXML private ToggleButton systemInfoBtn;

    private SvgIconData noticeIconData;
    private SvgIconData bellBadgeData;
    private String currentBadgeColor = "#FFFFFF";

    /**
     * 初始化控制器。
     * @param mainController 绑定的主界面控制器
     */
    public void init(MainController mainController) {
        EventBusManager.subscribe(NewNotificationEvent.class, this::onNewNotification);
        // Modena 对 ToggleButton 渲染四层背景：内联样式优先级最高，是彻底消除灯笼的唯一可靠方式
        final String TRANSPARENT_BTN_STYLE = "-fx-background-color: transparent; -fx-background-insets: 0; -fx-background-radius: 6; -fx-border-color: transparent; -fx-border-width: 0; -fx-border-radius: 6; -fx-border-insets: 0; -fx-padding: 0;";
        final String HOVER_BTN_STYLE = "-fx-background-color: -fx-bg-hover; -fx-background-insets: 0; -fx-background-radius: 6; -fx-border-color: transparent; -fx-border-width: 0; -fx-border-radius: 6; -fx-border-insets: 0; -fx-padding: 0;";
        final String PRESSED_BTN_STYLE = "-fx-background-color: -fx-bg-pressed; -fx-background-insets: 0; -fx-background-radius: 6; -fx-border-color: transparent; -fx-border-width: 0; -fx-border-radius: 6; -fx-border-insets: 0; -fx-padding: 0;";
        if (aiChatBtn != null) {
            com.jgl.bovinishell.ui.icon.SvgIconData aiIconData = SvgUtils.parseSvg("/icon/ai-chat.svg");
            Node aiIcon = SvgUtils.createSvgIconNode(aiIconData, "#FFFFFF", com.jgl.bovinishell.config.AppConfigManager.loadConfig().getSvgSize());
            aiChatBtn.setStyle(TRANSPARENT_BTN_STYLE);
            aiChatBtn.setGraphic(aiIcon);
            aiChatBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            aiChatBtn.setMinSize(30, 30);
            aiChatBtn.setPrefSize(30, 30);
            aiChatBtn.setMaxSize(30, 30);
            aiChatBtn.setToggleGroup(mainController.getSidebarToggleGroup());
            aiChatBtn.setOnMouseEntered(e -> aiChatBtn.setStyle(HOVER_BTN_STYLE));
            aiChatBtn.setOnMouseExited(e -> aiChatBtn.setStyle(aiChatBtn.isSelected() ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE));
            aiChatBtn.selectedProperty().addListener((obs, old, selected) -> {
                if (!aiChatBtn.isHover()) aiChatBtn.setStyle(selected ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE);
            });
            TooltipUtils.setupSidebarTooltip(aiChatBtn, aiChatBtn.getTooltip(), Pos.CENTER_LEFT);
        }
        if (keyManagerBtn != null) {
            SvgIconData keyIconData = SvgUtils.parseSvg("/icon/key.svg");
            Node keyIcon = SvgUtils.createSvgIconNode(keyIconData, "#FFFFFF", com.jgl.bovinishell.config.AppConfigManager.loadConfig().getSvgSize());
            keyManagerBtn.setStyle(TRANSPARENT_BTN_STYLE);
            keyManagerBtn.setGraphic(keyIcon);
            keyManagerBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            keyManagerBtn.setMinSize(30, 30);
            keyManagerBtn.setPrefSize(30, 30);
            keyManagerBtn.setMaxSize(30, 30);
            keyManagerBtn.setToggleGroup(mainController.getSidebarToggleGroup());
            keyManagerBtn.setOnMouseEntered(e -> keyManagerBtn.setStyle(HOVER_BTN_STYLE));
            keyManagerBtn.setOnMouseExited(e -> keyManagerBtn.setStyle(keyManagerBtn.isSelected() ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE));
            keyManagerBtn.selectedProperty().addListener((obs, old, selected) -> {
                if (!keyManagerBtn.isHover()) keyManagerBtn.setStyle(selected ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE);
            });
            TooltipUtils.setupSidebarTooltip(keyManagerBtn, keyManagerBtn.getTooltip(), Pos.CENTER_LEFT);
        }

        if (noticeBtn != null) {
            noticeIconData = SvgUtils.parseSvg("/icon/bell.svg");
            bellBadgeData = SvgUtils.parseSvg("/icon/bell-badge.svg");
            
            Node noticeBody = SvgUtils.createSvgIconNode(noticeIconData, "#FFFFFF", com.jgl.bovinishell.config.AppConfigManager.loadConfig().getSvgSize());
            Node noticeBadge = SvgUtils.createSvgIconNode(bellBadgeData, "#FFFFFF", com.jgl.bovinishell.config.AppConfigManager.loadConfig().getSvgSize());
            javafx.scene.layout.StackPane iconStack = new javafx.scene.layout.StackPane(noticeBody, noticeBadge);
            
            noticeBtn.setStyle(TRANSPARENT_BTN_STYLE);
            noticeBtn.setGraphic(iconStack);
            noticeBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            noticeBtn.setMinSize(30, 30);
            noticeBtn.setPrefSize(30, 30);
            noticeBtn.setMaxSize(30, 30);
            noticeBtn.setToggleGroup(mainController.getSidebarToggleGroup());
            noticeBtn.setOnMouseEntered(e -> noticeBtn.setStyle(HOVER_BTN_STYLE));
            noticeBtn.setOnMouseExited(e -> noticeBtn.setStyle(noticeBtn.isSelected() ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE));
            TooltipUtils.setupSidebarTooltip(noticeBtn, noticeBtn.getTooltip(), Pos.CENTER_LEFT);
            
            noticeBtn.selectedProperty().addListener((obs, oldVal, newVal) -> {
                if (!noticeBtn.isHover()) noticeBtn.setStyle(newVal ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE);
            });
        }
        
        if (systemInfoBtn != null) {
            SvgIconData sysIconData = SvgUtils.parseSvg("/icon/boxicons--computer.svg");
            Node sysIcon = SvgUtils.createSvgIconNode(sysIconData, "#FFFFFF", com.jgl.bovinishell.config.AppConfigManager.loadConfig().getSvgSize());
            systemInfoBtn.setStyle(TRANSPARENT_BTN_STYLE);
            systemInfoBtn.setGraphic(sysIcon);
            systemInfoBtn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            systemInfoBtn.setMinSize(30, 30);
            systemInfoBtn.setPrefSize(30, 30);
            systemInfoBtn.setMaxSize(30, 30);
            systemInfoBtn.setToggleGroup(mainController.getSidebarToggleGroup());
            systemInfoBtn.setOnMouseEntered(e -> systemInfoBtn.setStyle(HOVER_BTN_STYLE));
            systemInfoBtn.setOnMouseExited(e -> systemInfoBtn.setStyle(systemInfoBtn.isSelected() ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE));
            systemInfoBtn.selectedProperty().addListener((obs, old, selected) -> {
                if (!systemInfoBtn.isHover()) systemInfoBtn.setStyle(selected ? PRESSED_BTN_STYLE : TRANSPARENT_BTN_STYLE);
            });
            TooltipUtils.setupSidebarTooltip(systemInfoBtn, systemInfoBtn.getTooltip(), Pos.CENTER_LEFT);
        }
    }

    @FXML
    protected void openAiChat() {
        if (MainController.getInstance() != null) {
            MainController.getInstance().toggleAiChatSidebar();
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
        if (noticeBtn != null) {
            if (event.getItem().getType() == com.jgl.bovinishell.model.NotificationItem.NotificationType.ERROR) {
                currentBadgeColor = "#FF0000"; // 纯红
            } else {
                currentBadgeColor = "#00FF00"; // 纯绿
            }
            Node unreadBody = SvgUtils.createSvgIconNode(noticeIconData, "#FFFFFF", com.jgl.bovinishell.config.AppConfigManager.loadConfig().getSvgSize());
            Node unreadBadge = SvgUtils.createSvgIconNode(bellBadgeData, currentBadgeColor, com.jgl.bovinishell.config.AppConfigManager.loadConfig().getSvgSize());
            noticeBtn.setGraphic(new javafx.scene.layout.StackPane(unreadBody, unreadBadge));
            noticeBtn.setText(""); // 避免隐藏文本占用布局空间导致图标偏移
        }
    }
}
