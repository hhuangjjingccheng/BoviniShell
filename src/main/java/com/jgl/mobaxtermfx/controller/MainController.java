package com.jgl.mobaxtermfx.controller;

import javafx.fxml.FXML;
import javafx.scene.control.SplitPane;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.VBox;
import com.jgl.mobaxtermfx.config.AppConstants;

/**
 * 应用的主控制器。
 * 负责协调所有子控制器（TopBar, FarLeftBar, ExplorerPanel, TerminalArea 等）之间的通讯。
 * 这里扮演了类似于 Mediator（中介者）模式的角色。
 */
public class MainController {
    @FXML private TopBarController topBarController;
    @FXML private FolderTabBarController folderTabBarController;
    @FXML private FarLeftBarController farLeftBarController;
    @FXML private ExplorerPanelController explorerPanelController;
    @FXML private TerminalAreaController terminalAreaController;
    @FXML private FarRightBarController farRightBarController;
    @FXML private CommandEditorController commandEditorController;

    @FXML private SplitPane verticalSplitPane;
    @FXML private SplitPane horizontalSplitPane;
    @FXML private SplitPane mainSplitPane;
    @FXML private VBox notificationPanel;
    @FXML private NotificationPanelController notificationPanelController;
    @FXML private VBox systemInfoPanel;
    @FXML private SystemInfoPanelController systemInfoPanelController;

    private ToggleGroup sidebarToggleGroup;

    public ToggleGroup getSidebarToggleGroup() {
        return sidebarToggleGroup;
    }

    /**
     */
    @FXML
    public void initialize() {
        sidebarToggleGroup = new ToggleGroup();

        if (topBarController != null) topBarController.init(this);
        if (folderTabBarController != null) folderTabBarController.init(this);
        if (farLeftBarController != null) farLeftBarController.init(this);
        if (explorerPanelController != null) explorerPanelController.init(this);
        if (terminalAreaController != null) terminalAreaController.init(this);
        if (farRightBarController != null) farRightBarController.init(this);
        if (commandEditorController != null) commandEditorController.init(this);
        
        if (notificationPanelController != null) {
            notificationPanelController.init();
            
            // Add some dummy notifications for demonstration
            notificationPanelController.addNotification(new com.jgl.mobaxtermfx.model.NotificationItem(
                "Build completed successfully in 149 ms", "16:29", com.jgl.mobaxtermfx.model.NotificationItem.NotificationType.INFO
            ));
            notificationPanelController.addNotification(new com.jgl.mobaxtermfx.model.NotificationItem(
                "Pushed 1 commit to origin/JediTerm", null, "16:26", "Create pull request", () -> System.out.println("Create PR clicked"), com.jgl.mobaxtermfx.model.NotificationItem.NotificationType.INFO
            ));
            notificationPanelController.addNotification(new com.jgl.mobaxtermfx.model.NotificationItem(
                "3 files committed", "优化UI", "16:26", "Edit Commit Message...", () -> System.out.println("Edit clicked"), com.jgl.mobaxtermfx.model.NotificationItem.NotificationType.INFO
            ));
            notificationPanelController.addNotification(new com.jgl.mobaxtermfx.model.NotificationItem(
                "Commit and push checks failed", "2 warnings", "16:19", "Review code analysis", () -> System.out.println("Review clicked"), com.jgl.mobaxtermfx.model.NotificationItem.NotificationType.ERROR
            ));
        }

        if (systemInfoPanelController != null) {
            systemInfoPanelController.init();
        }

        // Show welcome content by default
        if (terminalAreaController != null) {
            terminalAreaController.showWelcome();
        }

        // Initially hide right side panels
        if (horizontalSplitPane != null) {
            if (notificationPanel != null) {
                horizontalSplitPane.getItems().remove(notificationPanel);
            }
            if (systemInfoPanel != null) {
                horizontalSplitPane.getItems().remove(systemInfoPanel);
            }
        }

        // 当最大化窗口时，防止左侧资源树区域占据多余空间（保持左侧宽度相对固定）
        if (mainSplitPane != null && !mainSplitPane.getItems().isEmpty()) {
            javafx.scene.control.SplitPane.setResizableWithParent(mainSplitPane.getItems().get(0), false);
        }

        // Hide notification panel by default
        if (horizontalSplitPane != null && notificationPanel != null) {
            horizontalSplitPane.getItems().remove(notificationPanel);
        }

        refreshData();
    }

    /**
     * 刷新并初始化数据。
     * 默认加载 AppConstants.DEFAULT_FOLDER 作为初始环境。
     */
    public void refreshData() {
        if (topBarController != null) {
            topBarController.updateProjectDropdown(AppConstants.DEFAULT_FOLDER);
        }
        if (folderTabBarController != null) {
            folderTabBarController.updateTabs(AppConstants.DEFAULT_FOLDER);
        }
        explorerPanelController.loadFolder(AppConstants.DEFAULT_FOLDER);
    }

    /**
     * 切换当前激活的文件夹（多文件夹联动核心逻辑）。
     * 会同步更新左侧资源树、文件夹 Tab 栏以及主终端区域。
     * 
     * @param folderName 目标文件夹名称
     */
    public void switchFolder(String folderName) {
        explorerPanelController.loadFolder(folderName);
        if (folderTabBarController != null) {
            folderTabBarController.updateTabs(folderName);
        }
        if (terminalAreaController != null) {
            terminalAreaController.switchFolder(folderName);
        }
    }

    /**
     * 当终端区域某个文件夹下的所有会话都被关闭时，自动隐藏该文件夹的 Tab。
     * 如果关闭的是当前正在查看的文件夹，将自动回退到其他活动文件夹，
     * 若均已关闭，则回退到默认的空文件夹状态。
     * 
     * @param folderName 被清空的文件夹名称
     */
    public void closeFolderIfEmpty(String folderName) {
        // 根据需求：打开某个文件夹的多个标签后关闭所有标签，不应该自动回退到默认文件夹，
        // 而是应该继续保持在该文件夹下，方便用户继续从该文件夹开启新的会话。
        // 因此这里不再自动移除 folderTabBar 里的激活状态。
    }

    /**
     * 在主区域打开一个新的 SSH 会话，并触发左下角切换到 SFTP 视图。
     * 
     * @param config 会话配置信息
     */
    public void openSession(com.jgl.mobaxtermfx.config.SessionConfig config) {
        terminalAreaController.openTerminalTab(config);
        explorerPanelController.showSftpView();
    }
    
    // --- 下方为子控制器的获取方法，方便部分组件跨级调用 ---

    public ExplorerPanelController getExplorerPanelController() {
        return explorerPanelController;
    }
    
    public TerminalAreaController getTerminalAreaController() {
        return terminalAreaController;
    }

    public TopBarController getTopBarController() {
        return topBarController;
    }

    public FolderTabBarController getFolderTabBarController() {
        return folderTabBarController;
    }

    public CommandEditorController getCommandEditorController() {
        return commandEditorController;
    }

    private double lastDividerPosition = 0.7;

    public void toggleCommandEditorVisibility(boolean visible) {
        if (verticalSplitPane == null || commandEditorController == null) return;
        
        javafx.scene.control.SplitPane cmdRoot = commandEditorController.getRootPane();
        if (visible) {
            if (!verticalSplitPane.getItems().contains(cmdRoot)) {
                verticalSplitPane.getItems().add(cmdRoot);
                // Restore the saved divider position
                verticalSplitPane.setDividerPositions(lastDividerPosition);
            }
        } else {
            // Save the current divider position before removing
            double[] dividers = verticalSplitPane.getDividerPositions();
            if (dividers.length > 0) {
                lastDividerPosition = dividers[0];
            }
            verticalSplitPane.getItems().remove(cmdRoot);
        }
    }

    private double lastNotificationDividerPosition = 0.8;

    public void toggleNotificationPanel() {
        if (horizontalSplitPane == null || notificationPanel == null) return;
        
        if (horizontalSplitPane.getItems().contains(notificationPanel)) {
            // Hide it
            double[] dividers = horizontalSplitPane.getDividerPositions();
            if (dividers.length > 0) {
                lastNotificationDividerPosition = dividers[dividers.length - 1];
            }
            horizontalSplitPane.getItems().remove(notificationPanel);
        } else {
            // Show it
            horizontalSplitPane.getItems().add(notificationPanel);
            horizontalSplitPane.setDividerPositions(lastNotificationDividerPosition);
        }
    }

    private double lastSystemInfoDividerPosition = 0.8;

    public void toggleSystemInfoPanel() {
        if (horizontalSplitPane == null || systemInfoPanel == null) return;
        
        if (horizontalSplitPane.getItems().contains(systemInfoPanel)) {
            // Hide it
            double[] dividers = horizontalSplitPane.getDividerPositions();
            if (dividers.length > 0) {
                lastSystemInfoDividerPosition = dividers[dividers.length - 1];
            }
            horizontalSplitPane.getItems().remove(systemInfoPanel);
            systemInfoPanelController.stopMonitoring();
        } else {
            // Show it
            horizontalSplitPane.getItems().add(systemInfoPanel);
            horizontalSplitPane.setDividerPositions(lastSystemInfoDividerPosition);
            
            // If there's an active SSH session, start monitoring
            if (terminalAreaController != null) {
                com.jgl.mobaxtermfx.ssh.SshService ssh = terminalAreaController.getCurrentSshService();
                String ip = terminalAreaController.getCurrentIp();
                if (ssh != null && ip != null) {
                    systemInfoPanelController.startMonitoring(ssh, ip);
                }
            }
        }
    }
}
