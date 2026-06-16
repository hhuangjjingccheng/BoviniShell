package com.jgl.fxshell.plugin.theme;

import org.pf4j.Plugin;
import org.pf4j.PluginWrapper;

public class DarkThemePlugin extends Plugin {
    public DarkThemePlugin(PluginWrapper wrapper) {
        super(wrapper);
    }

    @Override
    public void start() {
        System.out.println("DarkThemePlugin.start()");
    }

    @Override
    public void stop() {
        System.out.println("DarkThemePlugin.stop()");
    }
}
