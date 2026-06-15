package com.jgl.mobaxtermfx.controller;

import java.util.List;
import java.util.ArrayList;

import com.jgl.mobaxtermfx.utils.I18nUtils;

import javafx.scene.Node;


import com.jgl.mobaxtermfx.config.SessionConfig;
import com.jgl.mobaxtermfx.model.NotificationItem;
import com.jgl.mobaxtermfx.ssh.SshService;

import com.jgl.mobaxtermfx.config.AppConfig;
import com.jgl.mobaxtermfx.config.AppConfigManager;
import com.jgl.mobaxtermfx.config.AppConstants;
import javafx.fxml.FXML;
import javafx.scene.control.SplitPane;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

/**
 * 应用的主控制器。
 * 负责协调所有子控制器（TopBar, FarLeftBar, ExplorerPanel, TerminalArea 等）之间的通讯。
 * 这里扮演了类似于 Mediator（中介者）模式的角色。
 */
public class MainController {
    /**
     * 顶部工具栏（包含项目切换、全局搜索、设置等通用操作）
     */
    @SuppressWarnings("unused")
    @FXML private HBox topBar;
    
    /**
     * 顶部工具栏对应的控制器
     */
    @FXML private TopBarController topBarController;
    
    /**
     * 文件夹选项卡栏（显示当前打开的不同文件夹层级的 Tabs）
     */
    @SuppressWarnings("unused")
    @FXML private ScrollPane folderTabBar;
    
    /**
     * 文件夹选项卡栏对应的控制器
     */
    @FXML private FolderTabBarController folderTabBarController;
    
    /**
     * 最左侧的侧边栏（包含切换资源树、SFTP、等大功能的导航按钮）
     */
    @SuppressWarnings("unused")
    @FXML private VBox farLeftBar;
    
    /**
     * 最左侧的侧边栏对应的控制器
     */
    @FXML private FarLeftBarController farLeftBarController;
    
    /**
     * 资源管理器面板（用于显示服务器列表树、本地/远程 SFTP 文件树）
     */
    @SuppressWarnings("unused")
    @FXML private StackPane explorerPanel;
    
    /**
     * 资源管理器面板对应的控制器
     */
    @FXML private ExplorerPanelController explorerPanelController;
    
    /**
     * 核心终端区域（用于显示 SSH 会话标签页以及实际的终端画板）
     */
    @SuppressWarnings("unused")
    @FXML private StackPane terminalArea;
    
    /**
     * 核心终端区域对应的控制器
     */
    @FXML private TerminalAreaController terminalAreaController;
    
    /**
     * 最右侧的侧边栏（包含通知、系统信息、秘钥管理等边缘功能按钮）
     */
    @SuppressWarnings("unused")
    @FXML private VBox farRightBar;
    
    /**
     * 最右侧的侧边栏对应的控制器
     */
    @FXML private FarRightBarController farRightBarController;
    
    /**
     * 底部命令编辑器区域（用于输入并向多个终端批量发送命令）
     */
    @SuppressWarnings("unused")
    @FXML private SplitPane commandEditor;
    
    /**
     * 底部命令编辑器区域对应的控制器
     */
    @FXML private CommandEditorController commandEditorController;

    /**
     * 垂直分割窗，用于调节主工作区与底部命令编辑器的上下比例
     */
    @FXML private SplitPane verticalSplitPane;
    
    /**
     * 水平分割窗，用于调节左侧资源树、中间主终端、右侧工具面板的左右比例
     */
    @FXML private SplitPane horizontalSplitPane;
    
    /**
     * 主分割窗，是最外层的结构容器
     */
    @FXML private SplitPane mainSplitPane;
    
    /**
     * 通知面板（在右侧滑出，显示各类系统消息）
     */
    @FXML private VBox notificationPanel;
    
    /**
     * 通知面板对应的控制器
     */
    @FXML private NotificationPanelController notificationPanelController;
    
    /**
     * 系统信息面板（在右侧滑出，显示当前连接主机的 CPU/内存 等监控状态）
     */
    @FXML private VBox systemInfoPanel;
    
    /**
     * 系统信息面板对应的控制器
     */
    @FXML private SystemInfoPanelController systemInfoPanelController;

    /**
     * 侧边栏按钮的互斥分组（ToggleGroup）。
     * 用于确保两侧工具栏中的面板切换按钮（如通知、系统信息等）在同一时间只能有一个处于激活（选中）状态。
     */
    private ToggleGroup sidebarToggleGroup;

    /**
     * 获取侧边栏的 ToggleGroup（互斥按钮组）。
     * 用于确保右侧栏或左侧栏的工具按钮只能单选。
     * 
     * @return 侧边栏按钮关联的 ToggleGroup
     */
    public ToggleGroup getSidebarToggleGroup() {
        return sidebarToggleGroup;
    }

    /**
     * FXML 生命周期初始化方法。
     * 当 FXML 文件加载完成且所有 @FXML 注解绑定的节点注入完成后自动调用。
     * 主要负责：
     * 1. 实例化核心组件（如 ToggleGroup）。
     * 2. 调用各个子控制器的 init 方法进行自身绑定和事件监听注册。
     * 3. 注入系统默认测试数据（如通知）。
     * 4. 设置应用程序界面的初始状态（隐藏部分面板、显示默认内容）。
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
            
            // 添加一些用于演示的假通知
            notificationPanelController.addNotification(new NotificationItem(
                "Build completed successfully in 149 ms", "16:29", NotificationItem.NotificationType.INFO
            ));
            notificationPanelController.addNotification(new NotificationItem(
                "Pushed 1 commit to origin/JediTerm", null, "16:26", "Create pull request", () -> System.out.println("Create PR clicked"), NotificationItem.NotificationType.INFO
            ));
            notificationPanelController.addNotification(new NotificationItem(
                "3 files committed", I18nUtils.getString("main.optimize_ui"), "16:26", "Edit Commit Message...", () -> System.out.println("Edit clicked"), NotificationItem.NotificationType.INFO
            ));
            notificationPanelController.addNotification(new NotificationItem(
                "Commit and push checks failed", "2 warnings", "16:19", "Review code analysis", () -> System.out.println("Review clicked"), NotificationItem.NotificationType.ERROR
            ));
        }

        if (systemInfoPanelController != null) {
            systemInfoPanelController.init();
        }

        // 默认显示欢迎内容
        if (terminalAreaController != null) {
            terminalAreaController.showWelcome();
        }

        // 初始隐藏右侧面板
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
            SplitPane.setResizableWithParent(mainSplitPane.getItems().getFirst(), false);
        }

        refreshData();
        
        // 恢复因为重启而保存的活跃会话
        AppConfig config = AppConfigManager.loadConfig();
        List<SessionConfig> activeSessions = config.getActiveSessions();
        if (activeSessions != null && !activeSessions.isEmpty()) {
            for (SessionConfig session : activeSessions) {
                terminalAreaController.openTerminalTab(session);
            }
            // 阅后即焚
            config.setActiveSessions(new ArrayList<>());
            AppConfigManager.saveConfig(config);
        }
    }

    /**
     * 刷新并初始化数据。
     * 默认加载 AppConstants.DEFAULT_FOLDER 作为初始环境，
     * 同步更新顶部项目下拉框、左侧资源树、以及顶部文件夹标签页的状态。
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
     * 此操作会触发整个应用视图的同步更新：
     * 1. 刷新左侧 ExplorerPanel 显示该文件夹下的会话列表。
     * 2. 更新 FolderTabBar 选中对应的文件夹。
     * 3. 通知 TerminalArea 切换终端工作区。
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
        if (topBarController != null) {
            topBarController.updateProjectDropdown(folderName);
        }
    }

    /**
     * 当终端区域某个文件夹下的所有会话都被关闭时调用的钩子方法。
     * 默认行为是保持在该文件夹层级，以便用户可以继续从该文件夹启动新的终端会话，
     * 而不进行强制回退。如果业务变更需要自动关闭标签页，可在此补充逻辑。
     * 
     * @param folderName 被清空的文件夹名称
     */
    public void closeFolderIfEmpty(String folderName) {
        // 根据需求：打开某个文件夹的多个标签后关闭所有标签，不应该自动回退到默认文件夹，
        // 而是应该继续保持在该文件夹下，方便用户继续从该文件夹开启新的会话。
        // 因此这里不再自动移除 folderTabBar 里的激活状态。
    }

    /**
     * 在主区域打开一个新的 SSH 会话。
     * 1. 通知终端区域（TerminalArea）打开新的交互式 Tab。
     * 2. 触发左下角的 SFTP 视图展示相关的远程文件系统面板。
     * 
     * @param config 会话配置信息（包含 IP、用户名、端口等）
     */
    public void openSession(SessionConfig config) {
        terminalAreaController.openTerminalTab(config);
        explorerPanelController.showSftpView();
    }
    
    // =================================================================================
    // 子控制器获取方法 (Getters)
    // 提供给各组件跨层级调用其它模块接口，扮演中介者（Mediator）模式的基础设施。
    // =================================================================================

    /**
     * 获取资源管理器面板控制器（左侧会话树与SFTP树）
     */
    public ExplorerPanelController getExplorerPanelController() {
        return explorerPanelController;
    }
    
    /**
     * 获取终端显示区域控制器（右侧主Terminal面板）
     */
    public TerminalAreaController getTerminalAreaController() {
        return terminalAreaController;
    }

    /**
     * 获取顶部工具栏控制器
     */
    public TopBarController getTopBarController() {
        return topBarController;
    }

    /**
     * 获取文件夹选项卡控制器
     */
    public FolderTabBarController getFolderTabBarController() {
        return folderTabBarController;
    }

    /**
     * 获取底部命令编辑器控制器
     */
    public CommandEditorController getCommandEditorController() {
        return commandEditorController;
    }

    // =================================================================================
    // 界面布局动态切换逻辑 (UI Visibility Toggles)
    // 包含展开/折叠面板，记录分割线位置，并在面板切换时自动互斥（类似IDEA工具窗口）
    // =================================================================================

    // 缓存底部命令编辑器的分割线位置，实现无缝折叠/展开
    /**
     * 表示 lastDividerPosition 的字段。
     */
    private double lastDividerPosition = 0.7;

    /**
     * 切换底部命令编辑器的可见性。
     * 
     * @param visible true则展示，false则隐藏
     */
    public void toggleCommandEditorVisibility(boolean visible) {
        if (verticalSplitPane == null || commandEditorController == null) return;
        
        SplitPane cmdRoot = commandEditorController.getRootPane();
        if (visible) {
            if (!verticalSplitPane.getItems().contains(cmdRoot)) {
                verticalSplitPane.getItems().add(cmdRoot);
                // 恢复保存的分割线位置，避免重新添加时占比错乱
                verticalSplitPane.setDividerPositions(lastDividerPosition);
            }
        } else {
            // 移除前先保存当前的分割线位置，为下次恢复做准备
            double[] dividers = verticalSplitPane.getDividerPositions();
            if (dividers.length > 0) {
                lastDividerPosition = dividers[0];
            }
            verticalSplitPane.getItems().remove(cmdRoot);
        }
    }

    // 缓存右侧工具面板（系统信息/通知）的分割线位置
    /**
     * 表示 lastRightDividerPosition 的字段。
     */
    private double lastRightDividerPosition = 0.8;

    /**
     * 内部辅助方法：隐藏指定的右侧工具面板，并保存当前的分割比例。
     * 如果隐藏的是系统信息面板，还会同步停止后台的服务器性能监控任务以节省资源。
     * 
     * @param panel 需要从水平分割窗中移除的节点面板
     */
    private void hideRightPanel(Node panel) {
        double[] dividers = horizontalSplitPane.getDividerPositions();
        if (dividers.length > 0) {
            lastRightDividerPosition = dividers[dividers.length - 1];
        }
        horizontalSplitPane.getItems().remove(panel);
        if (panel == systemInfoPanel && systemInfoPanelController != null) {
            systemInfoPanelController.stopMonitoring();
        }
    }

    /**
     * 内部辅助方法：显示指定的右侧工具面板，并恢复之前的分割比例。
     * 
     * @param panel 需要展示的节点面板
     */
    private void showRightPanel(Node panel) {
        horizontalSplitPane.getItems().add(panel);
        horizontalSplitPane.setDividerPositions(lastRightDividerPosition);
    }

    /**
     * 切换通知面板（Notifications）的可见性。
     * 点击通知按钮时触发，如果该面板已经打开，则关闭；
     * 如果当前有其它右侧面板打开（如系统信息），则先关闭其它面板，再原位替换展示通知面板。
     */
    public void toggleNotificationPanel() {
        if (horizontalSplitPane == null || notificationPanel == null) return;
        
        if (horizontalSplitPane.getItems().contains(notificationPanel)) {
            // 已展示则隐藏自身
            hideRightPanel(notificationPanel);
        } else {
            // 互斥逻辑：显示前，先隐藏其他已经打开的右侧面板（区域替换模式）
            if (horizontalSplitPane.getItems().contains(systemInfoPanel)) {
                hideRightPanel(systemInfoPanel);
            }
            showRightPanel(notificationPanel);
        }
    }

    /**
     * 切换系统监控面板（System Info）的可见性。
     * 与通知面板互斥替换，展示时如果存在活跃的终端 SSH 会话，会自动拉起远程服务器 CPU/内存状态的实时监控。
     */
    public void toggleSystemInfoPanel() {
        if (horizontalSplitPane == null || systemInfoPanel == null) return;
        
        if (horizontalSplitPane.getItems().contains(systemInfoPanel)) {
            // 已展示则隐藏自身
            hideRightPanel(systemInfoPanel);
        } else {
            // 互斥逻辑：显示前，先隐藏其他已经打开的右侧面板
            if (horizontalSplitPane.getItems().contains(notificationPanel)) {
                hideRightPanel(notificationPanel);
            }
            showRightPanel(systemInfoPanel);
            
            // 如果有激活的 SSH 会话，获取连接句柄并下发性能监控指令
            if (terminalAreaController != null) {
                SshService ssh = terminalAreaController.getCurrentSshService();
                String ip = terminalAreaController.getCurrentIp();
                if (ssh != null && ip != null) {
                    systemInfoPanelController.startMonitoring(ssh, ip);
                }
            }
        }
    }
}
