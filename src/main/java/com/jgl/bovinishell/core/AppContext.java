package com.jgl.bovinishell.core;

import com.jgl.bovinishell.config.AppConstants;
import com.google.inject.Guice;
import com.google.inject.Injector;
import org.pf4j.DefaultPluginManager;
import org.pf4j.PluginManager;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.io.File;
import com.jgl.bovinishell.config.LocalDataManager;

/**
 * 包含 Guice 注入器和 PF4J 插件管理器的全局应用上下文。
 */
public class AppContext {
    private static Injector injector;
    private static PluginManager pluginManager;

    /**
     * 初始化应用上下文，包括依赖注入和插件管理器。
     */
    public static void init() {
        // 初始化 Guice
        injector = Guice.createInjector(new AppModule());
        
        // 初始化插件目录 (参考 JSON 初始化逻辑)
        File pluginsDir = LocalDataManager.getPluginsDir();
        
        // 初始化 PF4J 插件管理器，使用绝对路径
        pluginManager = new DefaultPluginManager(pluginsDir.toPath());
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

    /**
     * 获取全局 Guice 注入器。
     *
     * @return Guice 注入器实例
     */
    public static Injector getInjector() {
        return injector;
    }

    /**
     * 获取 PF4J 插件管理器。
     *
     * @return 插件管理器实例
     */
    public static PluginManager getPluginManager() {
        return pluginManager;
    }
    
    /**
     * 获取指定类型的服务实例。
     *
     * @param type 服务的 Class 类型
     * @param <T> 服务的泛型类型
     * @return 注入的服务实例
     */
    public static <T> T getService(Class<T> type) {
        return injector.getInstance(type);
    }
    
    /**
     * 关闭应用上下文，停止所有插件。
     */
    public static void shutdown() {
        if (pluginManager != null) {
            pluginManager.stopPlugins();
        }
    }
}
