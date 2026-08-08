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
     * 是否开启 AI 网络代理
     */
    private boolean aiEnableProxy = false;
    
    /**
     * AI 网络代理主机地址
     */
    private String aiProxyHost = "127.0.0.1";
    
    /**
     * AI 网络代理端口
     */
    private int aiProxyPort = 7890;

    public boolean isAiEnableProxy() { return aiEnableProxy; }
    public void setAiEnableProxy(boolean aiEnableProxy) { this.aiEnableProxy = aiEnableProxy; }
    public String getAiProxyHost() { return aiProxyHost; }
    public void setAiProxyHost(String aiProxyHost) { this.aiProxyHost = aiProxyHost; }
    public int getAiProxyPort() { return aiProxyPort; }
    public void setAiProxyPort(int aiProxyPort) { this.aiProxyPort = aiProxyPort; }
    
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
     * 默认值为 AppConstants.THEME_DARK。
     */
    private String theme = AppConstants.THEME_DARK;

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

    private ActiveAiConfig ai_config = new ActiveAiConfig("Gemini", "别名"); // 默认使用的配置 Key (对应 ai_config.json 中的 key)

    public ActiveAiConfig getAi_config() {
        return ai_config;
    }

    public void setAi_config(ActiveAiConfig ai_config) {
        this.ai_config = ai_config;
    }
}
