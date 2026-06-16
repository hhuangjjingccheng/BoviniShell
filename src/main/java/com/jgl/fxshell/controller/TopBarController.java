package com.jgl.fxshell.controller;
import com.jgl.fxshell.core.event.ShowExplorerViewEvent;
import com.jgl.fxshell.core.EventBusManager;


import com.jgl.fxshell.MobaxtermFXApplication;
import com.jgl.fxshell.config.*;
import com.jgl.fxshell.utils.I18nUtils;
import com.jgl.fxshell.utils.SvgUtils;
import com.jgl.fxshell.core.AppContext;
import com.jgl.fxshell.ui.theme.ThemeExtensionPoint;
import java.net.URL;
import javafx.event.Event;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.*;

/**
 * 顶栏控制器 (Top Bar)。
 * 负责管理顶部的“文件夹项目下拉框”、新建文件夹、新建会话等入口。
 */

public class TopBarController {
    /**
     * 表示 BUNDLE 的字段。
     */
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);
    @FXML private MenuButton projectDropdown;
    @FXML private StackPane topBarIconColumn;
    @FXML private Button moreBtn;
    /**
     * 表示 mainController 的字段。
     */
    private MainController mainController;

    /**
     * 初始化顶栏。
     * @param mainController 主控制器
     */
    public void init(MainController mainController) {
        this.mainController = mainController;
        // AI 图标不再关联打开下拉菜单
        updateProjectDropdown(AppConstants.DEFAULT_FOLDER);

        if (moreBtn != null) {
            SvgUtils.SvgIconData iconData = SvgUtils.parseSvg("/icon/more-vertical.svg");
            Node icon = SvgUtils.createSvgIconNode(iconData, "#7a7a7a", 18);
            moreBtn.setGraphic(icon);
        }

        projectDropdown.setOnShowing(e -> {
            buildDropdownItems();
        });
    }

    /**
     * 渲染并更新左上角的“项目文件夹下拉框”。
     * @param currentFolder 当前激活的文件夹
     */
    public void updateProjectDropdown(String currentFolder) {
        if (projectDropdown == null) return;
        String displayCurrentFolder = AppConstants.DEFAULT_FOLDER.equals(currentFolder) ? BUNDLE.getString("index.folder.default") : currentFolder;
        
        projectDropdown.setText(displayCurrentFolder);
        String initials = generateInitials(displayCurrentFolder);
        String bgColor = getBadgeColor(displayCurrentFolder);
        Label badge = new Label(initials);
        badge.getStyleClass().addAll("idea-menu-badge", bgColor);
        projectDropdown.setGraphic(badge);
    }

    /**
     * 构建下拉菜单项
     */
    private void buildDropdownItems() {
        if (projectDropdown == null) return;
        projectDropdown.getItems().clear();

        // 1. 新建会话
        Label openIcon = new Label(); 
        openIcon.setGraphic(SvgUtils.createSvgIconNode(
                SvgUtils.parseSvg("/icon/computer.svg"), "#4b89c9", 14.0));
        openIcon.getStyleClass().add("new-session-icon");
        Label openLabel = new Label(I18nUtils.getString("topbar.new_session"));
        HBox openBox = new HBox(openIcon, openLabel);
        openBox.setAlignment(Pos.CENTER_LEFT);
        MenuItem newSessionItem = new MenuItem();
        newSessionItem.setGraphic(openBox);
        newSessionItem.setOnAction(e -> onNewSessionClick());
        newSessionItem.getStyleClass().add("idea-menu-item-new-session");

        projectDropdown.getItems().addAll(newSessionItem);

        // 2. 已打开的项目
        projectDropdown.getItems().add(new SeparatorMenuItem());
        MenuItem openProjItem = new MenuItem();
        Label openProjLabel = new Label(I18nUtils.getString("topbar.opened_projects"));
        openProjItem.setGraphic(openProjLabel);
        openProjItem.getStyleClass().add("idea-menu-header");
        openProjItem.setDisable(true);
        projectDropdown.getItems().add(openProjItem);

        Set<String> activeFolders = mainController.getFolderTabBarController().getActiveFolders();
        for (String folder : activeFolders) {
            projectDropdown.getItems().add(createFolderMenuItem(folder));
        }

        // 3. 除去已打开的全部项目
        projectDropdown.getItems().add(new SeparatorMenuItem());
        MenuItem allProjItem = new MenuItem();
        Label allProjLabel = new Label(I18nUtils.getString("topbar.all_projects"));
        allProjItem.setGraphic(allProjLabel);
        allProjItem.getStyleClass().add("idea-menu-header");
        allProjItem.setDisable(true);
        projectDropdown.getItems().add(allProjItem);

        AppConfig config = AppConfigManager.loadConfig();
        for (String folder : config.getFolders()) {
            if (activeFolders.contains(folder)) {
                continue;
            }
            projectDropdown.getItems().add(createFolderMenuItem(folder));
        }
    }

    /**
     * 执行 createFolderMenuItem 相关的操作逻辑。*/
    private MenuItem createFolderMenuItem(String folder) {
        String displayFolder = AppConstants.DEFAULT_FOLDER.equals(folder) ? BUNDLE.getString("index.folder.default") : folder;
        
        String initials = generateInitials(displayFolder);
        String bgColor = getBadgeColor(displayFolder);

        Label badge = new Label(initials);
        badge.getStyleClass().addAll("idea-menu-badge", bgColor);

        Label titleLabel = new Label(displayFolder);
        titleLabel.getStyleClass().add("idea-menu-title");

        HBox projectBox = new HBox(12, badge, titleLabel);
        projectBox.setAlignment(Pos.CENTER_LEFT);
        
        MenuItem folderItem = new MenuItem();
        folderItem.setGraphic(projectBox);
        // MenuItem defaults to hideOnClick=true
        folderItem.getStyleClass().add("idea-menu-item");
        
        folderItem.setOnAction(e -> {
            projectDropdown.setText(displayFolder);
            Label newBadge = new Label(initials);
            newBadge.getStyleClass().addAll("idea-menu-badge", bgColor);
            projectDropdown.setGraphic(newBadge);

            mainController.switchFolder(folder);
            EventBusManager.post(new ShowExplorerViewEvent(
                ShowExplorerViewEvent.ViewType.SESSIONS));
        });
        return folderItem;
    }

    /**
     * 执行 generateInitials 相关的操作逻辑。*/
    private String generateInitials(String name) {
        if (name == null || name.isEmpty()) return "P";
        String[] parts = name.split("[\\s-_]+");
        if (parts.length >= 2) {
            return (parts[0].substring(0, 1) + parts[1].substring(0, 1)).toUpperCase();
        } else if (name.length() >= 2) {
            return name.substring(0, 2).toUpperCase();
        }
        return name.substring(0, 1).toUpperCase();
    }

    /**
     * 获取 BadgeColor 的值。返回 CSS 变量名。*/
    private String getBadgeColor(String name) {
        String[] classes = {"idea-badge-1", "idea-badge-2", "idea-badge-3", "idea-badge-4", "idea-badge-5", "idea-badge-6", "idea-badge-7", "idea-badge-8"};
        int hash = Math.abs(name.hashCode());
        return classes[hash % classes.length];
    }


    /**
     * 触发“新建会话(New Session)”弹窗逻辑。
     * 包括基本信息（Host/Port/User）与高级认证（私钥/密码）的收集。
     */
    @FXML
    protected void onNewSessionClick() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/new-session-dialog.fxml"));
            VBox page = loader.load();
            
            Stage dialogStage = new Stage();
            dialogStage.initModality(Modality.WINDOW_MODAL);
            if (projectDropdown.getScene() != null && projectDropdown.getScene().getWindow() != null) {
                dialogStage.initOwner(projectDropdown.getScene().getWindow());
            }
            
            Scene scene = new Scene(page);
            dialogStage.setScene(scene);
            
            NewSessionDialogController controller = loader.getController();
            String defaultFolder = AppConstants.DEFAULT_FOLDER;
            if (mainController != null && mainController.getTerminalAreaController() != null) {
                defaultFolder = mainController.getTerminalAreaController().getCurrentFolder();
            }
            controller.setDialogStage(dialogStage, BUNDLE, defaultFolder);
            
            dialogStage.showAndWait();
            
            SessionConfig result = controller.getResult();
            if (result != null) {
                List<SessionConfig> sessions = SessionManager.loadSessions();
                sessions.add(result);
                SessionManager.saveSessions(sessions);
                if (mainController != null) {
                    mainController.refreshData();
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /**
     * 点击“设置(Settings)”齿轮图标时触发。
     * 负责弹出系统级配置窗口（如多语言切换等），并处理重启刷新逻辑。
     */
    @FXML
    public void onSettingsClick() {
        Dialog<String[]> dialog = new Dialog<>();
        dialog.setTitle(BUNDLE.getString("index.settings.title"));
        dialog.setHeaderText(BUNDLE.getString("index.settings.header"));

        ButtonType saveButtonType = new ButtonType(BUNDLE.getString("index.settings.btn.save"), ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(saveButtonType, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(20, 150, 10, 10));

        String zhLang = BUNDLE.getString("index.settings.lang.zh");
        String enLang = BUNDLE.getString("index.settings.lang.en");

        ComboBox<String> langComboBox = new ComboBox<>();
        langComboBox.getItems().addAll(zhLang, enLang);
        
        AppConfig config = AppConfigManager.loadConfig();
        if (AppConstants.LANG_EN_US.equals(config.getLanguage()) || "en".equals(config.getLanguage())) {
            langComboBox.getSelectionModel().select(enLang);
        } else {
            langComboBox.getSelectionModel().select(zhLang);
        }

        Map<String, String> themeNameMap = new HashMap<>();
        themeNameMap.put("Light", AppConstants.THEME_LIGHT);
        
        List<ThemeExtensionPoint> themePlugins = 
            AppContext.getPluginManager().getExtensions(ThemeExtensionPoint.class);
        
        for (ThemeExtensionPoint tp : themePlugins) {
            themeNameMap.put(tp.getThemeName(), tp.getThemeId());
        }

        ComboBox<String> themeComboBox = new ComboBox<>();
        themeComboBox.getItems().addAll(themeNameMap.keySet());
        
        String currentThemeName = "Light";
        for (Map.Entry<String, String> entry : themeNameMap.entrySet()) {
            if (entry.getValue().equals(config.getTheme())) {
                currentThemeName = entry.getKey();
                break;
            }
        }
        themeComboBox.getSelectionModel().select(currentThemeName);

        grid.add(new Label(BUNDLE.getString("index.settings.label.language")), 0, 0);
        grid.add(langComboBox, 1, 0);
        grid.add(new Label("Theme:"), 0, 1);
        grid.add(themeComboBox, 1, 1);

        dialog.getDialogPane().setContent(grid);

        dialog.setResultConverter(dialogButton -> {
            if (dialogButton == saveButtonType) {
                return new String[]{langComboBox.getValue(), themeComboBox.getValue()};
            }
            return null;
        });

        Optional<String[]> result = dialog.showAndWait();
        result.ifPresent(arr -> {
            String lang = arr[0];
            String theme = arr[1];
            
            String newLang = lang.contains("English") || lang.equals(enLang) ? AppConstants.LANG_EN_US : AppConstants.LANG_ZH_CN;
            String newThemeId = themeNameMap.get(theme);
            if (newThemeId == null) {
                newThemeId = AppConstants.THEME_LIGHT;
            }
            
            boolean configChanged = false;
            boolean langChanged = false;
            
            if (!newLang.equals(config.getLanguage())) {
                config.setLanguage(newLang);
                langChanged = true;
                configChanged = true;
            }
            
            if (!newThemeId.equals(config.getTheme())) {
                config.setTheme(newThemeId);
                configChanged = true;
                
                // 实时无缝切换主题
                Scene scene = projectDropdown.getScene();
                if (scene != null) {
                    // 先移除所有已知的插件主题 CSS
                    for (ThemeExtensionPoint tp : themePlugins) {
                        URL url = tp.getStylesheetUrl();
                        if (url != null) {
                            scene.getStylesheets().remove(url.toExternalForm());
                        }
                    }
                    
                    // 添加新选中的主题 CSS
                    for (ThemeExtensionPoint tp : themePlugins) {
                        if (tp.getThemeId().equals(newThemeId)) {
                            URL url = tp.getStylesheetUrl();
                            if (url != null) {
                                scene.getStylesheets().add(url.toExternalForm());
                            }
                            break;
                        }
                    }
                }
            }
            
            if (configChanged) {
                AppConfigManager.saveConfig(config);
            }
            
            if (langChanged) {
                Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
                alert.setTitle(BUNDLE.getString("index.settings.title"));
                alert.setHeaderText(null);
                List<SessionConfig> activeSessions = mainController.getTerminalAreaController().getActiveSessionsSnapshot();
                if (!activeSessions.isEmpty()) {
                    alert.setContentText("There are active SSH sessions. Restarting will temporarily disconnect and reconnect them.\n当前有活跃的 SSH 终端，重启将导致它们暂时断开并重新连接，是否继续？");
                } else {
                    alert.setContentText(BUNDLE.getString("index.settings.msg.restart"));
                }
                
                ButtonType restartNowBtn = new ButtonType(BUNDLE.getString("index.settings.btn.restart_now"), ButtonBar.ButtonData.OK_DONE);
                ButtonType laterBtn = new ButtonType(BUNDLE.getString("index.settings.btn.later"), ButtonBar.ButtonData.CANCEL_CLOSE);
                alert.getButtonTypes().setAll(restartNowBtn, laterBtn);
                
                Optional<ButtonType> alertResult = alert.showAndWait();
                if (alertResult.isPresent() && alertResult.get() == restartNowBtn) {
                    if (!activeSessions.isEmpty()) {
                        config.setActiveSessions(activeSessions);
                        AppConfigManager.saveConfig(config);
                    }

                    if (AppConstants.LANG_EN_US.equals(newLang) || "en".equals(newLang)) {
                        Locale.setDefault(Locale.of("en", "US"));
                    } else {
                        Locale.setDefault(Locale.of("zh", "CN"));
                    }
                    ResourceBundle.clearCache();
                    
                    try {
                        TabPane terminalTabPane = mainController.getTerminalAreaController().getTerminalTabPane();
                        for (Tab t : terminalTabPane.getTabs()) {
                            Event.fireEvent(t, new Event(Tab.CLOSED_EVENT));
                        }
                        terminalTabPane.getTabs().clear();
                        
                        Scene scene = MobaxtermFXApplication.createMainScene();
                        Stage stage = (Stage) projectDropdown.getScene().getWindow();
                        stage.setScene(scene);
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                }
            }
        });
    }
}
