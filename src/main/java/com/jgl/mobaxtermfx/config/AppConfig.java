package com.jgl.mobaxtermfx.config;

import java.util.ArrayList;
import java.util.List;

import com.jgl.mobaxtermfx.model.CommandCategory;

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
     * 会话所归属的文件夹列表。
     */
    private List<String> folders = new ArrayList<>();

    /**
     * 获取文件夹列表。如果列表为空，则默认塞入一个默认文件夹标识符。
     * @return 文件夹列表
     */
    public List<String> getFolders() {
        if (folders.isEmpty()) {
            folders.add(AppConstants.DEFAULT_FOLDER);
        }
        return folders;
    }

    /**
     * 设置文件夹列表。
     * @param folders 文件夹列表
     */
    public void setFolders(List<String> folders) {
        this.folders = folders;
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
     * 用户手动导入的 SSH 密钥列表。
     */
    private List<KeyConfig> importedKeys = new ArrayList<>();

    /**
     * 获取已导入的密钥列表。
     * @return 密钥列表
     */
    public List<KeyConfig> getImportedKeys() {
        return importedKeys;
    }

    /**
     * 设置已导入的密钥列表。
     * @param importedKeys 密钥列表
     */
    public void setImportedKeys(List<KeyConfig> importedKeys) {
        this.importedKeys = importedKeys;
    }

    /**
     * 命令编辑器的自定义分类和命令。
     */
    private List<CommandCategory> commandCategories = new ArrayList<>();

    /**
     * 获取 CommandCategories 的值。*/
    public List<CommandCategory> getCommandCategories() {
        return commandCategories;
    }

    /**
     * 设置 CommandCategories 的值。*/
    public void setCommandCategories(List<CommandCategory> commandCategories) {
        this.commandCategories = commandCategories;
    }
}
