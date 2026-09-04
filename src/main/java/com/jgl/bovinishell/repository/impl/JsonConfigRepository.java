package com.jgl.bovinishell.repository.impl;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.repository.ConfigRepository;

/**
 * 基于 JSON 文件的全局配置仓储实现。
 */
@Singleton
public class JsonConfigRepository implements ConfigRepository {
    private static final String CONFIG_FILE_NAME = "app_config.json";
    private static final String CONFIG_TEMPLATE_PATH = "/json/default_app_config.json";

    private final DataStorageService storageService;

    @Inject
    public JsonConfigRepository(DataStorageService storageService) {
        this.storageService = storageService;
    }

    @Override
    public AppConfig loadConfig() {
        return storageService.loadData(
                CONFIG_FILE_NAME,
                CONFIG_TEMPLATE_PATH,
                AppConfig.class,
                AppConfig::new
        );
    }

    @Override
    public void saveConfig(AppConfig config) {
        storageService.saveData(CONFIG_FILE_NAME, config != null ? config : new AppConfig());
    }
}
