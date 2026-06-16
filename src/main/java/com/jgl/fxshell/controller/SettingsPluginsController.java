package com.jgl.fxshell.controller;

import com.jgl.fxshell.core.AppContext;
import javafx.fxml.FXML;
import javafx.scene.control.ListView;
import org.pf4j.PluginWrapper;
import com.jgl.fxshell.config.AppConstants;
import java.util.List;
import com.jgl.fxshell.config.I18nKeys;
import com.jgl.fxshell.utils.I18nUtils;

public class SettingsPluginsController {


    @FXML
    private ListView<String> pluginsListView;

    public void init() {
        List<PluginWrapper> plugins = AppContext.getPluginManager().getPlugins();
        
        if (plugins.isEmpty()) {
            pluginsListView.getItems().add(I18nUtils.getString(I18nKeys.SETTINGS_PLUGINS_EMPTY));
        } else {
            for (PluginWrapper plugin : plugins) {
                pluginsListView.getItems().add(
                    plugin.getDescriptor().getPluginId() + " (v" + plugin.getDescriptor().getVersion() + ")"
                );
            }
        }
    }
}
