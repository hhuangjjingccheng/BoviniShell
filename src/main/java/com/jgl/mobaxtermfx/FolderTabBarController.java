package com.jgl.mobaxtermfx;

import javafx.fxml.FXML;
import javafx.scene.layout.HBox;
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
 */

public class FolderTabBarController {
    @FXML private HBox tabContainer;
    
    private MainController mainController;
    private ToggleGroup toggleGroup;
    /** 保存当前所有处于激活状态（已打开会话）的文件夹 */
    private Set<String> activeFolders;
    
    /** 当前选中的文件夹，默认为 AppConstants.DEFAULT_FOLDER */
    private String currentFolder = AppConstants.DEFAULT_FOLDER;
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);
    
    // Minimal styling to look like a floating pill/button
    private static final String baseStyle = "-fx-background-radius: 6; -fx-border-radius: 6; -fx-border-color: transparent; -fx-border-width: 1; -fx-padding: 4 12 4 12; -fx-cursor: hand; -fx-font-size: 13px;";
    private static final String selectedStyle = "-fx-background-color: #ffffff; -fx-border-color: #cccccc; -fx-text-fill: #000000; -fx-effect: dropshadow(three-pass-box, rgba(0,0,0,0.1), 3, 0, 0, 1);";
    private static final String unselectedStyle = "-fx-background-color: transparent; -fx-text-fill: #555555;";

    /**
     * 初始化控制器。
     * @param mainController 主控制器实例
     */
    public void init(MainController mainController) {
        this.mainController = mainController;
        this.toggleGroup = new ToggleGroup();
        this.activeFolders = new LinkedHashSet<>();
        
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
        // Also ensure it's in the active folders list
        addActiveFolder(folderName);
        
        for (javafx.scene.Node node : tabContainer.getChildren()) {
            if (node instanceof ToggleButton) {
                ToggleButton btn = (ToggleButton) node;
                if (folderName.equals(btn.getUserData())) {
                    btn.setSelected(true);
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
     * 重绘整个标签栏。
     * 遍历 activeFolders 集合并生成对应的 ToggleButton 组件。
     */
    private void rebuildTabs() {
        tabContainer.getChildren().clear();
        toggleGroup.getToggles().clear();
        
        for (String folder : activeFolders) {
            // 对默认文件夹进行国际化文本转换
            String displayFolder = AppConstants.DEFAULT_FOLDER.equals(folder) ? BUNDLE.getString("index.folder.default") : folder;
            ToggleButton btn = new ToggleButton(displayFolder);
            btn.setUserData(folder);
            btn.setToggleGroup(toggleGroup);
            
            btn.setStyle(baseStyle + (folder.equals(currentFolder) ? selectedStyle : unselectedStyle));
            btn.setTooltip(new Tooltip("Project: " + displayFolder));
            
            // Allow button to grow and fill horizontal space, and center its text
            btn.setMaxWidth(Double.MAX_VALUE);
            btn.setAlignment(javafx.geometry.Pos.CENTER);
            HBox.setHgrow(btn, javafx.scene.layout.Priority.ALWAYS);
            
            if (folder.equals(currentFolder)) {
                btn.setSelected(true);
            }
            
            // Hover effect
            btn.setOnMouseEntered(e -> {
                if (!btn.isSelected()) {
                    btn.setStyle(baseStyle + "-fx-background-color: #d0d0d0; -fx-text-fill: #000000;");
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
                    btn.setSelected(true); // Prevent un-toggling
                } else {
                    currentFolder = folder;
                    // Switch to the requested folder
                    mainController.switchFolder(folder);
                    // Also sync the top bar dropdown
                    if (mainController.getTopBarController() != null) {
                        mainController.getTopBarController().setProjectDropdownText("📁 " + displayFolder);
                    }
                }
            });
            
            tabContainer.getChildren().add(btn);
        }
    }
}
