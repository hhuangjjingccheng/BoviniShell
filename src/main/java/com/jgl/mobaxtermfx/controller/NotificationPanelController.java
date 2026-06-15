package com.jgl.mobaxtermfx.controller;

import com.jgl.mobaxtermfx.model.NotificationItem;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * 通知中心面板的控制器，负责动态构建和展示后台发送过来的事件通知。
 */
public class NotificationPanelController {

    @FXML
    /**
     * 表示 notificationList 的字段。
     */
    private VBox notificationList;

    /**
     * 执行 init 相关的操作逻辑。*/
    public void init() {
        // 如果需要可在此初始化
    }

    @FXML
    /**
     * 执行 clearAll 相关的操作逻辑。*/
    protected void clearAll() {
        notificationList.getChildren().clear();
    }

    /**
     * 执行 addNotification 相关的操作逻辑。*/
    public void addNotification(NotificationItem item) {
        VBox itemContainer = new VBox();
        itemContainer.getStyleClass().add("notification-item");
        
        HBox topHBox = new HBox(8);
        topHBox.getStyleClass().add("notification-item-top");
        
        // 图标
        Region icon = new Region();
        icon.setMinSize(16, 16);
        icon.setPrefSize(16, 16);
        icon.setMaxSize(16, 16);
        
        if (item.getType() == NotificationItem.NotificationType.ERROR) {
            icon.getStyleClass().add("notification-icon-error");
        } else if (item.getType() == NotificationItem.NotificationType.WARNING) {
            icon.getStyleClass().add("notification-icon-warning");
        } else { // 信息
            icon.getStyleClass().add("notification-icon-info");
        }
        
        // 标题
        Label titleLabel = new Label(item.getTitle());
        titleLabel.setWrapText(true);
        titleLabel.getStyleClass().add("notification-item-title");
        
        // 占位符
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        
        // 时间
        Label timeLabel = new Label(item.getTime());
        timeLabel.getStyleClass().add("notification-item-time");
        timeLabel.setMinWidth(Region.USE_PREF_SIZE);
        
        topHBox.getChildren().addAll(icon, titleLabel, spacer, timeLabel);
        itemContainer.getChildren().add(topHBox);
        
        // 副标题和操作文本容器（与标题对齐，这意味着左侧有 24px 的内边距）
        VBox contentBox = new VBox(4);
        contentBox.getStyleClass().add("notification-content-box");
        
        if (item.getSubtitle() != null && !item.getSubtitle().isEmpty()) {
            Label subtitleLabel = new Label(item.getSubtitle());
            subtitleLabel.setWrapText(true);
            subtitleLabel.getStyleClass().add("notification-item-subtitle");
            contentBox.getChildren().add(subtitleLabel);
        }
        
        if (item.getActionText() != null && !item.getActionText().isEmpty() && item.getAction() != null) {
            Label actionLabel = new Label(item.getActionText());
            actionLabel.getStyleClass().add("notification-item-action");
            actionLabel.setOnMouseClicked(e -> item.getAction().run());
            contentBox.getChildren().add(actionLabel);
        }
        
        if (!contentBox.getChildren().isEmpty()) {
            itemContainer.getChildren().add(contentBox);
        }
        
        notificationList.getChildren().add(0, itemContainer); // 添加到顶部
    }
}
