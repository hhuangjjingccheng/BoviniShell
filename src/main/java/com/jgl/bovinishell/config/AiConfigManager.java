package com.jgl.bovinishell.config;

import com.google.gson.reflect.TypeToken;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 服务商配置管理器，负责管理 ai_config.json。
 */
public class AiConfigManager {
    public static final String CONFIG_FILE = "ai_config.json";
    public static final String TEMPLATE_PATH = "/json/ai_config.json";

    /**
     * 加载所有 AI 配置
     *
     * @return 配置 Map (Key: providerName, Value: AiConfig)
     */
    public static Map<String, List<AiConfig>> loadConfigs() {
        return LocalDataManager.loadData(
                CONFIG_FILE,
                TEMPLATE_PATH,
                new TypeToken<Map<String, List<AiConfig>>>() {},
                HashMap::new
        );
    }

    /**
     * 保存所有 AI 配置
     *
     * @param configs 配置 Map
     */
    public static void saveConfigs(Map<String, List<AiConfig>> configs) {
        LocalDataManager.saveData(CONFIG_FILE, configs);
    }
}
