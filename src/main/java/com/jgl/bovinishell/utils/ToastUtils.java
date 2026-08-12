package com.jgl.bovinishell.utils;

import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.stage.Popup;
import javafx.util.Duration;
import com.jgl.bovinishell.config.AppConstants;

/**
 * 提示框工具类，用于在界面上显示短暂的通知信息。
 */
public class ToastUtils {
    /**
     * 显示一个默认位置的提示框。
     * 
     * @param ownerNode 提示框所属的节点
     * @param message 提示信息内容
     * @param isSuccess 是否为成功提示（决定图标和颜色）
     */
    public static void showToast(Node ownerNode, String message, boolean isSuccess) {
        showToast(ownerNode, message, isSuccess, 0.35);
    }

    /**
     * 显示一个自定义垂直位置比例的提示框。
     * 
     * @param ownerNode 提示框所属的节点
     * @param message 提示信息内容
     * @param isSuccess 是否为成功提示（决定图标和颜色）
     * @param yRatio 提示框在所属节点上的垂直位置比例（如 0.35 表示在偏上位置）
     */
    public static void showToast(Node ownerNode, String message, boolean isSuccess, double yRatio) {
        Platform.runLater(() -> {
            if (ownerNode == null || ownerNode.getScene() == null || ownerNode.getScene().getWindow() == null) {
                return;
            }
            
            Popup popup = new Popup();
            popup.setAutoFix(true);
            popup.setHideOnEscape(true);
            
            HBox contentBox = new HBox(8);
            contentBox.getStyleClass().add("toast-container");
            
            SVGPath icon = new SVGPath();
            if (isSuccess) {
                // 勾号图标
                icon.setContent("M9 16.2L4.8 12l-1.4 1.4L9 19 21 7l-1.4-1.4L9 16.2z");
                icon.setFill(Color.web(AppConstants.COLOR_SUCCESS)); // 绿色
            } else {
                // 错误图标
                icon.setContent("M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12 19 6.41z");
                icon.setFill(Color.web(AppConstants.COLOR_ERROR)); // 红色
            }
            
            Label label = new Label(message);
            label.getStyleClass().add("toast-label");
            
            contentBox.getChildren().addAll(icon, label);
            popup.getContent().add(contentBox);
            
            popup.setOnShown(e -> {
                Bounds bounds = ownerNode.localToScreen(ownerNode.getBoundsInLocal());
                if (bounds != null) {
                    popup.setX(bounds.getMinX() + bounds.getWidth() / 2 - popup.getWidth() / 2);
                    popup.setY(bounds.getMinY() + bounds.getHeight() * yRatio - popup.getHeight() / 2);
                }
            });
            
            popup.show(ownerNode.getScene().getWindow());
            
            Timeline timeline = new Timeline(
                new KeyFrame(Duration.millis(1500), new KeyValue(popup.opacityProperty(), 1.0)),
                new KeyFrame(Duration.millis(2000), new KeyValue(popup.opacityProperty(), 0.0))
            );
            timeline.setOnFinished(e -> popup.hide());
            timeline.play();
        });
    }
}
