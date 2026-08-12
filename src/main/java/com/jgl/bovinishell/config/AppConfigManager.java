package com.jgl.bovinishell.config;

import java.io.File;

/**
 * 应用配置管理器，负责加载和保存应用程序的配置状态。
 */
public class AppConfigManager {
    /**
     * 最终的配置文件绝对路径。
     */
    public static final String CONFIG_FILE = AppConstants.APP_DATA_DIR + File.separator + "app_config.json";

    /**
     * 加载应用配置。
     * 从本地文件中读取配置文件；如果文件不存在或解析失败，则返回默认创建的新配置。
     *
     * @return 当前的应用配置对象
     */
    public static AppConfig loadConfig() {
        return LocalDataManager.loadData(
                "app_config.json",
                "/json/app_config.json",
                AppConfig.class,
                AppConfig::new
        );
    }

    /**
     * 将当前的应用配置保存至本地磁盘文件。
     *
     * @param config 需要保存的应用配置对象
     */
    public static void saveConfig(AppConfig config) {
        LocalDataManager.saveData("app_config.json", config);
    }
}
