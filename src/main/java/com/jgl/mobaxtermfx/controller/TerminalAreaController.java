package com.jgl.mobaxtermfx.controller;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.VBox;
import javafx.scene.control.TextArea;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.Priority;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyCode;
import javafx.event.Event;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;

import com.jgl.mobaxtermfx.config.SessionConfig;
import com.jgl.mobaxtermfx.ssh.SshService;
import com.jgl.mobaxtermfx.ssh.JediTerminalWidget;
import com.jgl.mobaxtermfx.ssh.SftpBrowserWidget;
import com.jgl.mobaxtermfx.config.AppConstants;

/**
 * 终端主区域控制器 (Terminal Area)。
 * 负责管理所有打开的 SSH 终端面板（Tabs）及其生命周期，并按照文件夹（Project）进行分组和切换显示。
 */
public class TerminalAreaController {
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);
    
    @FXML private StackPane rootPane;
    @FXML private VBox welcomeView;
    @FXML private TabPane terminalTabPane;
    @FXML private VBox terminalAreaView;
    @FXML private ScrollPane customTabScrollPane;
    @FXML private HBox customTabContainer;
    
    private final ToggleGroup tabToggleGroup = new ToggleGroup();
    private final Map<Tab, ToggleButton> tabToButtonMap = new HashMap<>();
    
    private MainController mainController;
    /** 记录同一会话开启的数量（用于生成标签名称，如 1 myserver, 2 myserver） */
    private final Map<String, Integer> sessionCounts = new HashMap<>();
    
    /** 按照文件夹名称分组存储的所有终端 Tab，实现多项目之间的会话隔离 */
    private final Map<String, List<Tab>> folderTabsMap = new HashMap<>();
    
    /** 当前激活的文件夹，默认为 AppConstants.DEFAULT_FOLDER */
    private String currentFolder = AppConstants.DEFAULT_FOLDER;

    public String getCurrentFolder() {
        return currentFolder;
    }

    /**
     * 初始化终端区域控制器，绑定 TabPane 的变化监听器。
     * @param mainController 主控制器实例
     */
    public void init(MainController mainController) {
        this.mainController = mainController;
        
        javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle();
        clip.setArcWidth(16);
        clip.setArcHeight(16);
        clip.widthProperty().bind(rootPane.widthProperty());
        clip.heightProperty().bind(rootPane.heightProperty());
        rootPane.setClip(clip);
        
        terminalTabPane.getTabs().addListener((javafx.collections.ListChangeListener.Change<? extends Tab> c) -> {
            boolean empty = terminalTabPane.getTabs().isEmpty();
            welcomeView.setVisible(empty);
            terminalAreaView.setVisible(!empty);
            
            // Only switch to sessions view if there are genuinely no tabs in the current folder,
            // avoiding flashes during switchFolder().
            if (empty) {
                List<Tab> currentTabs = folderTabsMap.get(currentFolder);
                if (currentTabs == null || currentTabs.isEmpty()) {
                    if (mainController.getExplorerPanelController() != null) {
                        mainController.getExplorerPanelController().showSessionsView();
                    }
                }
            }
            
            while (c.next()) {
                if (c.wasAdded()) {
                    for (Tab tab : c.getAddedSubList()) {
                        ToggleButton btn = createCustomTabButton(tab);
                        tabToButtonMap.put(tab, btn);
                        customTabContainer.getChildren().add(btn);
                    }
                }
                if (c.wasRemoved()) {
                    for (Tab tab : c.getRemoved()) {
                        ToggleButton btn = tabToButtonMap.remove(tab);
                        if (btn != null) {
                            customTabContainer.getChildren().remove(btn);
                            tabToggleGroup.getToggles().remove(btn);
                        }
                    }
                }
            }
        });
        
        terminalTabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (newTab != null) {
                ToggleButton btn = tabToButtonMap.get(newTab);
                if (btn != null) {
                    btn.setSelected(true);
                    scrollToButton(btn);
                }
                
                // 给终端组件赋予焦点
                if (newTab.getContent() instanceof JediTerminalWidget) {
                    JediTerminalWidget widget = (JediTerminalWidget) newTab.getContent();
                    widget.requestFocus();
                    widget.requestFocusInSwing();
                }
            }
        });

        customTabScrollPane.setOnScroll(event -> {
            if (event.getDeltaY() != 0) {
                double delta = event.getDeltaY() * 2;
                double width = customTabContainer.getBoundsInLocal().getWidth() - customTabScrollPane.getViewportBounds().getWidth();
                if (width > 0) {
                    double hvalue = customTabScrollPane.getHvalue() - delta / width;
                    customTabScrollPane.setHvalue(Math.max(0, Math.min(1, hvalue)));
                }
                event.consume();
            }
        });
        
        welcomeView.setVisible(true);
        terminalAreaView.setVisible(false);
    }

    public TabPane getTerminalTabPane() {
        return terminalTabPane;
    }
    
    public void showWelcome() {
        if (terminalTabPane.getTabs().isEmpty()) {
            welcomeView.setVisible(true);
            terminalAreaView.setVisible(false);
        }
    }
    
    private void scrollToButton(ToggleButton btn) {
        javafx.application.Platform.runLater(() -> {
            if (customTabScrollPane.getViewportBounds() == null) return;
            double containerWidth = customTabContainer.getBoundsInLocal().getWidth();
            double viewportWidth = customTabScrollPane.getViewportBounds().getWidth();
            if (containerWidth > viewportWidth) {
                double buttonMinX = btn.getBoundsInParent().getMinX();
                double buttonMaxX = btn.getBoundsInParent().getMaxX();
                double hvalue = customTabScrollPane.getHvalue();
                double viewMinX = hvalue * (containerWidth - viewportWidth);
                double viewMaxX = viewMinX + viewportWidth;
                
                if (buttonMinX < viewMinX) {
                    customTabScrollPane.setHvalue(buttonMinX / (containerWidth - viewportWidth));
                } else if (buttonMaxX > viewMaxX) {
                    customTabScrollPane.setHvalue((buttonMaxX - viewportWidth) / (containerWidth - viewportWidth));
                }
            }
        });
    }

    private ToggleButton createCustomTabButton(Tab tab) {
        ToggleButton btn = new ToggleButton();
        btn.setToggleGroup(tabToggleGroup);
        btn.getStyleClass().add("custom-tab-button");
        
        // 让按钮自动扩展填满可用空间（IDEA 风格）
        btn.setMaxWidth(Double.MAX_VALUE);
        btn.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        HBox.setHgrow(btn, Priority.ALWAYS);
        
        HBox graphic = new HBox(5);
        graphic.setAlignment(javafx.geometry.Pos.CENTER);
        
        Label numLabel = null;
        Object tabType = tab.getProperties().get("tabType");
        if ("terminal".equals(tabType)) {
            String num = (String) tab.getProperties().get("tabNumber");
            numLabel = new Label(num != null ? num : "");
            numLabel.getStyleClass().add("tab-number-label");
            
            javafx.scene.Node iconNode = com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(
                com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/terminal.svg"), "#555555");
                
            Label textLabel = new Label(tab.getText());
            graphic.getChildren().addAll(iconNode, textLabel);
        } else {
            graphic.getChildren().add(new Label(tab.getText()));
        }
        
        javafx.scene.control.Button closeBtn = new javafx.scene.control.Button("×");
        closeBtn.getStyleClass().add("custom-tab-close-btn");
        closeBtn.setOnAction(e -> {
            terminalTabPane.getTabs().remove(tab);
            Event.fireEvent(tab, new Event(Tab.CLOSED_EVENT));
        });
        
        HBox content = new HBox(5);
        content.setAlignment(javafx.geometry.Pos.CENTER);
        
        javafx.scene.layout.Region spacer1 = new javafx.scene.layout.Region();
        HBox.setHgrow(spacer1, Priority.ALWAYS);
        
        javafx.scene.layout.Region spacer2 = new javafx.scene.layout.Region();
        HBox.setHgrow(spacer2, Priority.ALWAYS);
        
        if (numLabel != null) {
            content.getChildren().addAll(numLabel, spacer1, graphic, spacer2, closeBtn);
        } else {
            content.getChildren().addAll(spacer1, graphic, spacer2, closeBtn);
        }
        content.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(content, Priority.ALWAYS);
        btn.setGraphic(content);
        btn.setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
        
        Runnable onDoubleClick = (Runnable) tab.getProperties().get("onDoubleClick");
        if (onDoubleClick != null) {
            btn.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && event.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                    onDoubleClick.run();
                }
            });
        }
        
        btn.setOnAction(e -> {
            if (btn.isSelected()) {
                terminalTabPane.getSelectionModel().select(tab);
            } else {
                btn.setSelected(true);
            }
        });
        
        if (tab.getContextMenu() != null) {
            btn.setContextMenu(tab.getContextMenu());
        }
        
        return btn;
    }
    
    /**
     * 关闭所有终端，彻底清理资源。
     * 通常在系统退出或重启界面时调用。
     */
    public void closeAllTerminals() {
        for (List<Tab> tabs : folderTabsMap.values()) {
            for (Tab t : tabs) {
                Event.fireEvent(t, new Event(Tab.CLOSED_EVENT));
            }
        }
        folderTabsMap.clear();
        terminalTabPane.getTabs().clear();
    }
    
    /**
     * 切换主显示区域到指定的文件夹。
     * 隐藏其他文件夹下的终端，恢复该文件夹下的终端。
     * @param folderName 目标文件夹名称
     */
    public void switchFolder(String folderName) {
        this.currentFolder = folderName;
        terminalTabPane.getTabs().clear();
        
        List<Tab> folderTabs = folderTabsMap.get(folderName);
        if (folderTabs != null && !folderTabs.isEmpty()) {
            terminalTabPane.getTabs().addAll(folderTabs);
            // Optionally select the last active tab or the first one
            terminalTabPane.getSelectionModel().select(folderTabs.get(0));
        }
    }

    /**
     * 打开一个新的 SSH 终端 Tab，并自动进行分组挂载与 SFTP 挂载。
     * @param config 会话配置参数
     */
    public void openTerminalTab(SessionConfig config) {
        String folderName = config.getFolderName() != null ? config.getFolderName() : AppConstants.DEFAULT_FOLDER;
        
        // Ensure this folder is added to Top Tabs
        if (mainController.getFolderTabBarController() != null) {
            mainController.getFolderTabBarController().addActiveFolder(folderName);
        }

        int count = sessionCounts.getOrDefault(config.getName(), 0) + 1;
        sessionCounts.put(config.getName(), count);
        
        Tab tab = new Tab(config.getName());
        tab.getProperties().put("tabNumber", String.valueOf(count));
        tab.getProperties().put("tabType", "terminal");
        
        SshService sshService = new SshService();
        if (!sshService.connect(config)) {
            tab.setContent(new Label(BUNDLE.getString("index.err.connection_failed") + config.getHost() + "\n" + BUNDLE.getString("index.err.check_network")));
            addTabToFolder(folderName, tab);
            return;
        }

        JediTerminalWidget terminal = new JediTerminalWidget(config, sshService);
        SftpBrowserWidget sftpBrowser = new SftpBrowserWidget(sshService);
        
        sftpBrowser.setEditCallback((filename, content, saveFn) -> {
            Tab editorTab = new Tab(BUNDLE.getString("index.tab.edit_prefix") + filename);
            editorTab.getProperties().put("tabType", "editor");
            TextArea textArea = new TextArea(content);
            textArea.getStyleClass().add("editor-area");
            editorTab.setContent(textArea);
            
            textArea.setOnKeyPressed(event -> {
                if (event.getCode() == KeyCode.S && event.isShortcutDown()) {
                    saveFn.accept(textArea.getText());
                    System.out.println(BUNDLE.getString("index.msg.save_requested"));
                    event.consume();
                }
            });
            
            editorTab.setOnClosed(e -> {
                removeTabFromFolder(folderName, editorTab);
            });
            
            addTabToFolder(folderName, editorTab);
        });
        
        Runnable onDoubleClick = () -> {
            mainController.getExplorerPanelController().mountSftp(sftpBrowser);
            mainController.getExplorerPanelController().showSftpView();
        };
        tab.getProperties().put("onDoubleClick", onDoubleClick);
        
        // --- 右键菜单 ---
        javafx.scene.control.ContextMenu contextMenu = new javafx.scene.control.ContextMenu();
        javafx.scene.control.MenuItem duplicateItem = new javafx.scene.control.MenuItem("复制标签");
        javafx.scene.control.MenuItem closeOtherItem = new javafx.scene.control.MenuItem("关闭其他标签");
        javafx.scene.control.MenuItem closeAllItem = new javafx.scene.control.MenuItem("关闭全部标签");
        
        duplicateItem.setOnAction(e -> {
            openTerminalTab(config); 
        });
        
        closeOtherItem.setOnAction(e -> {
            List<Tab> folderTabs = new ArrayList<>(folderTabsMap.getOrDefault(folderName, new ArrayList<>()));
            for (Tab t : folderTabs) {
                if (t != tab) {
                    terminalTabPane.getTabs().remove(t);
                    Event.fireEvent(t, new Event(Tab.CLOSED_EVENT));
                }
            }
        });
        
        closeAllItem.setOnAction(e -> {
            List<Tab> folderTabs = new ArrayList<>(folderTabsMap.getOrDefault(folderName, new ArrayList<>()));
            for (Tab t : folderTabs) {
                terminalTabPane.getTabs().remove(t);
                Event.fireEvent(t, new Event(Tab.CLOSED_EVENT));
            }
        });
        
        contextMenu.getItems().addAll(duplicateItem, new javafx.scene.control.SeparatorMenuItem(), closeOtherItem, closeAllItem);
        tab.setContextMenu(contextMenu);
        
        // Pass the sftpBrowser to the ExplorerPanel initially
        mainController.getExplorerPanelController().mountSftp(sftpBrowser);
        
        // The center area just shows the terminal
        tab.setContent(terminal);
        
        tab.setOnClosed(e -> {
            terminal.close();
            removeTabFromFolder(folderName, tab);
        });
        
        addTabToFolder(folderName, tab);
    }
    
    /**
     * 将创建好的 Tab 注册到对应的文件夹分组缓存中，并更新 UI。
     * @param folderName 目标文件夹
     * @param tab 要挂载的终端/编辑器面板
     */
    private void addTabToFolder(String folderName, Tab tab) {
        folderTabsMap.computeIfAbsent(folderName, k -> new ArrayList<>()).add(tab);
        
        // If we are currently in this folder, show the tab immediately
        if (folderName.equals(currentFolder)) {
            terminalTabPane.getTabs().add(tab);
            terminalTabPane.getSelectionModel().select(tab);
        } else {
            // Otherwise automatically switch to this folder
            mainController.switchFolder(folderName);
        }
    }
    
    /**
     * 从指定的文件夹缓存中移除 Tab。
     * 并在检测到该文件夹为空时触发父级的回收机制。
     * @param folderName 文件夹名称
     * @param tab 待移除的面板
     */
    private void removeTabFromFolder(String folderName, Tab tab) {
        List<Tab> folderTabs = folderTabsMap.get(folderName);
        if (folderTabs != null) {
            folderTabs.remove(tab);
            
            // If the tab is closed while we are viewing its folder, 
            // JavaFX TabPane handles removing it from UI automatically,
            // but we must check if the folder is now completely empty
            if (folderTabs.isEmpty()) {
                folderTabsMap.remove(folderName);
                mainController.closeFolderIfEmpty(folderName);
            }
        }
    }

    public com.jgl.mobaxtermfx.ssh.SshService getCurrentSshService() {
        Tab selectedTab = terminalTabPane.getSelectionModel().getSelectedItem();
        if (selectedTab != null && selectedTab.getContent() instanceof com.jgl.mobaxtermfx.ssh.JediTerminalWidget) {
            return ((com.jgl.mobaxtermfx.ssh.JediTerminalWidget) selectedTab.getContent()).getSshService();
        }
        return null;
    }

    public String getCurrentIp() {
        Tab selectedTab = terminalTabPane.getSelectionModel().getSelectedItem();
        if (selectedTab != null && selectedTab.getContent() instanceof com.jgl.mobaxtermfx.ssh.JediTerminalWidget) {
            return ((com.jgl.mobaxtermfx.ssh.JediTerminalWidget) selectedTab.getContent()).getSessionConfig().getHost();
        }
        return null;
    }
}
