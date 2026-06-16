package com.jgl.fxshell.controller;

import com.jgl.fxshell.core.AppContext;
import javafx.fxml.FXML;
import javafx.scene.control.ListView;
import org.pf4j.PluginWrapper;
import java.util.List;

public class SettingsPluginsController {

    @FXML
    private ListView<String> pluginsListView;

    public void init() {
        List<PluginWrapper> plugins = AppContext.getPluginManager().getPlugins();
        
        if (plugins.isEmpty()) {
            pluginsListView.getItems().add("No plugins installed.");
        } else {
            for (PluginWrapper plugin : plugins) {
                pluginsListView.getItems().add(
                    plugin.getDescriptor().getPluginId() + " (v" + plugin.getDescriptor().getVersion() + ")"
                );
            }
        }
    }
}
