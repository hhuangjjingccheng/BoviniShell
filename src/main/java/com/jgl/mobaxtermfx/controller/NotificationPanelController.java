package com.jgl.mobaxtermfx.controller;

import com.jgl.mobaxtermfx.model.NotificationItem;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

public class NotificationPanelController {

    @FXML
    private VBox notificationList;

    public void init() {
        // 如果需要可在此初始化
    }

    @FXML
    protected void clearAll() {
        notificationList.getChildren().clear();
    }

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
            icon.setStyle("-fx-background-color: #e53935; -fx-shape: 'M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm1 15h-2v-2h2v2zm0-4h-2V7h2v6z';");
        } else if (item.getType() == NotificationItem.NotificationType.WARNING) {
            icon.setStyle("-fx-background-color: #ffb300; -fx-shape: 'M1 21h22L12 2 1 21zm12-3h-2v-2h2v2zm0-4h-2v-4h2v4z';");
        } else { // 信息
            icon.setStyle("-fx-background-color: #1e88e5; -fx-shape: 'M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm1 15h-2v-6h2v6zm0-8h-2V7h2v2z';");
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
        contentBox.setStyle("-fx-padding: 0 0 0 24;");
        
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
