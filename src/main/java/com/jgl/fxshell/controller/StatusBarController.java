package com.jgl.fxshell.controller;

import com.google.common.eventbus.Subscribe;
import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.SftpPathChangeEvent;
import com.jgl.fxshell.ssh.SftpBrowserWidget;
import com.jgl.fxshell.utils.SvgUtils;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;

public class StatusBarController {

    @FXML private ScrollPane breadcrumbScroll;
    @FXML private HBox breadcrumbBox;

    @FXML
    public void initialize() {
        EventBusManager.register(this);
        // Add scroll listener for trackpad horizontal scrolling
        breadcrumbScroll.setOnScroll(event -> {
            if (event.getDeltaX() != 0) {
                breadcrumbScroll.setHvalue(breadcrumbScroll.getHvalue() - event.getDeltaX() * 0.01);
            } else if (event.getDeltaY() != 0) {
                breadcrumbScroll.setHvalue(breadcrumbScroll.getHvalue() - event.getDeltaY() * 0.01);
            }
        });
    }

    @Subscribe
    public void onSftpPathChange(SftpPathChangeEvent event) {
        Platform.runLater(() -> {
            updateBreadcrumbs(event.getPath(), event.getWidget());
        });
    }

    @Subscribe
    public void onClearStatusBar(com.jgl.fxshell.core.event.ClearStatusBarEvent event) {
        Platform.runLater(() -> {
            breadcrumbBox.getChildren().clear();
        });
    }

    private void updateBreadcrumbs(String path, SftpBrowserWidget widget) {
        breadcrumbBox.getChildren().clear();
        if (path == null || path.isEmpty()) return;

        String[] parts = path.split("/");
        StringBuilder currentBuildPath = new StringBuilder();

        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            if (part.isEmpty() && i != 0) continue; // skip empty parts except root

            String displayPart = part.isEmpty() ? "·" : part;
            if (part.isEmpty()) {
                currentBuildPath.append("/");
            } else {
                if (currentBuildPath.length() > 0 && !currentBuildPath.toString().endsWith("/")) {
                    currentBuildPath.append("/");
                }
                currentBuildPath.append(part);
            }

            final String targetPath = currentBuildPath.toString();
            Label partLabel = new Label(displayPart);
            partLabel.getStyleClass().add("breadcrumb-label");
            
            // If this is the root dot, reduce right spacing to half
            if (part.isEmpty() && i == 0) {
                partLabel.setStyle("-fx-padding: 0 0 0 4;");
                HBox.setMargin(partLabel, new javafx.geometry.Insets(0, -2, 0, 0));
            }
            
            // Click to navigate
            partLabel.setOnMouseClicked(e -> {
                widget.loadDirectory(targetPath);
            });
            
            breadcrumbBox.getChildren().add(partLabel);

            // Add separator (SVG arrow) except for the last element, and skip it for the root dot
            if (i < parts.length - 1 && !(i == 0 && part.isEmpty())) {
                Label separator = new Label();
                separator.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/arrow.svg"), "#999999", 8));
                separator.getStyleClass().add("breadcrumb-separator");
                breadcrumbBox.getChildren().add(separator);
            }
        }
        
        // Auto scroll to end
        Platform.runLater(() -> {
            breadcrumbScroll.setHvalue(1.0);
        });
    }
}
