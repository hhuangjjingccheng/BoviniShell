package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.model.NotificationItem;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import com.jgl.bovinishell.config.NotificationManager;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import java.util.List;
import javafx.scene.control.TextField;
import javafx.scene.control.TextArea;
import javafx.scene.text.Text;
import javafx.scene.text.Font;

/**
 * 通知中心面板的控制器，负责动态构建和展示后台发送过来的事件通知。
 */
public class NotificationPanelController {

    /**
     * 通知列表的垂直布局容器，用于容纳各条通知卡片。
     */
    @FXML
    private VBox notificationList;

    /**
     * 初始化通知面板。
     * 订阅新通知事件并加载历史通知记录。
     */
    public void init() {
        EventBusManager.subscribe(NewNotificationEvent.class, this::onNewNotification);
        List<NotificationItem> history = NotificationManager.getNotifications();
        // 倒序添加，因为 addNotification 是插在最顶部，这样保证最新的一直在最顶部
        for (int i = history.size() - 1; i >= 0; i--) {
            addNotification(history.get(i));
        }
    }

    /**
     * 接收到新通知事件时的回调处理方法。
     * @param event 新通知事件对象
     */
    public void onNewNotification(NewNotificationEvent event) {
        addNotification(event.getItem());
    }

    /**
     * 清空当前所有通知记录。
     * 该方法由 FXML 绑定的按钮触发。
     */
    @FXML
    protected void clearAll() {
        notificationList.getChildren().clear();
        NotificationManager.clearAll();
    }

    /**
     * 动态构建并在界面上添加一条新通知卡片。
     * @param item 通知数据模型
     */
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
        
        // 标题 (允许选中复制)
        TextField titleLabel = new TextField(item.getTitle());
        titleLabel.setEditable(false);
        titleLabel.getStyleClass().addAll("notification-selectable-textfield", "notification-item-title");
        titleLabel.setStyle("-fx-background-color: transparent !important; -fx-background-insets: 0 !important; -fx-background-radius: 0 !important; -fx-border-width: 0 !important; -fx-border-color: transparent !important; -fx-border-style: none !important; -fx-padding: 0 !important; -fx-box-border: transparent !important;");
        HBox.setHgrow(titleLabel, Priority.ALWAYS);
        
        // 占位符
        Region spacer = new Region();
        
        // 时间 (允许选中复制)
        TextField timeLabel = new TextField(item.getTime());
        timeLabel.setEditable(false);
        timeLabel.getStyleClass().addAll("notification-selectable-textfield", "notification-item-time");
        timeLabel.setStyle("-fx-background-color: transparent !important; -fx-background-insets: 0 !important; -fx-background-radius: 0 !important; -fx-border-width: 0 !important; -fx-border-color: transparent !important; -fx-border-style: none !important; -fx-padding: 0 !important; -fx-box-border: transparent !important;");
        timeLabel.setMinWidth(Region.USE_PREF_SIZE);
        timeLabel.setPrefWidth(60);
        
        topHBox.getChildren().addAll(icon, titleLabel, spacer, timeLabel);
        itemContainer.getChildren().add(topHBox);
        
        // 副标题和操作文本容器（与标题对齐，这意味着左侧有 24px 的内边距）
        VBox contentBox = new VBox(4);
        contentBox.getStyleClass().add("notification-content-box");
        
        if (item.getSubtitle() != null && !item.getSubtitle().isEmpty()) {
            TextArea subtitleArea = new TextArea(item.getSubtitle());
            subtitleArea.setEditable(false);
            subtitleArea.setWrapText(true);
            subtitleArea.getStyleClass().addAll("notification-selectable-textarea", "notification-item-subtitle");
            subtitleArea.setStyle("-fx-background-color: transparent !important; -fx-background-insets: 0 !important; -fx-background-radius: 0 !important; -fx-border-width: 0 !important; -fx-border-color: transparent !important; -fx-border-style: none !important; -fx-padding: 0 !important; -fx-box-border: transparent !important;");
            
            subtitleArea.widthProperty().addListener((obs, oldW, newW) -> {
                if (newW.doubleValue() > 0) {
                    Text helper = new Text(item.getSubtitle());
                    helper.setFont(subtitleArea.getFont() != null ? subtitleArea.getFont() : Font.font(12));
                    helper.setWrappingWidth(newW.doubleValue());
                    double h = Math.max(18.0, helper.getLayoutBounds().getHeight() + 6.0);
                    subtitleArea.setPrefHeight(h);
                    subtitleArea.setMinHeight(h);
                    subtitleArea.setMaxHeight(h);
                }
            });
            contentBox.getChildren().add(subtitleArea);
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
