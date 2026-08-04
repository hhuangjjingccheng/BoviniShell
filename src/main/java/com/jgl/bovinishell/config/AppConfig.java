package com.jgl.bovinishell.config;

import com.jgl.bovinishell.model.CommandCategory;

import java.util.ArrayList;
import java.util.List;

/**
 * 应用程序的全局配置实体类。
 * 用于存储语言设置、文件夹列表、以及用户导入的密钥等关键业务状态。
 */
public class AppConfig {
    
    /**
     * 当前选中的界面语言。
     * 默认值为 AppConstants.LANG_ZH_CN。
     */
    private String language = AppConstants.LANG_ZH_CN;

    /**
     * 获取当前语言设置。
     * @return 语言标识符
     */
    public String getLanguage() {
        return language;
    }

    /**
     * 设置当前语言。
     * @param language 语言标识符（如 zh_CN 或 en_US）
     */
    public void setLanguage(String language) {
        this.language = language;
    }

    /**
     * 当前选中的界面主题。
     * 默认值为 AppConstants.THEME_LIGHT。
     */
    private String theme = AppConstants.THEME_LIGHT;

    /**
     * 获取当前主题设置。
     * @return 主题标识符
     */
    public String getTheme() {
        return theme;
    }

    /**
     * 设置当前主题。
     * @param theme 主题标识符（如 light 或 dark）
     */
    public void setTheme(String theme) {
        this.theme = theme;
    }

    /**
     * 全局 SVG 图标尺寸。
     * 原属于 application.yml，现统一纳入 JSON 配置管理。
     */
    private int svgSize = 22;

    public int getSvgSize() {
        return svgSize;
    }

    public void setSvgSize(int svgSize) {
        this.svgSize = svgSize;
    }

    /**
     * 默认值为 false，即强制使用应用内选择的主题。
     */
    private boolean syncOsTheme = false;

    /**
     * 获取是否同步系统主配色。
     * @return boolean
     */
    public boolean isSyncOsTheme() {
        return syncOsTheme;
    }

    /**
     * 设置是否同步系统主配色。
     * @param syncOsTheme boolean
     */
    public void setSyncOsTheme(boolean syncOsTheme) {
        this.syncOsTheme = syncOsTheme;
    }

    /**
     * 获取文件夹列表（统一从 SessionManager 集中管理读取）。
     * @return 文件夹列表
     */
    public List<String> getFolders() {
        return SessionManager.loadFolderNames();
    }

    /**
     * 重启前保存的活跃 SSH 会话快照，用于恢复工作区。
     */
    private List<SessionConfig> activeSessions = new ArrayList<>();

    /**
     * 获取活跃会话快照。
     */
    public List<SessionConfig> getActiveSessions() { return activeSessions; }

    /**
     * 设置活跃会话快照。
     */
    public void setActiveSessions(List<SessionConfig> activeSessions) { this.activeSessions = activeSessions; }

    /**
     * 获取已导入的密钥列表（由 KeyManager 独立管理）。
     * @return 密钥列表
     */
    public List<KeyConfig> getImportedKeys() {
        return KeyManager.loadKeys();
    }

    /**
     * 设置已导入的密钥列表（由 KeyManager 独立管理）。
     * @param importedKeys 密钥列表
     */
    public void setImportedKeys(List<KeyConfig> importedKeys) {
        KeyManager.saveKeys(importedKeys);
    }

    /**
     * 获取 CommandCategories 的值（由 CommandManager 独立管理）。
     */
    public List<CommandCategory> getCommandCategories() {
        return CommandManager.loadCategories();
    }

    /**
     * 设置 CommandCategories 的值（由 CommandManager 独立管理）。
     */
    public void setCommandCategories(List<CommandCategory> commandCategories) {
        CommandManager.saveCategories(commandCategories);
    }

    // ==================== AI 相关的配置 ====================

    private String aiProvider = "Gemini"; // 默认使用 Gemini
    private String apiBaseUrl = "https://generativelanguage.googleapis.com/v1beta/models";
    private String apiKey = "AQ.Ab8RN6JcLjigTbopi-xZ-4fP1v3UIJEV7e2FRIV3x-LX3mFwag";
    private String modelName = "gemini-flash-latest";

    public String getAiProvider() {
        return aiProvider;
    }

    public void setAiProvider(String aiProvider) {
        this.aiProvider = aiProvider;
    }

    public String getApiBaseUrl() {
        return apiBaseUrl;
    }

    public void setApiBaseUrl(String apiBaseUrl) {
        this.apiBaseUrl = apiBaseUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getModelName() {
        return modelName;
    }

    public void setModelName(String modelName) {
        this.modelName = modelName;
    }
}
