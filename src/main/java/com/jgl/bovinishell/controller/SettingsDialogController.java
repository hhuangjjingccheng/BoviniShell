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
import javafx.scene.control.ComboBox;
import javafx.scene.control.TreeView;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.geometry.Pos;
import javafx.geometry.Insets;
import javafx.beans.value.ChangeListener;
import javafx.stage.Stage;
import com.jgl.bovinishell.utils.SvgUtils;

import java.io.IOException;
import java.net.URI;
import java.awt.Desktop;
import java.util.HashMap;
import java.util.Map;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.utils.ThemeUtils;
import javafx.application.Platform;
import com.jgl.bovinishell.utils.LicenseManager;
import javafx.scene.control.CheckBox;
import javafx.scene.control.TextField;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ButtonBar;
import com.jgl.bovinishell.utils.AppUtils;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;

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

    @FXML
    private HBox headerExtraBox;

    private final Map<String, Node> cachedPages = new HashMap<>();
    private final Map<String, ISettingsPage> cachedControllers = new HashMap<>();
    private String originalThemeId;
    private final BooleanProperty proxyDirty = new SimpleBooleanProperty(false);
    private Runnable saveProxyAction = null;
    private ComboBox<String> osComboBox;

    /**
     * 初始化控制器，设置菜单树和界面。
     */
    public void init() {
        originalThemeId = AppConfigManager.loadConfig().getTheme();
        if (searchIconContainer != null) {
            searchIconContainer.getChildren().add(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/search.svg"), "#8c8c8c", 14.0));
        }

        osComboBox = new ComboBox<>();
        osComboBox.getItems().addAll("Mac", "Windows");
        osComboBox.getStyleClass().add("flat-combo-box");
        osComboBox.getSelectionModel().select("Mac");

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
        TreeItem<String> shortcutsItem = new TreeItem<>(I18nUtils.getString(I18nKeys.SETTINGS_TREE_SHORTCUTS));
        TreeItem<String> aboutItem = new TreeItem<>(I18nUtils.getString(I18nKeys.SETTINGS_TREE_ABOUT));
        TreeItem<String> licenseItem = new TreeItem<>(I18nUtils.getString(I18nKeys.SETTINGS_TREE_LICENSE));

        rootItem.getChildren().addAll(appearanceBehaviorItem, editorItem, pluginsItem, aiItem, shortcutsItem, licenseItem, aboutItem);
        menuTree.setRoot(rootItem);

        // 自定义 TreeCell 工厂：完全接管图标与文本绘制，消除 JavaFX TreeCellSkin 底层不公允布局算法
        // 1. 一级主标题（外观和行为、编辑器、插件、AI 设置等）：文本统一从 X=22px 起始，绝对 100% 水平左对齐！
        // 2. 二级子菜单（外观、系统设置、更新）：文本统一从 X=38px 起始，整齐缩进 16px
        menuTree.setCellFactory(tv -> new TreeCell<String>() {
            private final HBox container = new HBox(6);
            private final StackPane arrowBox = new StackPane();
            private final Region arrowNode = new Region();
            private final Label titleLabel = new Label();
            private TreeItem<String> boundTreeItem;
            private final ChangeListener<Boolean> expandedListener = (obs, oldVal, newVal) -> {
                if (newVal != null) {
                    arrowNode.setRotate(newVal ? 90 : 0);
                }
            };

            {
                container.setAlignment(Pos.CENTER_LEFT);
                arrowBox.setMinWidth(16);
                arrowBox.setPrefWidth(16);
                arrowBox.setMaxWidth(16);
                arrowBox.setAlignment(Pos.CENTER);

                arrowNode.getStyleClass().add("arrow");
                arrowNode.setMinWidth(6);
                arrowNode.setMinHeight(11);
                arrowNode.setPrefWidth(6);
                arrowNode.setPrefHeight(11);
                arrowNode.setMaxWidth(6);
                arrowNode.setMaxHeight(11);

                titleLabel.getStyleClass().add("settings-dialog-title");

                container.getChildren().addAll(arrowBox, titleLabel);

                arrowBox.setOnMouseClicked(e -> {
                    TreeItem<String> item = getTreeItem();
                    if (item != null && !item.isLeaf()) {
                        item.setExpanded(!item.isExpanded());
                        e.consume();
                    }
                });
            }

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                
                // 彻底移除 JavaFX 原生的折叠箭头节点，避免其占用任何不可控的布局空间
                setDisclosureNode(null);

                if (boundTreeItem != null) {
                    boundTreeItem.expandedProperty().removeListener(expandedListener);
                    boundTreeItem = null;
                }

                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(null); // 禁用原生 text
                    titleLabel.setText(item);

                    TreeItem<String> treeItem = getTreeItem();
                    if (treeItem != null) {
                        boundTreeItem = treeItem;
                        if (!treeItem.isLeaf()) {
                            arrowBox.getChildren().setAll(arrowNode);
                            arrowNode.setRotate(treeItem.isExpanded() ? 90 : 0);
                            treeItem.expandedProperty().addListener(expandedListener);
                        } else {
                            arrowBox.getChildren().clear();
                        }

                        // 层级缩进控制
                        // JavaFX 内部强加了固定偏移量，直接用 TranslateX 负数强行拉回到最左侧边缘！
                        container.setTranslateX(-12);

                        if (treeItem.getParent() == tv.getRoot()) {
                            // 一级主标题 (外观和行为、编辑器、插件、AI 设置) -> 文本统一于 X=22px 齐平
                            container.setPadding(new Insets(0, 0, 0, 0));
                        } else {
                            // 二级子菜单 (外观、系统设置、更新) -> 文本统一于 X=38px 缩进
                            container.setPadding(new Insets(0, 0, 0, 16));
                        }
                        setGraphic(container);
                    } else {
                        setGraphic(null);
                    }
                }
            }
        });

        menuTree.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                handleMenuSelection(newVal);
            }
        });
        
        // 默认选中 插件
        // 我们推迟此项选择，以防调用者想要选择特定的菜单。
        // 如果还没有选中任何项，它将被选中。
        Platform.runLater(() -> {
            if (menuTree.getSelectionModel().getSelectedItem() == null) {
                if (LicenseManager.isActivated()) {
                    selectMenu(I18nUtils.getString(I18nKeys.SETTINGS_TREE_PLUGINS));
                } else {
                    selectMenu(I18nUtils.getString(I18nKeys.SETTINGS_TREE_LICENSE));
                }
            }
        });
    }

    /**
     * 选择指定的菜单项。
     *
     * @param itemName 菜单项的名称
     */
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
            ThemeUtils.applyCurrentTheme(alert);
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
        } else if (I18nUtils.getString(I18nKeys.SETTINGS_TREE_SHORTCUTS).equals(itemName)) {
            fxmlFile = "/fxml/settings-shortcuts.fxml";
        } else if (I18nUtils.getString(I18nKeys.SETTINGS_TREE_ABOUT).equals(itemName)) {
            fxmlFile = "/fxml/settings/settings-about.fxml";
        } else if (I18nUtils.getString(I18nKeys.SETTINGS_TREE_LICENSE).equals(itemName)) {
            fxmlFile = "/fxml/settings/settings-license.fxml";
        } else if (I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCEBEHAVIOR).equals(itemName) || 
                   I18nUtils.getString(I18nKeys.SETTINGS_TREE_EDITOR).equals(itemName)) {
            // IDEA 通常显示概览页，但目前我们可以先清空或显示占位符
            contentPane.getChildren().clear();
            contentTitle.setText(itemName);
            if (headerExtraBox != null) headerExtraBox.getChildren().clear();
            return;
        } else {
            return;
        }

        if (headerExtraBox != null) {
            headerExtraBox.getChildren().clear();
            
            if (I18nUtils.getString(I18nKeys.SETTINGS_TREE_SHORTCUTS).equals(itemName)) {
                headerExtraBox.getChildren().add(osComboBox);
                HBox.setMargin(osComboBox, new Insets(0, 0, 0, 0));
            } else if (I18nUtils.getString(I18nKeys.SETTINGS_TREE_AI).equals(itemName)) {
                AppConfig config = AppConfigManager.loadConfig();
                
                boolean[] initialEnabled = {config.getAi_config().getProxy().isEnabled()};
                String[] initialHost = {config.getAi_config().getProxy().getHost()};
                int[] initialPort = {config.getAi_config().getProxy().getPort()};
                
                CheckBox proxyToggle = new CheckBox("开启代理");
                proxyToggle.setId("headerProxyToggle");
                proxyToggle.getStyleClass().add("settings-proxy-toggle");
                proxyToggle.setSelected(initialEnabled[0]);

                TextField proxyInput = new TextField(initialHost[0] + ":" + initialPort[0]);
                proxyInput.setId("headerProxyInput");
                proxyInput.setPrefWidth(125);
                proxyInput.getStyleClass().add("settings-proxy-input");
                proxyInput.disableProperty().bind(proxyToggle.selectedProperty().not());

                Runnable checkProxyDirty = () -> {
                    String[] parts = proxyInput.getText().split(":");
                    boolean enabledChanged = (proxyToggle.isSelected() != initialEnabled[0]);
                    boolean hostChanged = false;
                    boolean portChanged = false;
                    if (parts.length == 2) {
                        hostChanged = !parts[0].trim().equals(initialHost[0]);
                        try {
                            portChanged = (Integer.parseInt(parts[1].trim()) != initialPort[0]);
                        } catch (NumberFormatException ignored) {}
                    }
                    proxyDirty.set(enabledChanged || hostChanged || portChanged);
                    
                    if (proxyDirty.get()) {
                        saveProxyAction = () -> {
                            AppConfig c = AppConfigManager.loadConfig();
                            c.getAi_config().getProxy().setEnabled(proxyToggle.isSelected());
                            initialEnabled[0] = proxyToggle.isSelected();
                            if (parts.length == 2) {
                                c.getAi_config().getProxy().setHost(parts[0].trim());
                                initialHost[0] = parts[0].trim();
                                try {
                                    int port = Integer.parseInt(parts[1].trim());
                                    c.getAi_config().getProxy().setPort(port);
                                    initialPort[0] = port;
                                } catch (NumberFormatException ignored) {}
                            }
                            AppConfigManager.saveConfig(c);
                            proxyDirty.set(false);
                        };
                    } else {
                        saveProxyAction = null;
                    }
                };

                proxyDirty.addListener((obs, oldVal, newVal) -> updateApplyButtonState());

                proxyToggle.selectedProperty().addListener((obs, oldVal, newVal) -> {
                    checkProxyDirty.run();
                });

                proxyInput.focusedProperty().addListener((obs, oldVal, newVal) -> {
                    if (!newVal) checkProxyDirty.run();
                });
                
                proxyInput.setOnAction(e -> {
                    checkProxyDirty.run();
                    headerExtraBox.requestFocus();
                });

                headerExtraBox.getChildren().addAll(proxyToggle, proxyInput);
                HBox.setMargin(proxyToggle, new Insets(0, 5, 0, 0));
                HBox.setMargin(proxyInput, new Insets(0, 0, 0, 0));
            } else if (I18nUtils.getString(I18nKeys.SETTINGS_TREE_LICENSE).equals(itemName)) {
                Button applyBtn = new Button("申请");
                applyBtn.getStyleClass().addAll("flat-btn", "flat-btn-secondary");
                applyBtn.getStyleClass().add("settings-apply-btn");
                applyBtn.setOnAction(e -> {
                    try {
                        Desktop.getDesktop().browse(new URI("http://47.116.42.175:9001/app/device/apply"));
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                });
                headerExtraBox.getChildren().add(applyBtn);
            }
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
                } else if (controller instanceof SettingsShortcutsController) {
                    ((SettingsShortcutsController) controller).init();
                } else if (controller instanceof SettingsAboutController) {
                    ((SettingsAboutController) controller).init();
                } else if (controller instanceof SettingsLicenseController) {
                    ((SettingsLicenseController) controller).init();
                }
                
                if (controller instanceof ISettingsPage) {
                    ISettingsPage pageController = (ISettingsPage) controller;
                    cachedControllers.put(fxmlFile, pageController);
                    pageController.dirtyProperty().addListener((obs, oldVal, newVal) -> updateApplyButtonState());
                }
                
                cachedPages.put(fxmlFile, page);
            }

            if (headerExtraBox != null && "/fxml/settings-plugins.fxml".equals(fxmlFile)) {
                ISettingsPage ctrl = cachedControllers.get(fxmlFile);
                if (ctrl instanceof SettingsPluginsController) {
                    Node headerNode = ((SettingsPluginsController) ctrl).getHeaderNode();
                    if (headerNode != null && !headerExtraBox.getChildren().contains(headerNode)) {
                        headerExtraBox.getChildren().add(headerNode);
                        HBox.setMargin(headerNode, new Insets(0, 0, 0, 20));
                        HBox.setHgrow(headerNode, Priority.ALWAYS);
                    }
                }
            }

            contentPane.getChildren().clear();
            if ("/fxml/settings-plugins.fxml".equals(fxmlFile)) {
                contentPane.getStyleClass().setAll("settings-content-pane-plugins");
            } else {
                contentPane.getStyleClass().setAll("settings-content-pane-default");
            }
            contentPane.getChildren().add(page);
        } catch (IOException e) {
            log.error("Exception occurred: ", e);
        }
    }

    private void updateApplyButtonState() {
        if (btnApply == null) return;
        boolean anyDirty = proxyDirty.get();
        for (ISettingsPage page : cachedControllers.values()) {
            if (page.dirtyProperty().get()) {
                anyDirty = true;
                break;
            }
        }
        btnApply.setDisable(!anyDirty);
    }

    /**
     * 取消所有更改并关闭对话框。
     */
    @FXML
    public void onCancel() {
        for (ISettingsPage page : cachedControllers.values()) {
            page.cancelChanges();
        }
        
        // 如果主题发生变化，则恢复原始主题
        AppConfig config = AppConfigManager.loadConfig();
        if (!originalThemeId.equals(config.getTheme())) {
            config.setTheme(originalThemeId);
            AppConfigManager.saveConfig(config);
            // 不再实时切换，撤销时仅保存配置
        }
        closeDialog();
    }

    /**
     * 应用所有设置的更改。
     */
    @FXML
    public void onApply() {
        for (ISettingsPage page : cachedControllers.values()) {
            page.applyChanges();
        }
        
        if (proxyDirty.get() && saveProxyAction != null) {
            saveProxyAction.run();
        }
        
        // 加载刚刚由各个页面保存的配置
        AppConfig config = AppConfigManager.loadConfig();
        
        if (!originalThemeId.equals(config.getTheme())) {
            Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
            ThemeUtils.applySpecificTheme(alert, originalThemeId);
            alert.setTitle(I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCE));
            alert.setHeaderText(null);
            alert.setContentText("主题设置已保存。\n为了让新主题完全生效，应用需要重启。\n是否立即重启应用？");
            
            ButtonType exitBtn = new ButtonType("立即重启", ButtonBar.ButtonData.OK_DONE);
            ButtonType laterBtn = new ButtonType("稍后", ButtonBar.ButtonData.CANCEL_CLOSE);
            alert.getButtonTypes().setAll(exitBtn, laterBtn);
            
            alert.showAndWait().ifPresent(type -> {
                if (type == exitBtn) {
                    AppUtils.restartApplication();
                }
            });
        }
        
        // 更新 originalThemeId 为当前保存的，这样再次点击取消时就不会回退了
        originalThemeId = config.getTheme();
    }

    /**
     * 确认并应用更改，然后关闭对话框。
     */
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
