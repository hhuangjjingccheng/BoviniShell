package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.model.PluginItem;
import com.jgl.bovinishell.ui.PluginListCell;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.SvgUtils;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.scene.layout.StackPane;
import javafx.scene.input.ScrollEvent;
import org.pf4j.PluginWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.stream.Collectors;

import javafx.stage.FileChooser;
import javafx.scene.Scene;
import javafx.scene.Node;
import javafx.scene.layout.HBox;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.ui.theme.ThemeExtensionPoint;
import com.jgl.bovinishell.utils.ThemeUtils;

/**
 * 插件设置面板的控制器。
 * 负责管理本地已安装插件以及云端市场插件的浏览、搜索与状态切换。
 */
public class SettingsPluginsController implements ISettingsPage {

    private static final Logger log = LoggerFactory.getLogger(SettingsPluginsController.class);

    @FXML private javafx.scene.layout.HBox headerNode;
    @FXML private Button marketplaceTab;
    @FXML private Button installedTab;
    @FXML private Button installDiskBtn;
    @FXML private TextField searchField;
    @FXML private StackPane searchIconContainer;
    @FXML private Button filterBtn;
    @FXML private StackPane filterIconContainer;
    @FXML private ListView<PluginItem> pluginsListView;
    
    @FXML private VBox detailPane;
    @FXML private Label emptyDetailLabel;
    @FXML private VBox detailContent;
    
    @FXML private Label detailName;
    @FXML private Label detailVendor;
    @FXML private Label detailVersion;
    @FXML private Label detailDesc;
    @FXML private Button actionBtn;

    private final ObservableList<PluginItem> allPlugins = FXCollections.observableArrayList();
    private FilteredList<PluginItem> filteredPlugins;
    private boolean isMarketplaceActive = false;
    
    // Pending actions
    private final List<String> pendingInstalls = new ArrayList<>();
    private final Set<String> pendingUninstalls = new HashSet<>();
    private final Set<String> pendingEnables = new HashSet<>();
    private final Set<String> pendingDisables = new HashSet<>();

    public void init() {
        if (headerNode != null && headerNode.getParent() instanceof VBox) {
            ((VBox) headerNode.getParent()).getChildren().remove(headerNode);
        }

        if (searchIconContainer != null) {
            searchIconContainer.getChildren().clear();
            searchIconContainer.getChildren().add(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/search.svg"), "#7f8288", 14.0));
        }

        if (filterIconContainer != null) {
            filterIconContainer.getChildren().clear();
            filterIconContainer.getChildren().add(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/filter.svg"), "#3574f0", 12.0));
        }

        pluginsListView.setCellFactory(listView -> new PluginListCell(this::handlePluginToggle));
        

        
        filteredPlugins = new FilteredList<>(allPlugins, p -> true);
        pluginsListView.setItems(filteredPlugins);
        
        searchField.textProperty().addListener((obs, oldVal, newVal) -> filterList(newVal));
        
        pluginsListView.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> showDetail(newVal));
        
        // 初始状态
        clearDetail();
        selectTab(false); // 默认选中已安装
    }
    
    private void selectTab(boolean isMarketplace) {
        this.isMarketplaceActive = isMarketplace;
        
        javafx.css.PseudoClass selectedClass = javafx.css.PseudoClass.getPseudoClass("selected");
        marketplaceTab.pseudoClassStateChanged(selectedClass, isMarketplace);
        installedTab.pseudoClassStateChanged(selectedClass, !isMarketplace);
        
        loadData();
    }

    @FXML
    private void onMarketplaceTabClick() {
        if (!isMarketplaceActive) {
            selectTab(true);
        }
    }

    @FXML
    private void onInstalledTabClick() {
        if (isMarketplaceActive) {
            selectTab(false);
        }
    }

    private void loadData() {
        allPlugins.clear();
        clearDetail();
        searchField.clear();
        
        if (!isMarketplaceActive) {
            final java.util.Map<String, com.google.gson.JsonObject> pluginConfigs = com.jgl.bovinishell.utils.LicenseManager.isActivated() 
                ? getPluginConfigs() 
                : java.util.Collections.emptyMap();
            List<PluginWrapper> localPlugins = AppContext.getPluginManager().getPlugins();
            List<PluginItem> items = localPlugins.stream()
                .filter(pw -> !pendingUninstalls.contains(pw.getPluginId()))
                .map(pw -> {
                    String id = pw.getPluginId();
                    boolean isEnabled = pw.getPluginState() != org.pf4j.PluginState.DISABLED;
                    if (pendingEnables.contains(id)) isEnabled = true;
                    if (pendingDisables.contains(id)) isEnabled = false;
                    
                    boolean requiresRestart = false;
                    try {
                        java.io.File file = pw.getPluginPath().toFile();
                        if (file.isDirectory()) {
                            java.io.File mf = new java.io.File(file, "META-INF/MANIFEST.MF");
                            if (mf.exists()) {
                                java.util.jar.Manifest manifest = new java.util.jar.Manifest(new java.io.FileInputStream(mf));
                                String attr = manifest.getMainAttributes().getValue("Plugin-Requires-Restart");
                                if ("true".equalsIgnoreCase(attr)) requiresRestart = true;
                            }
                        } else if (file.isFile() && file.getName().endsWith(".jar")) {
                            java.util.jar.JarFile jar = new java.util.jar.JarFile(file);
                            java.util.jar.Manifest manifest = jar.getManifest();
                            if (manifest != null) {
                                String attr = manifest.getMainAttributes().getValue("Plugin-Requires-Restart");
                                if ("true".equalsIgnoreCase(attr)) requiresRestart = true;
                            }
                            jar.close();
                        }
                    } catch (Exception ignored) {}
                    
                    PluginItem item = new PluginItem(
                        id,
                        pw.getDescriptor().getPluginId(),
                        pw.getDescriptor().getVersion().toString(),
                        pw.getDescriptor().getProvider(),
                        pw.getDescriptor().getPluginDescription(),
                        null,
                        true,
                        isEnabled,
                        false
                    );
                    
                    if (pluginConfigs.containsKey(id)) {
                        com.google.gson.JsonObject config = pluginConfigs.get(id);
                        if (config.has("hotPlugSupport")) {
                            item.setHotPlugSupport(config.get("hotPlugSupport").getAsBoolean());
                        }
                        if (config.has("sessionBound")) {
                            item.setSessionBound(config.get("sessionBound").getAsBoolean());
                        }
                    }
                    
                    if (!item.isHotPlugSupport()) {
                        requiresRestart = true;
                    }
                    item.setRequiresRestart(requiresRestart);
                    if (pendingDisables.contains(id)) {
                        item.setDisablePending(true);
                    }
                    return item;
                }).collect(Collectors.toList());
            allPlugins.addAll(items);
        } else {
            try {
                java.net.http.HttpClient client = java.net.http.HttpClient.newBuilder()
                        .connectTimeout(java.time.Duration.ofSeconds(3))
                        .build();
                java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder()
                        .uri(java.net.URI.create("http://47.116.42.175:9000/plugins/market/list"))
                        .timeout(java.time.Duration.ofSeconds(3))
                        .GET()
                        .build();
                java.net.http.HttpResponse<String> response = client.send(request, java.net.http.HttpResponse.BodyHandlers.ofString());
                
                if (response.statusCode() == 200) {
                    com.google.gson.JsonObject root = com.google.gson.JsonParser.parseString(response.body()).getAsJsonObject();
                    if (root.has("code") && root.get("code").getAsInt() == 200) {
                        com.google.gson.JsonArray data = root.getAsJsonArray("data");
                        List<PluginItem> marketItems = new ArrayList<>();
                        for (com.google.gson.JsonElement el : data) {
                            com.google.gson.JsonObject obj = el.getAsJsonObject();
                            String iconPath = obj.has("iconUrl") && !obj.get("iconUrl").isJsonNull() ? obj.get("iconUrl").getAsString() : "";
                            if (iconPath.startsWith("/")) {
                                iconPath = "http://localhost:9000" + iconPath;
                            }
                            PluginItem p = new PluginItem(
                                obj.has("pluginId") ? obj.get("pluginId").getAsString() : "",
                                obj.has("name") ? obj.get("name").getAsString() : "",
                                obj.has("version") && !obj.get("version").isJsonNull() ? obj.get("version").getAsString() : "",
                                obj.has("vendor") && !obj.get("vendor").isJsonNull() ? obj.get("vendor").getAsString() : "",
                                obj.has("description") && !obj.get("description").isJsonNull() ? obj.get("description").getAsString() : "",
                                iconPath,
                                false,
                                false,
                                true
                            );
                            if (obj.has("downloadUrl") && !obj.get("downloadUrl").isJsonNull()) {
                                p.setDownloadUrl(obj.get("downloadUrl").getAsString());
                            }
                            if (obj.has("requiresRestart") && !obj.get("requiresRestart").isJsonNull()) {
                                p.setRequiresRestart(obj.get("requiresRestart").getAsBoolean());
                                p.setHotPlugSupport(!p.isRequiresRestart());
                            }
                            if (obj.has("sessionBound") && !obj.get("sessionBound").isJsonNull()) {
                                p.setSessionBound(obj.get("sessionBound").getAsBoolean());
                            }
                            marketItems.add(p);
                        }
                        allPlugins.addAll(marketItems);
                    } else {
                        log.error("Failed to load market plugins, backend returned error: {}", response.body());
                    }
                } else {
                    log.error("Failed to load market plugins, HTTP status: {}", response.statusCode());
                }
            } catch (java.io.IOException e) {
                log.error("Plugin market request timeout or connection error", e);
                javafx.application.Platform.runLater(() -> {
                    javafx.scene.control.Alert alert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR);
                    com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
                    alert.setTitle("请求超时");
                    alert.setHeaderText(null);
                    alert.setContentText("接口请求超时或无法连接（超过3秒），请检查网络！");
                    alert.showAndWait();
                });
            } catch (Exception e) {
                log.error("Exception loading market plugins", e);
            }
        }
    }

    private void filterList(String query) {
        if (query == null || query.trim().isEmpty()) {
            filteredPlugins.setPredicate(p -> true);
        } else {
            String lowerCaseFilter = query.toLowerCase();
            filteredPlugins.setPredicate(p -> 
                (p.getName() != null && p.getName().toLowerCase().contains(lowerCaseFilter)) ||
                (p.getDescription() != null && p.getDescription().toLowerCase().contains(lowerCaseFilter))
            );
        }
        if (filteredPlugins.isEmpty()) {
            clearDetail();
        } else {
            pluginsListView.getSelectionModel().selectFirst();
        }
    }

    private void showDetail(PluginItem item) {
        if (item == null) {
            clearDetail();
            return;
        }
        
        emptyDetailLabel.setVisible(false);
        emptyDetailLabel.setManaged(false);
        detailContent.setVisible(true);
        detailContent.setManaged(true);
        
        detailName.setText(item.getName());
        detailVendor.setText(I18nUtils.getString(I18nKeys.SETTINGS_PLUGINS_VENDOR) + (item.getVendor() != null ? item.getVendor() : "Unknown"));
        detailVersion.setText(I18nUtils.getString(I18nKeys.SETTINGS_PLUGINS_VERSION) + item.getVersion());
        detailDesc.setText(item.getDescription());
        
        setupActionButton(item);
    }
    
    private void handlePluginToggle(PluginItem item) {
        boolean willEnable = !item.isEnabled();
        if (willEnable) {
            pendingDisables.remove(item.getId());
            pendingEnables.add(item.getId());
        } else {
            pendingEnables.remove(item.getId());
            pendingDisables.add(item.getId());
        }
        item.setEnabled(willEnable);
        updateDirtyState();
        
        if (pluginsListView.getSelectionModel().getSelectedItem() == item) {
            setupActionButton(item);
        }
    }

    private void setupActionButton(PluginItem item) {
        actionBtn.setOnAction(null);
        
        if (item.isUninstallPending()) {
            actionBtn.setText("Restart to Uninstall");
            actionBtn.setDisable(true);
            return;
        }
        
        if (item.isDisablePending() && item.isRequiresRestart()) {
            actionBtn.setText("Restart to Apply");
            actionBtn.setDisable(true);
            return;
        }
        
        actionBtn.setDisable(false);
        
        if (!item.isInstalled()) {
            actionBtn.setText(I18nUtils.getString(I18nKeys.SETTINGS_PLUGINS_BTN_INSTALL));
            actionBtn.getStyleClass().setAll("button", "plugin-action-btn", "plugin-install-btn");
            actionBtn.setOnAction(e -> {
                if (isMarketplaceActive && item.getDownloadUrl() != null && !item.getDownloadUrl().isEmpty()) {
                    downloadAndInstallMarketPlugin(item);
                } else {
                    item.setInstalled(true);
                    item.setEnabled(true);
                    setupActionButton(item);
                    pluginsListView.refresh();
                }
            });
        } else {
            actionBtn.setText(I18nUtils.getString(I18nKeys.SETTINGS_PLUGINS_BTN_UNINSTALL));
            actionBtn.getStyleClass().setAll("button", "plugin-action-btn", "plugin-uninstall-btn");
            actionBtn.setOnAction(e -> handleUninstall(item));
        }
    }

    private void downloadAndInstallMarketPlugin(PluginItem item) {
        actionBtn.setDisable(true);
        actionBtn.setText("Downloading...");
        new Thread(() -> {
            try {
                Path pluginsDir = com.jgl.bovinishell.config.LocalDataManager.getPluginsDir().toPath();
                
                String fileName = item.getId() + "-" + item.getVersion() + ".jar";
                if (item.getDownloadUrl().endsWith(".zip")) {
                    fileName = item.getId() + "-" + item.getVersion() + ".zip";
                }
                
                Path targetPath = pluginsDir.resolve(fileName);
                try (java.io.InputStream in = new java.net.URL(item.getDownloadUrl()).openStream()) {
                    Files.copy(in, targetPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                
                javafx.application.Platform.runLater(() -> {
                    String pluginId = AppContext.installPlugin(targetPath);
                    if (pluginId != null) {
                        log.info("成功从市场安装插件: {}", pluginId);
                        pendingInstalls.add(pluginId);
                        pendingEnables.add(pluginId);
                        pendingDisables.remove(pluginId);
                        pendingUninstalls.remove(pluginId);
                        updateDirtyState();
                        
                        item.setInstalled(true);
                        item.setEnabled(true);
                        setupActionButton(item);
                        pluginsListView.refresh();
                    } else {
                        actionBtn.setDisable(false);
                        actionBtn.setText(I18nUtils.getString(I18nKeys.SETTINGS_PLUGINS_BTN_INSTALL));
                        Alert alert = new Alert(Alert.AlertType.ERROR);
                        com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
                        alert.setTitle("Install Failed");
                        alert.setHeaderText(null);
                        alert.setContentText("Failed to install plugin from marketplace.");
                        alert.showAndWait();
                    }
                });
            } catch (Exception ex) {
                log.error("Failed to download plugin", ex);
                javafx.application.Platform.runLater(() -> {
                    actionBtn.setDisable(false);
                    actionBtn.setText(I18nUtils.getString(I18nKeys.SETTINGS_PLUGINS_BTN_INSTALL));
                    Alert alert = new Alert(Alert.AlertType.ERROR);
                    com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
                    alert.setTitle("Download Failed");
                    alert.setHeaderText(null);
                    alert.setContentText("Failed to download plugin: " + ex.getMessage());
                    alert.showAndWait();
                });
            }
        }).start();
    }

    private void handleUninstall(PluginItem item) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        com.jgl.bovinishell.utils.ThemeUtils.applyCurrentTheme(alert);
        alert.setTitle("Uninstall Plugin?");
        alert.setHeaderText(null);
        alert.setContentText("Are you sure you want to uninstall the plugin '" + item.getName() + "'?");
        
        if (pluginsListView != null && pluginsListView.getScene() != null) {
            alert.getDialogPane().getStylesheets().addAll(pluginsListView.getScene().getStylesheets());
        }
        
        ButtonType btnYes = new ButtonType("Yes", ButtonBar.ButtonData.OK_DONE);
        ButtonType btnNo = new ButtonType("No", ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(btnNo, btnYes);
        
        alert.showAndWait().ifPresent(type -> {
            if (type == btnYes) {
                pendingUninstalls.add(item.getId());
                pendingEnables.remove(item.getId());
                pendingDisables.remove(item.getId());
                pendingInstalls.remove(item.getId());
                
                item.setUninstallPending(true);
                updateDirtyState();
                
                if (pluginsListView.getSelectionModel().getSelectedItem() == item) {
                    setupActionButton(item);
                }
                pluginsListView.refresh();
            }
        });
    }

    private void clearDetail() {
        detailContent.setVisible(false);
        detailContent.setManaged(false);
        emptyDetailLabel.setVisible(true);
        emptyDetailLabel.setManaged(true);
    }
    
    private void verifyAndFallbackTheme() {
        AppConfig config = AppConfigManager.loadConfig();
        String currentTheme = config.getTheme();
        
        if (AppConstants.THEME_LIGHT.equals(currentTheme) || AppConstants.THEME_DARK.equals(currentTheme)) {
            return;
        }
        
        boolean themeExists = false;
        List<ThemeExtensionPoint> themes = AppContext.getPluginManager().getExtensions(ThemeExtensionPoint.class);
        for (ThemeExtensionPoint tp : themes) {
            if (tp.getThemeId().equals(currentTheme)) {
                themeExists = true;
                break;
            }
        }
        
        if (!themeExists) {
            config.setTheme(AppConstants.THEME_LIGHT);
            AppConfigManager.saveConfig(config);
            log.info("Active theme plugin disabled or uninstalled, falling back to original THEME_LIGHT on next restart");
        }
    }
    
    @FXML
    private void handleInstallFromDisk() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle(I18nUtils.getString(I18nKeys.SETTINGS_PLUGINS_BTN_INSTALL_FROM_DISK));
        fileChooser.getExtensionFilters().addAll(
            new FileChooser.ExtensionFilter("Plugin Archives", "*.jar", "*.zip"),
            new FileChooser.ExtensionFilter("All Files", "*.*")
        );
        
        File selectedFile = fileChooser.showOpenDialog(marketplaceTab.getScene().getWindow());
        if (selectedFile != null) {
            try {
                Path pluginsDir = com.jgl.bovinishell.config.LocalDataManager.getPluginsDir().toPath();
                
                Path targetPath = pluginsDir.resolve(selectedFile.getName());
                Files.copy(selectedFile.toPath(), targetPath, StandardCopyOption.REPLACE_EXISTING);
                
                String pluginId = AppContext.installPlugin(targetPath);
                if (pluginId != null) {
                    log.info("成功安装插件: {}", pluginId);
                    pendingInstalls.add(pluginId);
                    pendingEnables.add(pluginId);
                    pendingDisables.remove(pluginId);
                    pendingUninstalls.remove(pluginId);
                    updateDirtyState();
                    
                    selectTab(false);
                    loadData();
                } else {
                    log.warn("无法加载插件，可能缺少 plugin.properties 描述文件: {}", selectedFile.getName());
                }
            } catch (Exception e) {
                log.error("安装插件失败", e);
            }
        }
    }

    @Override
    public void applyChanges() {
        boolean themeChanged = false;
        
        // 1. Process uninstalls
        for (String id : pendingUninstalls) {
            try {
                AppContext.getPluginManager().deletePlugin(id);
            } catch (Exception e) {
                log.error("Failed to delete plugin: {}", id, e);
            }
        }
        
        // 2. Process disables
        for (String id : pendingDisables) {
            AppContext.getPluginManager().disablePlugin(id);
            AppContext.getPluginManager().stopPlugin(id);
        }
        
        // 3. Process enables (and newly installed which are also marked for enable)
        for (String id : pendingEnables) {
            AppContext.getPluginManager().enablePlugin(id);
            AppContext.getPluginManager().startPlugin(id);
            
            List<ThemeExtensionPoint> themes = AppContext.getPluginManager().getExtensions(ThemeExtensionPoint.class, id);
            if (!themes.isEmpty()) {
                ThemeExtensionPoint tp = themes.get(0);
                AppConfig config = AppConfigManager.loadConfig();
                config.setTheme(tp.getThemeId());
                AppConfigManager.saveConfig(config);
                log.info("已自动设置新启用的主题: {}，等待重启生效", tp.getThemeName());
                themeChanged = true;
            }
        }
        
        // 4. Verify Theme fallback
        if (!themeChanged) {
            verifyAndFallbackTheme();
        }
        
        // 5. Clear queues
        pendingInstalls.clear();
        pendingUninstalls.clear();
        pendingEnables.clear();
        pendingDisables.clear();
        updateDirtyState();
        
        loadData();
    }

    @Override
    public void cancelChanges() {
        // If we installed new plugins but canceled, we should delete them
        for (String id : pendingInstalls) {
            try {
                AppContext.getPluginManager().deletePlugin(id);
            } catch (Exception e) {
                log.error("Failed to delete newly installed plugin on cancel: {}", id, e);
            }
        }
        
        pendingInstalls.clear();
        pendingUninstalls.clear();
        pendingEnables.clear();
        pendingDisables.clear();
        updateDirtyState();
        
        loadData();
    }
    
    private final javafx.beans.property.BooleanProperty dirty = new javafx.beans.property.SimpleBooleanProperty(false);
    
    private void updateDirtyState() {
        dirty.set(!pendingEnables.isEmpty() || !pendingDisables.isEmpty() || !pendingInstalls.isEmpty() || !pendingUninstalls.isEmpty());
    }

    @Override
    public javafx.beans.property.BooleanProperty dirtyProperty() {
        return dirty;
    }
    public Node getHeaderNode() {
        return headerNode;
    }

    private java.util.Map<String, com.google.gson.JsonObject> getPluginConfigs() {
        java.util.Map<String, com.google.gson.JsonObject> map = new java.util.HashMap<>();
        try (java.io.InputStream is = getClass().getResourceAsStream("/json/plugins.json")) {
            if (is != null) {
                String json = new String(is.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                com.google.gson.JsonArray arr = com.google.gson.JsonParser.parseString(json).getAsJsonArray();
                for (com.google.gson.JsonElement el : arr) {
                    com.google.gson.JsonObject obj = el.getAsJsonObject();
                    if (obj.has("pluginName")) {
                        map.put(obj.get("pluginName").getAsString(), obj);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to load plugins.json for metadata", e);
        }
        return map;
    }
}
