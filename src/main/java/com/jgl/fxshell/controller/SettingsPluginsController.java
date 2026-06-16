package com.jgl.fxshell.controller;

import com.jgl.fxshell.core.AppContext;
import javafx.fxml.FXML;
import javafx.scene.control.ListView;
import org.pf4j.PluginWrapper;
import com.jgl.fxshell.config.AppConstants;
import java.util.List;
import java.util.ResourceBundle;

public class SettingsPluginsController {

    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);

    @FXML
    private ListView<String> pluginsListView;

    public void init() {
        List<PluginWrapper> plugins = AppContext.getPluginManager().getPlugins();
        
        if (plugins.isEmpty()) {
            pluginsListView.getItems().add(BUNDLE.getString("settings.plugins.empty"));
        } else {
            for (PluginWrapper plugin : plugins) {
                pluginsListView.getItems().add(
                    plugin.getDescriptor().getPluginId() + " (v" + plugin.getDescriptor().getVersion() + ")"
                );
            }
        }
    }
}
