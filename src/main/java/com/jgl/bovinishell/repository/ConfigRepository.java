package com.jgl.bovinishell.repository;

import com.jgl.bovinishell.config.AppConfig;

/**
 * 全局应用配置仓储接口。
 */
public interface ConfigRepository {

    /**
     * 读取全局应用配置，若无则返回带有默认值的配置对象。
     */
    AppConfig loadConfig();

    /**
     * 持久化保存全局应用配置。
     *
     * @param config 应用配置对象
     */
    void saveConfig(AppConfig config);

    /**
     * 重新加载配置并强制刷新内存缓存。
     *
     * @return 刷新后的应用配置对象
     */
    default AppConfig reloadConfig() {
        return loadConfig();
    }
}
