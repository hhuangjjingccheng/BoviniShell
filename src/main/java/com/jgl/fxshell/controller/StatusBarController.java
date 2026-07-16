package com.jgl.fxshell.controller;

import com.google.common.eventbus.Subscribe;
import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.SftpPathChangeEvent;
import com.jgl.fxshell.ssh.SftpBrowserWidget;
import com.jgl.fxshell.utils.SvgUtils;
import com.jgl.fxshell.core.progress.ProgressManager;
import com.jgl.fxshell.core.progress.ProgressTask;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.collections.ListChangeListener;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Popup;

public class StatusBarController {

    @FXML private ScrollPane breadcrumbScroll;
    @FXML private HBox breadcrumbBox;
    @FXML private HBox progressContainer;
    @FXML private Label progressTitleLabel;
    @FXML private ProgressBar mainProgressBar;
    
    private Popup progressPopup;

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
        
        setupProgressUI();
    }

    private void setupProgressUI() {
        ProgressManager progressManager = ProgressManager.getInstance();
        
        // Show/hide progress container based on active tasks
        progressContainer.visibleProperty().bind(Bindings.isNotEmpty(progressManager.getActiveTasks()));
        progressContainer.managedProperty().bind(progressContainer.visibleProperty());
        
        // Update main progress bar when tasks change
        progressManager.getActiveTasks().addListener((ListChangeListener<ProgressTask>) c -> {
            if (!progressManager.getActiveTasks().isEmpty()) {
                ProgressTask activeTask = progressManager.getActiveTasks().get(0);
                progressTitleLabel.textProperty().bind(activeTask.titleProperty());
                mainProgressBar.progressProperty().bind(activeTask.progressProperty());
            } else {
                progressTitleLabel.textProperty().unbind();
                mainProgressBar.progressProperty().unbind();
            }
        });
        
        progressContainer.setOnMouseClicked(e -> showProgressPopup());
    }

    private void showProgressPopup() {
        if (progressPopup == null) {
            progressPopup = new Popup();
            progressPopup.setAutoHide(true);
            
            VBox content = new VBox(10);
            content.setStyle("-fx-background-color: #2b2d30; -fx-padding: 10; -fx-border-color: #3b3d40; -fx-border-radius: 4; -fx-background-radius: 4;");
            content.setPrefWidth(300);
            content.setMaxHeight(300);
            
            ScrollPane scrollPane = new ScrollPane(content);
            scrollPane.setFitToWidth(true);
            scrollPane.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
            
            ProgressManager.getInstance().getActiveTasks().addListener((ListChangeListener<ProgressTask>) c -> updatePopupContent(content));
            
            updatePopupContent(content);
            
            progressPopup.getContent().add(scrollPane);
        }
        
        if (!progressPopup.isShowing()) {
            javafx.geometry.Point2D point = progressContainer.localToScreen(0, 0);
            progressPopup.show(progressContainer.getScene().getWindow(), point.getX() - 200, point.getY() - 100);
            updatePopupContent((VBox) ((ScrollPane) progressPopup.getContent().get(0)).getContent());
        } else {
            progressPopup.hide();
        }
    }

    private void updatePopupContent(VBox content) {
        Platform.runLater(() -> {
            content.getChildren().clear();
            if (ProgressManager.getInstance().getActiveTasks().isEmpty()) {
                Label emptyLabel = new Label("No active tasks");
                emptyLabel.setStyle("-fx-text-fill: #999999;");
                content.getChildren().add(emptyLabel);
                return;
            }
            
            for (ProgressTask task : ProgressManager.getInstance().getActiveTasks()) {
                HBox taskBox = new HBox(8);
                taskBox.setAlignment(Pos.CENTER_LEFT);
                
                VBox infoBox = new VBox(4);
                Label titleLabel = new Label();
                titleLabel.textProperty().bind(task.titleProperty());
                titleLabel.setStyle("-fx-text-fill: #dddddd;");
                
                ProgressBar pb = new ProgressBar();
                pb.progressProperty().bind(task.progressProperty());
                pb.setPrefWidth(240);
                pb.getStyleClass().add("status-progress-bar");
                
                infoBox.getChildren().addAll(titleLabel, pb);
                
                Label statusLabel = new Label();
                statusLabel.setStyle("-fx-text-fill: #999999; -fx-font-size: 10px;");
                statusLabel.textProperty().bind(Bindings.createStringBinding(() -> {
                    return task.getStatus().name();
                }, task.statusProperty()));
                
                Label cancelBtn = new Label();
                Node cancelIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/close-rounded.svg"), "#999999", 12.0);
                cancelBtn.setGraphic(cancelIcon);
                cancelBtn.setCursor(javafx.scene.Cursor.HAND);
                cancelBtn.setOnMouseClicked(e -> task.cancel());
                cancelBtn.visibleProperty().bind(Bindings.createBooleanBinding(() -> task.getStatus() == ProgressTask.TaskStatus.RUNNING, task.statusProperty()));
                
                taskBox.getChildren().addAll(infoBox, cancelBtn);
                content.getChildren().add(taskBox);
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
