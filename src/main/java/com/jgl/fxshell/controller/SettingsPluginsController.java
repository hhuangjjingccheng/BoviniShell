package com.jgl.fxshell.controller;

import com.jgl.fxshell.core.AppContext;
import com.jgl.fxshell.model.PluginItem;
import com.jgl.fxshell.plugin.MockPluginMarketService;
import com.jgl.fxshell.ui.PluginListCell;
import com.jgl.fxshell.config.I18nKeys;
import com.jgl.fxshell.utils.I18nUtils;
import com.jgl.fxshell.utils.SvgUtils;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import org.pf4j.PluginWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 插件设置面板的控制器。
 * 负责管理本地已安装插件以及云端市场插件的浏览、搜索与状态切换。
 */
public class SettingsPluginsController {

    private static final Logger log = LoggerFactory.getLogger(SettingsPluginsController.class);

    @FXML private ToggleButton marketplaceTab;
    @FXML private ToggleButton installedTab;
    @FXML private TextField searchField;
    @FXML private ListView<PluginItem> pluginsListView;
    
    @FXML private VBox detailPane;
    @FXML private Label emptyDetailLabel;
    @FXML private VBox detailContent;
    
    @FXML private Label detailIcon;
    @FXML private Label detailName;
    @FXML private Label detailVendor;
    @FXML private Label detailVersion;
    @FXML private Label detailDesc;
    @FXML private Button actionBtn;

    private final ObservableList<PluginItem> allPlugins = FXCollections.observableArrayList();
    private FilteredList<PluginItem> filteredPlugins;
    private ToggleGroup tabGroup;

    public void init() {
        tabGroup = new ToggleGroup();
        marketplaceTab.setToggleGroup(tabGroup);
        installedTab.setToggleGroup(tabGroup);
        
        pluginsListView.setCellFactory(listView -> new PluginListCell());
        
        filteredPlugins = new FilteredList<>(allPlugins, p -> true);
        pluginsListView.setItems(filteredPlugins);
        
        // Listeners
        tabGroup.selectedToggleProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal == null) {
                oldVal.setSelected(true); // Prevent unselecting both
                return;
            }
            loadData();
        });
        
        searchField.textProperty().addListener((obs, oldVal, newVal) -> filterList(newVal));
        
        pluginsListView.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> showDetail(newVal));
        
        // Initial State
        clearDetail();
        installedTab.setSelected(true);
    }

    private void loadData() {
        allPlugins.clear();
        clearDetail();
        searchField.clear();
        
        if (installedTab.isSelected()) {
            List<PluginWrapper> localPlugins = AppContext.getPluginManager().getPlugins();
            List<PluginItem> items = localPlugins.stream().map(pw -> new PluginItem(
                    pw.getPluginId(),
                    pw.getDescriptor().getPluginId(),
                    pw.getDescriptor().getVersion().toString(),
                    pw.getDescriptor().getProvider(),
                    pw.getDescriptor().getPluginDescription(),
                    null,
                    true,
                    true,
                    false
            )).collect(Collectors.toList());
            allPlugins.addAll(items);
        } else {
            allPlugins.addAll(MockPluginMarketService.getMarketPlugins());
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
        
        try {
            if (item.getIconPath() != null && !item.getIconPath().isEmpty()) {
                detailIcon.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg(item.getIconPath()), "#CCCCCC", 48.0));
            } else {
                detailIcon.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/app.svg"), "#CCCCCC", 48.0));
            }
        } catch (Exception e) {
            log.warn("渲染插件详情图标失败, 插件名称: {}", item.getName(), e);
            detailIcon.setGraphic(null);
        }
        
        setupActionButton(item);
    }
    
    private void setupActionButton(PluginItem item) {
        actionBtn.setOnAction(null);
        if (!item.isInstalled()) {
            actionBtn.setText(I18nUtils.getString(I18nKeys.SETTINGS_PLUGINS_BTN_INSTALL));
            actionBtn.getStyleClass().setAll("button", "plugin-action-button", "plugin-install-btn");
            actionBtn.setOnAction(e -> {
                item.setInstalled(true);
                item.setEnabled(true);
                setupActionButton(item);
                pluginsListView.refresh();
            });
        } else {
            if (item.isEnabled()) {
                actionBtn.setText(I18nUtils.getString(I18nKeys.SETTINGS_PLUGINS_BTN_DISABLE));
                actionBtn.getStyleClass().setAll("button", "plugin-action-button", "plugin-disable-btn");
                actionBtn.setOnAction(e -> {
                    item.setEnabled(false);
                    setupActionButton(item);
                    pluginsListView.refresh();
                });
            } else {
                actionBtn.setText(I18nUtils.getString(I18nKeys.SETTINGS_PLUGINS_BTN_ENABLE));
                actionBtn.getStyleClass().setAll("button", "plugin-action-button", "plugin-enable-btn");
                actionBtn.setOnAction(e -> {
                    item.setEnabled(true);
                    setupActionButton(item);
                    pluginsListView.refresh();
                });
            }
        }
    }

    private void clearDetail() {
        detailContent.setVisible(false);
        detailContent.setManaged(false);
        emptyDetailLabel.setVisible(true);
        emptyDetailLabel.setManaged(true);
    }
}
