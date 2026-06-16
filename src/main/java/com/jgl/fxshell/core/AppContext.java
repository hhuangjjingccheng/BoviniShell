package com.jgl.fxshell.core;

import com.google.inject.Guice;
import com.google.inject.Injector;
import org.pf4j.DefaultPluginManager;
import org.pf4j.PluginManager;

/**
 * Global application context holding the Guice Injector and PF4J PluginManager.
 */
public class AppContext {
    private static Injector injector;
    private static PluginManager pluginManager;

    public static void init() {
        // Initialize Guice
        injector = Guice.createInjector(new AppModule());
        
        // Initialize PF4J Plugin Manager
        pluginManager = new DefaultPluginManager();
        pluginManager.loadPlugins();
        pluginManager.startPlugins();
    }

    public static Injector getInjector() {
        return injector;
    }

    public static PluginManager getPluginManager() {
        return pluginManager;
    }
    
    public static <T> T getService(Class<T> type) {
        return injector.getInstance(type);
    }
    
    public static void shutdown() {
        if (pluginManager != null) {
            pluginManager.stopPlugins();
        }
    }
}
