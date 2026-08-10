package com.jgl.bovinishell.core;

import com.jgl.bovinishell.config.AppConstants;
import com.google.inject.Guice;
import com.google.inject.Injector;
import org.pf4j.DefaultPluginManager;
import org.pf4j.PluginManager;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 包含 Guice 注入器和 PF4J 插件管理器的全局应用上下文。
 */
public class AppContext {
    private static Injector injector;
    private static PluginManager pluginManager;

    public static void init() {
        // 初始化 Guice
        injector = Guice.createInjector(new AppModule());
        
        // 初始化插件目录 (参考 JSON 初始化逻辑)
        java.io.File pluginsDir = new java.io.File(AppConstants.PLUGINS_DIR);
        if (!pluginsDir.exists()) {
            pluginsDir.mkdirs();
        }
        
        // 初始化 PF4J 插件管理器，使用绝对路径
        pluginManager = new DefaultPluginManager(Paths.get(AppConstants.PLUGINS_DIR));
        pluginManager.loadPlugins();
        pluginManager.startPlugins();
    }
    
    /**
     * 动态安装并启动插件
     *
     * @param pluginPath 插件 JAR 包的绝对路径
     * @return 安装成功的插件 ID
     */
    public static String installPlugin(Path pluginPath) {
        String pluginId = pluginManager.loadPlugin(pluginPath);
        if (pluginId != null) {
            pluginManager.startPlugin(pluginId);
        }
        return pluginId;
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
