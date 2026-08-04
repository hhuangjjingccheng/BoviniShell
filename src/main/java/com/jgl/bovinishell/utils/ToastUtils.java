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

public class ToastUtils {
    public static void showToast(Node ownerNode, String message, boolean isSuccess) {
        showToast(ownerNode, message, isSuccess, 0.35);
    }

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
                // Checkmark icon
                icon.setContent("M9 16.2L4.8 12l-1.4 1.4L9 19 21 7l-1.4-1.4L9 16.2z");
                icon.setFill(Color.web(com.jgl.bovinishell.config.AppConstants.COLOR_SUCCESS)); // Green
            } else {
                // Error icon
                icon.setContent("M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12 19 6.41z");
                icon.setFill(Color.web(com.jgl.bovinishell.config.AppConstants.COLOR_ERROR)); // Red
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
