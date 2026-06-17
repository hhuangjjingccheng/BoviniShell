package com.jgl.fxshell.core;

import com.google.inject.Guice;
import com.google.inject.Injector;
import org.pf4j.DefaultPluginManager;
import org.pf4j.PluginManager;

/**
 * 包含 Guice 注入器和 PF4J 插件管理器的全局应用上下文。
 */
public class AppContext {
    private static Injector injector;
    private static PluginManager pluginManager;

    public static void init() {
        // 初始化 Guice
        injector = Guice.createInjector(new AppModule());
        
        // 初始化 PF4J 插件管理器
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
