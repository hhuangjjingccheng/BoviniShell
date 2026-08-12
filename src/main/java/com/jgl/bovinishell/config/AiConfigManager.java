package com.jgl.bovinishell.config;

import com.google.gson.reflect.TypeToken;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 服务商配置管理器，负责管理 ai_config.json。
 */
public class AiConfigManager {
    /** AI 配置文件名称 */
    public static final String CONFIG_FILE = "ai_config.json";
    
    /** AI 配置模板文件路径 */
    public static final String TEMPLATE_PATH = "/json/ai_config.json";

    /**
     * 加载所有 AI 配置。
     *
     * @return 配置映射（键：提供商名称，值：AI 配置列表）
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
     * 保存所有 AI 配置。
     *
     * @param configs 配置映射（键：提供商名称，值：AI 配置列表）
     */
    public static void saveConfigs(Map<String, List<AiConfig>> configs) {
        LocalDataManager.saveData(CONFIG_FILE, configs);
    }
}
