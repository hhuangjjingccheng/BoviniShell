package com.jgl.fxshell.config;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.File;
import java.io.IOException;

/**
 * 应用配置管理器，负责加载和保存应用程序的配置状态。
 */
public class AppConfigManager {
    // 最终的配置文件绝对路径
    public static final String CONFIG_FILE = AppConstants.APP_DATA_DIR + File.separator + "app_config.json";

    /**
     * 加载应用配置
     */
    public static AppConfig loadConfig() {
        return LocalDataManager.loadData(
                "app_config.json",
                "/json/default_app_config.json",
                AppConfig.class,
                AppConfig::new
        );
    }

    /**
     * 将当前的应用配置保存至本地磁盘文件。
     * @param config 需要保存的应用配置对象
     */
    public static void saveConfig(AppConfig config) {
        LocalDataManager.saveData("app_config.json", config);
    }
}
