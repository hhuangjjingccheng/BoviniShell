package com.jgl.mobaxtermfx.config;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.File;
import java.io.IOException;

public class AppConfigManager {
    private static final String CONFIG_FILE = "app_config.json";
    private static final ObjectMapper mapper = new ObjectMapper();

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

    public static void saveConfig(AppConfig config) {
        try {
            mapper.writerWithDefaultPrettyPrinter().writeValue(new File(CONFIG_FILE), config);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
