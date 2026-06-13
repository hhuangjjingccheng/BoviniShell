package com.jgl.mobaxtermfx.controller;

import javafx.fxml.FXML;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.application.Platform;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.ResourceBundle;

import com.jgl.mobaxtermfx.config.AppConstants;

/**
 * 文件夹标签栏控制器 (Folder Tab Bar)。
 * 控制位于主界面顶部的水平方向的文件夹切换 Tabs。
 * 标签少时均分填满整行，标签多时可左右滚动。
 */
public class FolderTabBarController {
    @FXML private ScrollPane tabScrollPane;
    @FXML private HBox tabContainer;
    
    private MainController mainController;
    private ToggleGroup toggleGroup;
    /** 保存当前所有处于激活状态（已打开会话）的文件夹 */
    private Set<String> activeFolders;
    
    /** 当前选中的文件夹，默认为 AppConstants.DEFAULT_FOLDER */
    private String currentFolder = AppConstants.DEFAULT_FOLDER;
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);
    
    // 基础样式：圆角悬浮胶囊效果
    private static final String baseStyle = 
        "-fx-background-radius: 8; -fx-border-radius: 8; -fx-border-width: 0; " +
        "-fx-background-insets: 0; -fx-padding: 5 18 5 18; " +
        "-fx-cursor: hand; -fx-font-size: 13px; -fx-alignment: center;";
    private static final String selectedStyle = 
        "-fx-background-color: #ffffff; -fx-text-fill: #000000; " +
        "-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.10), 4, 0, 0, 1);";
    private static final String unselectedStyle = 
        "-fx-background-color: transparent; -fx-text-fill: #666666;";

    /**
     * 初始化控制器。
     * @param mainController 主控制器实例
     */
    public void init(MainController mainController) {
        this.mainController = mainController;
        this.toggleGroup = new ToggleGroup();
        this.activeFolders = new LinkedHashSet<>();
        
        // 鼠标滚轮支持水平滚动
        tabScrollPane.setOnScroll(event -> {
            if (event.getDeltaY() != 0) {
                double delta = event.getDeltaY() * 3;
                double contentWidth = tabContainer.getBoundsInLocal().getWidth();
                double viewportWidth = tabScrollPane.getViewportBounds().getWidth();
                if (contentWidth > viewportWidth) {
                    double hvalue = tabScrollPane.getHvalue() - delta / (contentWidth - viewportWidth);
                    tabScrollPane.setHvalue(Math.max(0, Math.min(1, hvalue)));
                }
                event.consume();
            }
        });
        
        // 延迟执行初始 UI 渲染
        Platform.runLater(() -> {
            addActiveFolder(AppConstants.DEFAULT_FOLDER);
            setActiveFolder(AppConstants.DEFAULT_FOLDER);
        });
    }
    
    /**
     * 添加一个新的活动文件夹到标签栏中。
     * @param folderName 文件夹名称
     */
    public void addActiveFolder(String folderName) {
        if (!activeFolders.contains(folderName)) {
            activeFolders.add(folderName);
            rebuildTabs();
        }
    }
    
    /**
     * 从标签栏中移除某个文件夹（当其下的所有会话都被关闭时）。
     * @param folderName 文件夹名称
     */
    public void removeActiveFolder(String folderName) {
        if (activeFolders.contains(folderName)) {
            activeFolders.remove(folderName);
            rebuildTabs();
        }
    }
    
    /**
     * 强行选中指定的文件夹标签，并更新内部状态。
     * @param folderName 目标文件夹名称
     */
    public void setActiveFolder(String folderName) {
        this.currentFolder = folderName;
        addActiveFolder(folderName);
        
        for (javafx.scene.Node node : tabContainer.getChildren()) {
            if (node instanceof ToggleButton) {
                ToggleButton btn = (ToggleButton) node;
                if (folderName.equals(btn.getUserData())) {
                    btn.setSelected(true);
                    scrollToButton(btn);
                }
            }
        }
    }
    
    public Set<String> getActiveFolders() {
        return activeFolders;
    }
    
    /**
     * 兼容性别名方法，等同于 setActiveFolder。
     */
    public void updateTabs(String newCurrentFolder) {
        setActiveFolder(newCurrentFolder);
    }
    
    /**
     * 滚动到指定的按钮使其可见
     */
    private void scrollToButton(ToggleButton btn) {
        Platform.runLater(() -> {
            if (tabScrollPane.getViewportBounds() == null) return;
            double containerWidth = tabContainer.getBoundsInLocal().getWidth();
            double viewportWidth = tabScrollPane.getViewportBounds().getWidth();
            if (containerWidth > viewportWidth) {
                double buttonMinX = btn.getBoundsInParent().getMinX();
                double buttonMaxX = btn.getBoundsInParent().getMaxX();
                double hvalue = tabScrollPane.getHvalue();
                double viewMinX = hvalue * (containerWidth - viewportWidth);
                double viewMaxX = viewMinX + viewportWidth;
                
                if (buttonMinX < viewMinX) {
                    tabScrollPane.setHvalue(buttonMinX / (containerWidth - viewportWidth));
                } else if (buttonMaxX > viewMaxX) {
                    tabScrollPane.setHvalue((buttonMaxX - viewportWidth) / (containerWidth - viewportWidth));
                }
            }
        });
    }
    
    /**
     * 重绘整个标签栏。
     * 遍历 activeFolders 集合并生成对应的 ToggleButton 组件。
     * 每个按钮设置 HGrow=ALWAYS + maxWidth=MAX_VALUE，使标签均分填满。
     */
    private void rebuildTabs() {
        tabContainer.getChildren().clear();
        toggleGroup.getToggles().clear();
        
        for (String folder : activeFolders) {
            String displayFolder = AppConstants.DEFAULT_FOLDER.equals(folder) ? BUNDLE.getString("index.folder.default") : folder;
            ToggleButton btn = new ToggleButton(displayFolder);
            btn.setGraphic(com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(
                    com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/folder.svg"), "#7a7a7a"));
            btn.setUserData(folder);
            btn.setToggleGroup(toggleGroup);
            
            btn.setStyle(baseStyle + (folder.equals(currentFolder) ? selectedStyle : unselectedStyle));
            btn.setTooltip(new Tooltip("Project: " + displayFolder));
            
            // 关键：让按钮自动扩展填满可用空间，但不被挤压变形
            btn.setMaxWidth(Double.MAX_VALUE);
            btn.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
            btn.setAlignment(javafx.geometry.Pos.CENTER);
            HBox.setHgrow(btn, Priority.ALWAYS);
            
            if (folder.equals(currentFolder)) {
                btn.setSelected(true);
            }
            
            // Hover effect
            btn.setOnMouseEntered(e -> {
                if (!btn.isSelected()) {
                    btn.setStyle(baseStyle + "-fx-background-color: #ececec; -fx-text-fill: #000000;");
                }
            });
            btn.setOnMouseExited(e -> {
                if (!btn.isSelected()) {
                    btn.setStyle(baseStyle + unselectedStyle);
                }
            });
            
            btn.selectedProperty().addListener((obs, oldVal, newVal) -> {
                if (newVal) {
                    btn.setStyle(baseStyle + selectedStyle);
                } else {
                    btn.setStyle(baseStyle + unselectedStyle);
                }
            });
            
            btn.setOnAction(e -> {
                if (!btn.isSelected()) {
                    btn.setSelected(true);
                } else {
                    currentFolder = folder;
                    mainController.switchFolder(folder);
                    if (mainController.getTopBarController() != null) {
                        mainController.getTopBarController().setProjectDropdownText(displayFolder);
                    }
                }
            });
            
            tabContainer.getChildren().add(btn);
        }
    }
}
