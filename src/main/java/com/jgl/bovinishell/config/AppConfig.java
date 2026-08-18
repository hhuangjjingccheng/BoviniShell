package com.jgl.bovinishell.config;

import com.jgl.bovinishell.model.CommandCategory;

import java.util.ArrayList;
import java.util.List;

/**
 * 应用程序的全局配置实体类。
 * <p>
 * 用于存储语言设置、文件夹列表、以及用户导入的密钥等关键业务状态。
 */

public class AppConfig {
    /**
     * 当前选中的界面语言。
     * 默认值为 AppConstants.LANG_ZH_CN。
     */
    private String language = AppConstants.LANG_ZH_CN;
    /**
     * 当前选中的界面主题。
     * 默认值为 AppConstants.THEME_LIGHT。
     */
    private String theme = AppConstants.THEME_LIGHT;
    /**
     * 是否同步系统主配色的开关。
     * 如果为 true，则 macOS 标题栏等原生外观会跟随系统深色/浅色模式。
     */
    private boolean syncSystemTheme = true;
    /**
     * 全局 SVG 图标尺寸。
     * 原属于 application.yml，现统一纳入 JSON 配置管理。
     */
    private int svgSize = 22;
    /**
     * 默认值为 false，即强制使用应用内选择的主题。
     */
    private boolean syncOsTheme = false;
    /**
     * 用户自定义的 Java 运行环境路径 (JAVA_HOME)。
     * 留空时自动检测系统环境。
     */
    private String customJavaHome = "";
    /**
     * 会话所归属的文件夹列表。
     */
    private List<String> folders = new ArrayList<>();
    /**
     * 重启前保存的活跃 SSH 会话快照，用于恢复工作区。
     */
    private List<SessionConfig> activeSessions = new ArrayList<>();
    /**
     * 用户手动导入的 SSH 密钥列表。
     */
    private List<KeyConfig> importedKeys = new ArrayList<>();
    /**
     * 命令编辑器的自定义分类和命令。
     */
    private List<CommandCategory> commandCategories = new ArrayList<>();

    /**
     * 获取当前语言设置。
     *
     * @return 语言标识符
     */
    public String getLanguage() {
        return language;
    }

    /**
     * 设置当前语言。
     *
     * @param language 语言标识符（如 zh_CN 或 en_US）
     */
    public void setLanguage(String language) {
        this.language = language;
    }

    /**
     * 获取当前主题设置。
     *
     * @return 主题标识符
     */
    public String getTheme() {
        return theme;
    }

    /**
     * 设置当前主题。
     *
     * @param theme 主题标识符（如 light 或 dark）
     */
    public void setTheme(String theme) {
        this.theme = theme;
    }

    public int getSvgSize() {
        return svgSize;
    }

    public void setSvgSize(int svgSize) {
        this.svgSize = svgSize;
    }

    /**
     * 获取是否同步系统主配色。
     *
     * @return boolean
     */
    public boolean isSyncOsTheme() {
        return syncOsTheme;
    }

    /**
     * 设置是否同步系统主配色。
     *
     * @param syncOsTheme boolean
     */
    public void setSyncOsTheme(boolean syncOsTheme) {
        this.syncOsTheme = syncOsTheme;
    }

    /**
     * 获取文件夹列表。如果列表为空，则默认塞入一个默认文件夹标识符。
     *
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
     *
     * @param folders 文件夹列表
     */
    public void setFolders(List<String> folders) {
        this.folders = folders;
    }

    /**
     * 获取活跃会话快照。
     */
    public List<SessionConfig> getActiveSessions() {
        return activeSessions;
    }

    /**
     * 设置活跃会话快照。
     */
    public void setActiveSessions(List<SessionConfig> activeSessions) {
        this.activeSessions = activeSessions;
    }

    /**
     * 获取已导入的密钥列表。
     *
     * @return 密钥列表
     */
    public List<KeyConfig> getImportedKeys() {
        return importedKeys;
    }

    /**
     * 设置已导入的密钥列表。
     *
     * @param importedKeys 密钥列表
     */
    public void setImportedKeys(List<KeyConfig> importedKeys) {
        this.importedKeys = importedKeys;
    }

    /**
     * 获取 CommandCategories 的值。
     */
    public List<CommandCategory> getCommandCategories() {
        return commandCategories;
    }

    /**
     * 设置 CommandCategories 的值。
     */
    public void setCommandCategories(List<CommandCategory> commandCategories) {
        this.commandCategories = commandCategories;
    }

    /**
     * 获取用户自定义的 Java 运行环境路径。
     */
    public String getCustomJavaHome() {
        return customJavaHome != null ? customJavaHome : "";
    }

    /**
     * 设置用户自定义的 Java 运行环境路径。
     */
    public void setCustomJavaHome(String customJavaHome) {
        this.customJavaHome = customJavaHome != null ? customJavaHome : "";
    }
}
