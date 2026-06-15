package com.jgl.mobaxtermfx.config;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.File;
import java.io.IOException;

/**
 * 应用配置管理器，负责加载和保存应用程序的配置状态。
 */
public class AppConfigManager {
    /**
     * 表示 CONFIG_FILE 的字段。
     */
    private static final String CONFIG_FILE = "app_config.json";
    /**
     * 表示 mapper 的字段。
     */
    private static final ObjectMapper mapper = new ObjectMapper();

    /**
     * 执行 loadConfig 相关的操作逻辑。*/
    public static AppConfig loadConfig() {
        File file = new File(CONFIG_FILE);
        if (!file.exists()) {
            return new AppConfig();
        }
        try {
            return mapper.readValue(file, AppConfig.class);
        } catch (IOException e) {
            e.printStackTrace();
            return new AppConfig();
        }
    }

    /**
     * 将当前的应用配置保存至本地磁盘文件。
     * @param config 需要保存的应用配置对象
     */
    public static void saveConfig(AppConfig config) {
        try {
            mapper.writerWithDefaultPrettyPrinter().writeValue(new File(CONFIG_FILE), config);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
