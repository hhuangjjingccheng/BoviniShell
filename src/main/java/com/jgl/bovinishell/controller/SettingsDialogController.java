package com.jgl.bovinishell.controller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.jgl.bovinishell.config.AppConstants;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.Region;
import javafx.stage.Stage;
import com.jgl.bovinishell.utils.SvgUtils;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.utils.ThemeUtils;

/**
 * 主设置对话框的控制器。
 * 处理左侧导航 (TreeView) 并动态加载右侧内容。
 */
public class SettingsDialogController {
    private static final Logger log = LoggerFactory.getLogger(SettingsDialogController.class);


    @FXML
    private TreeView<String> menuTree;

    @FXML
    private StackPane contentPane;

    @FXML
    private Label contentTitle;

    @FXML
    private StackPane searchIconContainer;

    @FXML
    private Button btnApply;

    private final Map<String, Node> cachedPages = new HashMap<>();
    private final Map<String, ISettingsPage> cachedControllers = new HashMap<>();
    private String originalThemeId;

    public void init() {
        originalThemeId = AppConfigManager.loadConfig().getTheme();
        if (searchIconContainer != null) {
            searchIconContainer.getChildren().add(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/search.svg"), "#8c8c8c", 14.0));
        }

        // 初始化 TreeView 结构
        TreeItem<String> rootItem = new TreeItem<>("Root");

        TreeItem<String> appearanceBehaviorItem = new TreeItem<>(I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCEBEHAVIOR));
        appearanceBehaviorItem.setExpanded(true);
        appearanceBehaviorItem.getChildren().add(new TreeItem<>(I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCE)));
        appearanceBehaviorItem.getChildren().add(new TreeItem<>(I18nUtils.getString(I18nKeys.SETTINGS_TREE_SYSTEMSETTINGS)));
        appearanceBehaviorItem.getChildren().add(new TreeItem<>(I18nUtils.getString(I18nKeys.SETTINGS_TREE_UPDATES)));

        TreeItem<String> editorItem = new TreeItem<>(I18nUtils.getString(I18nKeys.SETTINGS_TREE_EDITOR));
        TreeItem<String> pluginsItem = new TreeItem<>(I18nUtils.getString(I18nKeys.SETTINGS_TREE_PLUGINS));
        TreeItem<String> aiItem = new TreeItem<>(I18nUtils.getString(I18nKeys.SETTINGS_TREE_AI));

        rootItem.getChildren().addAll(appearanceBehaviorItem, editorItem, pluginsItem, aiItem);
        menuTree.setRoot(rootItem);

        // 如有需要自定义 TreeCell 样式（默认使用基础字符串显示）
        
        menuTree.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                handleMenuSelection(newVal);
            }
        });
        
        // 默认选中 外观与行为 -> 外观
        // 我们推迟此项选择，以防调用者想要选择特定的菜单。
        // 如果还没有选中任何项，它将被选中。
    }

    public void selectMenu(String itemName) {
        selectTreeItem(menuTree.getRoot(), itemName);
    }

    private boolean selectTreeItem(TreeItem<String> current, String targetName) {
        if (targetName.equals(current.getValue())) {
            menuTree.getSelectionModel().select(current);
            return true;
        }
        for (TreeItem<String> child : current.getChildren()) {
            if (selectTreeItem(child, targetName)) {
                return true;
            }
        }
        return false;
    }

    private void handleMenuSelection(TreeItem<String> item) {
        String itemName = item.getValue();
        
        if (I18nUtils.getString(I18nKeys.SETTINGS_TREE_UPDATES).equals(itemName)) {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
            alert.setTitle(I18nUtils.getString(I18nKeys.MORE_MENU_UPDATE_CHECK_TITLE));
            alert.setHeaderText(null);
            alert.setContentText(I18nUtils.getString(I18nKeys.MORE_MENU_UPDATE_CHECK_CONTENT));
            alert.showAndWait();
            return;
        }

        String fxmlFile = "";
        String title = itemName;

        if (I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCE).equals(itemName)) {
            fxmlFile = "/fxml/settings-themes.fxml";
        } else if (I18nUtils.getString(I18nKeys.SETTINGS_TREE_SYSTEMSETTINGS).equals(itemName)) {
            fxmlFile = "/fxml/settings-general.fxml";
        } else if (I18nUtils.getString(I18nKeys.SETTINGS_TREE_PLUGINS).equals(itemName)) {
            fxmlFile = "/fxml/settings-plugins.fxml";
        } else if (I18nUtils.getString(I18nKeys.SETTINGS_TREE_AI).equals(itemName)) {
            fxmlFile = "/fxml/settings-ai.fxml";
        } else if (I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCEBEHAVIOR).equals(itemName) || 
                   I18nUtils.getString(I18nKeys.SETTINGS_TREE_EDITOR).equals(itemName)) {
            // IDEA 通常显示概览页，但目前我们可以先清空或显示占位符
            contentPane.getChildren().clear();
            contentTitle.setText(itemName);
            return;
        } else {
            return;
        }

        contentTitle.setText(title);
        loadPage(fxmlFile);
    }

    private void loadPage(String fxmlFile) {
        try {
            Node page = cachedPages.get(fxmlFile);
            if (page == null) {
                FXMLLoader loader = new FXMLLoader(getClass().getResource(fxmlFile));
                loader.setResources(I18nUtils.getBundle());
                page = loader.load();
                
                // 如有需要，初始化控制器
                Object controller = loader.getController();
                if (controller instanceof SettingsGeneralController) {
                    ((SettingsGeneralController) controller).init();
                } else if (controller instanceof SettingsThemesController) {
                    ((SettingsThemesController) controller).init();
                } else if (controller instanceof SettingsPluginsController) {
                    ((SettingsPluginsController) controller).init();
                } else if (controller instanceof SettingsAiController) {
                    ((SettingsAiController) controller).init();
                }
                
                if (controller instanceof ISettingsPage) {
                    ISettingsPage pageController = (ISettingsPage) controller;
                    cachedControllers.put(fxmlFile, pageController);
                    pageController.dirtyProperty().addListener((obs, oldVal, newVal) -> updateApplyButtonState());
                }
                
                cachedPages.put(fxmlFile, page);
            }

            contentPane.getChildren().clear();
            contentPane.getChildren().add(page);
        } catch (IOException e) {
            log.error("Exception occurred: ", e);
        }
    }

    private void updateApplyButtonState() {
        if (btnApply == null) return;
        boolean anyDirty = false;
        for (ISettingsPage page : cachedControllers.values()) {
            if (page.dirtyProperty().get()) {
                anyDirty = true;
                break;
            }
        }
        btnApply.setDisable(!anyDirty);
    }

    @FXML
    public void onCancel() {
        for (ISettingsPage page : cachedControllers.values()) {
            page.cancelChanges();
        }
        
        // Revert to original theme if it was changed
        AppConfig config = AppConfigManager.loadConfig();
        if (!originalThemeId.equals(config.getTheme())) {
            config.setTheme(originalThemeId);
            AppConfigManager.saveConfig(config);
            // 不再实时切换，撤销时仅保存配置
        }
        closeDialog();
    }

    @FXML
    public void onApply() {
        for (ISettingsPage page : cachedControllers.values()) {
            page.applyChanges();
        }
        
        AppConfig config = AppConfigManager.loadConfig(); // Load the config that was just saved by individual pages
        
        if (!originalThemeId.equals(config.getTheme())) {
            Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
            com.jgl.bovinishell.utils.ThemeUtils.applySpecificTheme(alert, originalThemeId);
            alert.setTitle(I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCE));
            alert.setHeaderText(null);
            alert.setContentText("主题设置已保存。\n为了让新主题完全生效，应用需要重启。\n是否立即重启应用？");
            
            javafx.scene.control.ButtonType exitBtn = new javafx.scene.control.ButtonType("立即重启", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
            javafx.scene.control.ButtonType laterBtn = new javafx.scene.control.ButtonType("稍后", javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
            alert.getButtonTypes().setAll(exitBtn, laterBtn);
            
            alert.showAndWait().ifPresent(type -> {
                if (type == exitBtn) {
                    com.jgl.bovinishell.utils.AppUtils.restartApplication();
                }
            });
        }
        
        // 更新 originalThemeId 为当前保存的，这样再次点击取消时就不会回退了
        originalThemeId = config.getTheme();
    }

    @FXML
    public void onOk() {
        onApply();
        closeDialog();
    }

    private void closeDialog() {
        Stage stage = (Stage) menuTree.getScene().getWindow();
        stage.close();
    }
}
