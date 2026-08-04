package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.SftpPathChangeEvent;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.utils.SvgUtils;
import com.jgl.bovinishell.core.progress.ProgressManager;
import com.jgl.bovinishell.core.progress.ProgressTask;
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
        EventBusManager.subscribe(SftpPathChangeEvent.class, this::onSftpPathChange);
        EventBusManager.subscribe(com.jgl.bovinishell.core.event.ClearStatusBarEvent.class, this::onClearStatusBar);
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

    private long popupLastHideTime = 0;

    private void setupProgressUI() {
        ProgressManager progressManager = ProgressManager.getInstance();
        
        // Show/hide progress container based on active tasks
        progressContainer.visibleProperty().bind(Bindings.isNotEmpty(progressManager.getActiveTasks()));
        progressContainer.managedProperty().bind(progressContainer.visibleProperty());
        
        progressManager.getActiveTasks().addListener((ListChangeListener<ProgressTask>) c -> {
            while (c.next()) {
                if (c.wasAdded()) {
                    for (ProgressTask pt : c.getAddedSubList()) {
                        attachTaskListeners(pt);
                    }
                }
            }
            updateOverallProgress();
        });

        for (ProgressTask pt : progressManager.getActiveTasks()) {
            attachTaskListeners(pt);
        }
        
        progressContainer.setOnMouseClicked(e -> toggleProgressPopup());
        updateOverallProgress();
    }

    private void toggleProgressPopup() {
        if (System.currentTimeMillis() - popupLastHideTime < 250) {
            return;
        }
        if (progressPopup != null && progressPopup.isShowing()) {
            progressPopup.hide();
        } else {
            showProgressPopup();
        }
    }

    private void attachTaskListeners(ProgressTask task) {
        task.progressProperty().addListener((obs, oldV, newV) -> updateOverallProgress());
        task.statusProperty().addListener((obs, oldV, newV) -> updateOverallProgress());
        task.currentBytesProperty().addListener((obs, oldV, newV) -> updateOverallProgress());
        task.totalBytesProperty().addListener((obs, oldV, newV) -> updateOverallProgress());
        
        task.getSubTasks().addListener((ListChangeListener<ProgressTask>) c -> {
            while (c.next()) {
                if (c.wasAdded()) {
                    for (ProgressTask sub : c.getAddedSubList()) {
                        sub.progressProperty().addListener((obs, oldV, newV) -> updateOverallProgress());
                        sub.statusProperty().addListener((obs, oldV, newV) -> updateOverallProgress());
                        sub.currentBytesProperty().addListener((obs, oldV, newV) -> updateOverallProgress());
                        sub.totalBytesProperty().addListener((obs, oldV, newV) -> updateOverallProgress());
                    }
                }
            }
            updateOverallProgress();
        });
        for (ProgressTask sub : task.getSubTasks()) {
            sub.progressProperty().addListener((obs, oldV, newV) -> updateOverallProgress());
            sub.statusProperty().addListener((obs, oldV, newV) -> updateOverallProgress());
            sub.currentBytesProperty().addListener((obs, oldV, newV) -> updateOverallProgress());
            sub.totalBytesProperty().addListener((obs, oldV, newV) -> updateOverallProgress());
        }
    }

    private void updateOverallProgress() {
        Platform.runLater(() -> {
            ProgressManager progressManager = ProgressManager.getInstance();
            if (progressManager.getActiveTasks().isEmpty()) {
                mainProgressBar.setProgress(0.0);
                progressTitleLabel.setText("");
                return;
            }

            long sumCurrent = 0;
            long sumTotal = 0;
            int totalSubTasks = 0;
            int completedSubTasks = 0;
            int runningSubTasks = 0;

            for (ProgressTask task : progressManager.getActiveTasks()) {
                if (task.getSubTasks().isEmpty()) {
                    totalSubTasks++;
                    if (task.getStatus() == ProgressTask.TaskStatus.DONE) {
                        completedSubTasks++;
                    } else if (task.getStatus() == ProgressTask.TaskStatus.RUNNING) {
                        runningSubTasks++;
                    }
                    sumCurrent += Math.max(0, task.getCurrentBytes());
                    sumTotal += Math.max(0, task.getTotalBytes());
                } else {
                    for (ProgressTask sub : task.getSubTasks()) {
                        totalSubTasks++;
                        if (sub.getStatus() == ProgressTask.TaskStatus.DONE) {
                            completedSubTasks++;
                        } else if (sub.getStatus() == ProgressTask.TaskStatus.RUNNING) {
                            runningSubTasks++;
                        }
                        sumCurrent += Math.max(0, sub.getCurrentBytes());
                        sumTotal += Math.max(0, sub.getTotalBytes());
                    }
                }
            }

            if (sumTotal > 0) {
                double overall = (double) sumCurrent / sumTotal;
                mainProgressBar.setProgress(Math.min(1.0, Math.max(0.0, overall)));
            } else {
                mainProgressBar.setProgress(-1.0);
            }

            if (runningSubTasks > 0) {
                if (totalSubTasks > 1) {
                    progressTitleLabel.setText(String.format("传输中 (%d/%d)", completedSubTasks, totalSubTasks));
                } else {
                    ProgressTask firstTask = progressManager.getActiveTasks().get(0);
                    progressTitleLabel.setText(firstTask.getTitle());
                }
            } else {
                progressTitleLabel.setText("传输完成");
            }
        });
    }

    private void showProgressPopup() {
        if (progressPopup == null) {
            progressPopup = new Popup();
            progressPopup.setAutoHide(true);
            progressPopup.setOnHiding(e -> {
                popupLastHideTime = System.currentTimeMillis();
            });
            
            VBox popupRoot = new VBox(5);
            popupRoot.getStyleClass().add("progress-popup-root");
            popupRoot.setPrefWidth(340);
            popupRoot.setMaxHeight(320);

            HBox headerBox = new HBox();
            headerBox.setAlignment(Pos.CENTER_LEFT);
            Label closeBtn = new Label();
            Node closeIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/close-rounded.svg"), AppConstants.COLOR_ICON_NORMAL, 12.0);
            closeBtn.setGraphic(closeIcon);
            closeBtn.getStyleClass().add("custom-tab-close-btn");
            closeBtn.setCursor(javafx.scene.Cursor.HAND);
            closeBtn.setOnMouseClicked(e -> progressPopup.hide());
            headerBox.getChildren().add(closeBtn);
            
            VBox content = new VBox(10);
            ScrollPane scrollPane = new ScrollPane(content);
            scrollPane.setFitToWidth(true);
            scrollPane.getStyleClass().add("progress-popup-scroll");
            
            javafx.scene.layout.VBox.setVgrow(scrollPane, javafx.scene.layout.Priority.ALWAYS);
            popupRoot.getChildren().addAll(headerBox, scrollPane);
            
            ProgressManager.getInstance().getActiveTasks().addListener((ListChangeListener<ProgressTask>) c -> {
                while (c.next()) {
                    if (c.wasAdded()) {
                        for (ProgressTask pt : c.getAddedSubList()) {
                            pt.getSubTasks().addListener((ListChangeListener<ProgressTask>) subC -> updatePopupContent(content));
                        }
                    }
                }
                updatePopupContent(content);
            });
            
            for (ProgressTask pt : ProgressManager.getInstance().getActiveTasks()) {
                pt.getSubTasks().addListener((ListChangeListener<ProgressTask>) subC -> updatePopupContent(content));
            }
            
            updatePopupContent(content);
            progressPopup.getContent().add(popupRoot);
        }
        
        if (!progressPopup.isShowing()) {
            VBox popupRoot = (VBox) progressPopup.getContent().get(0);
            ScrollPane scrollPane = (ScrollPane) popupRoot.getChildren().get(1);
            updatePopupContent((VBox) scrollPane.getContent());

            javafx.scene.Node root = progressContainer.getParent();
            if (root != null && root.getScene() != null) {
                javafx.geometry.Bounds rootBounds = root.localToScreen(root.getBoundsInLocal());
                double popupWidth = 340;
                double calcHeight = popupRoot.prefHeight(popupWidth);
                double popupHeight = Math.min(320, Math.max(80, calcHeight));
                double popupX = rootBounds.getMaxX() - popupWidth - 10;
                double popupY = rootBounds.getMinY() - popupHeight - 6;
                progressPopup.show(progressContainer.getScene().getWindow(), popupX, popupY);
            }
        } else {
            progressPopup.hide();
        }
    }

    private void updatePopupPosition() {
        if (progressPopup != null && progressPopup.isShowing() && progressContainer != null) {
            javafx.scene.Node root = progressContainer.getParent();
            if (root != null && root.getScene() != null) {
                javafx.geometry.Bounds rootBounds = root.localToScreen(root.getBoundsInLocal());
                if (rootBounds != null) {
                    VBox popupRoot = (VBox) progressPopup.getContent().get(0);
                    double popupWidth = 340;
                    double calcHeight = popupRoot.prefHeight(popupWidth);
                    double popupHeight = Math.min(320, Math.max(80, calcHeight));
                    double popupX = rootBounds.getMaxX() - popupWidth - 10;
                    double popupY = rootBounds.getMinY() - popupHeight - 6;
                    progressPopup.setX(popupX);
                    progressPopup.setY(popupY);
                }
            }
        }
    }

    private void updatePopupContent(VBox content) {
        Platform.runLater(() -> {
            content.getChildren().clear();
            if (ProgressManager.getInstance().getActiveTasks().isEmpty()) {
                if (progressPopup != null && progressPopup.isShowing()) {
                    progressPopup.hide();
                }
                Label emptyLabel = new Label("No active tasks");
                emptyLabel.getStyleClass().add("progress-popup-empty-label");
                content.getChildren().add(emptyLabel);
                updatePopupPosition();
                return;
            }
            
            for (ProgressTask task : ProgressManager.getInstance().getActiveTasks()) {
                if (task.getSubTasks().isEmpty()) {
                    content.getChildren().add(createTaskBox(task));
                } else {
                    for (ProgressTask subTask : task.getSubTasks()) {
                        content.getChildren().add(createTaskBox(subTask));
                    }
                }
            }
            updatePopupPosition();
        });
    }

    private Node createTaskBox(ProgressTask task) {
        VBox itemBox = new VBox(4);
        itemBox.getStyleClass().add("progress-task-item");
        
        // Row 1: Title & Cancel Button
        HBox topRow = new HBox(8);
        topRow.setAlignment(Pos.CENTER_LEFT);
        
        Label titleLabel = new Label();
        titleLabel.textProperty().bind(task.titleProperty());
        titleLabel.getStyleClass().add("progress-task-title");
        titleLabel.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(titleLabel, javafx.scene.layout.Priority.ALWAYS);
        
        Label cancelBtn = new Label();
        Node cancelIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/close-rounded.svg"), com.jgl.bovinishell.config.AppConstants.COLOR_MUTED, 12.0);
        cancelBtn.setGraphic(cancelIcon);
        cancelBtn.setCursor(javafx.scene.Cursor.HAND);
        cancelBtn.setOnMouseClicked(e -> {
            task.cancel();
            if (task.getParentTask() != null) {
                task.getParentTask().cancel();
            }
        });
        cancelBtn.visibleProperty().bind(Bindings.createBooleanBinding(() -> task.getStatus() == ProgressTask.TaskStatus.RUNNING, task.statusProperty()));
        
        topRow.getChildren().addAll(titleLabel, cancelBtn);
        
        // Row 2: Progress Bar with Centered Percentage Text Inside
        javafx.scene.layout.StackPane progressStack = new javafx.scene.layout.StackPane();
        progressStack.setMaxWidth(Double.MAX_VALUE);
        
        ProgressBar pb = new ProgressBar();
        pb.progressProperty().bind(task.progressProperty());
        pb.setMaxWidth(Double.MAX_VALUE);
        pb.setPrefHeight(16);
        pb.getStyleClass().add("status-progress-bar");
        
        Label percentLabel = new Label();
        percentLabel.getStyleClass().add("progress-percent-label");
        percentLabel.textProperty().bind(Bindings.createStringBinding(() -> {
            double p = task.getProgress();
            if (p < 0) return "";
            int pct = (int) Math.round(p * 100);
            return pct + "%";
        }, task.progressProperty()));
        
        progressStack.getChildren().addAll(pb, percentLabel);
        javafx.scene.layout.StackPane.setAlignment(percentLabel, Pos.CENTER);
        
        itemBox.getChildren().addAll(topRow, progressStack);
        return itemBox;
    }

    public void onSftpPathChange(SftpPathChangeEvent event) {
        updateBreadcrumbs(event.getPath(), event.getWidget());
    }

    public void onClearStatusBar(com.jgl.bovinishell.core.event.ClearStatusBarEvent event) {
        breadcrumbBox.getChildren().clear();
    }

    private void updateBreadcrumbs(String path, SftpBrowserWidget widget) {
        breadcrumbBox.getChildren().clear();
        if (path == null || path.isEmpty()) return;

        String[] rawParts = path.split("/");
        java.util.List<String> validParts = new java.util.ArrayList<>();
        java.util.List<String> targetPaths = new java.util.ArrayList<>();
        StringBuilder currentPath = new StringBuilder();

        // 收集有效层级与完整目标路径
        for (int i = 0; i < rawParts.length; i++) {
            String part = rawParts[i];
            if (part.isEmpty()) {
                if (i == 0) { // 根目录 "/"
                    validParts.add("·");
                    targetPaths.add("/");
                    currentPath.append("/");
                }
            } else {
                if (currentPath.length() > 0 && !currentPath.toString().endsWith("/")) {
                    currentPath.append("/");
                }
                currentPath.append(part);
                validParts.add(part);
                targetPaths.add(currentPath.toString());
            }
        }

        int count = validParts.size();
        for (int i = 0; i < count; i++) {
            String display = validParts.get(i);
            String target = targetPaths.get(i);
            boolean isLast = (i == count - 1);
            boolean isRootDot = (i == 0 && "·".equals(display));

            Label label = new Label(display);
            label.getStyleClass().add("breadcrumb-label");

            if (isRootDot) {
                label.getStyleClass().add("breadcrumb-root-dot");
            }
            if (isLast) {
                label.getStyleClass().add("breadcrumb-active");
            }

            label.setOnMouseClicked(e -> {
                if (widget != null) {
                    widget.loadDirectory(target);
                }
            });

            breadcrumbBox.getChildren().add(label);

            // 每两个层级之间都添加优雅的分隔符号 ›（根路径 · 之后不添加分隔符）
            if (!isLast && !isRootDot) {
                Label separator = new Label("›");
                separator.getStyleClass().add("breadcrumb-separator");
                breadcrumbBox.getChildren().add(separator);
            }
        }

        // 自动滚动到最右端
        Platform.runLater(() -> {
            breadcrumbScroll.setHvalue(1.0);
        });
    }
}
