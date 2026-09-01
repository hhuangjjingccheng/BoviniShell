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
     * 全局 SVG 图标尺寸。
     * 原属于 application.yml，现统一纳入 JSON 配置管理。
     */
    private int svgSize = 22;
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
     * 用户自定义的界面字体名称（留空表示使用系统原生默认字体）。
     */
    private String uiFontFamily = "";
    /**
     * 用户自定义的界面字体大小（默认 13pt）。
     */
    private int uiFontSize = 13;
    /**
     * 用户自定义的终端等宽字体名称（留空表示使用系统原生默认字体）。
     */
    private String terminalFontFamily = "";
    /**
     * 终端字体大小。
     */
    private int terminalFontSize = 13;
    /**
     * 终端光标样式 (BLOCK, UNDERLINE, VERTICAL_BAR)。
     */
    private String terminalCursorShape = "BLOCK";
    /**
     * 终端光标是否闪烁。
     */
    private boolean terminalCursorBlink = true;
    /**
     * SSH 连接超时时间（秒）。
     */
    private int sshTimeoutSeconds = 15;
    /**
     * SSH 心跳保活周期（秒）。
     */
    private int sshKeepAliveInterval = 30;
    /**
     * 启动时是否自动恢复活跃会话。
     */
    private boolean restoreActiveSessions = true;
    /**
     * 退出时是否二次确认。
     */
    private boolean confirmExit = true;
    /**
     * 脚本发送后是否自动清空编辑器。
     */
    private boolean clearAfterSend = false;
    /**
     * 脚本末尾是否自动追加回车换行符。
     */
    private boolean appendCR = true;
    /**
     * 用户自定义的 shfmt Shell 脚本格式化工具路径。
     */
    private String customShfmtPath = "";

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

    public String getUiFontFamily() {
        return uiFontFamily != null ? uiFontFamily : "";
    }

    public void setUiFontFamily(String uiFontFamily) {
        this.uiFontFamily = uiFontFamily != null ? uiFontFamily : "";
    }

    public int getUiFontSize() {
        return uiFontSize > 0 ? uiFontSize : 13;
    }

    public void setUiFontSize(int uiFontSize) {
        this.uiFontSize = uiFontSize > 0 ? uiFontSize : 13;
    }

    public String getTerminalFontFamily() {
        return terminalFontFamily != null ? terminalFontFamily : "";
    }

    public void setTerminalFontFamily(String terminalFontFamily) {
        this.terminalFontFamily = terminalFontFamily != null ? terminalFontFamily : "";
    }

    public int getTerminalFontSize() {
        return terminalFontSize > 0 ? terminalFontSize : 13;
    }

    public void setTerminalFontSize(int terminalFontSize) {
        this.terminalFontSize = terminalFontSize > 0 ? terminalFontSize : 13;
    }

    public String getTerminalCursorShape() {
        return terminalCursorShape != null ? terminalCursorShape : "BLOCK";
    }

    public void setTerminalCursorShape(String terminalCursorShape) {
        this.terminalCursorShape = terminalCursorShape != null ? terminalCursorShape : "BLOCK";
    }

    public boolean isTerminalCursorBlink() {
        return terminalCursorBlink;
    }

    public void setTerminalCursorBlink(boolean terminalCursorBlink) {
        this.terminalCursorBlink = terminalCursorBlink;
    }

    public int getSshTimeoutSeconds() {
        return sshTimeoutSeconds > 0 ? sshTimeoutSeconds : 15;
    }

    public void setSshTimeoutSeconds(int sshTimeoutSeconds) {
        this.sshTimeoutSeconds = sshTimeoutSeconds > 0 ? sshTimeoutSeconds : 15;
    }

    public int getSshKeepAliveInterval() {
        return sshKeepAliveInterval > 0 ? sshKeepAliveInterval : 30;
    }

    public void setSshKeepAliveInterval(int sshKeepAliveInterval) {
        this.sshKeepAliveInterval = sshKeepAliveInterval > 0 ? sshKeepAliveInterval : 30;
    }

    public boolean isRestoreActiveSessions() {
        return restoreActiveSessions;
    }

    public void setRestoreActiveSessions(boolean restoreActiveSessions) {
        this.restoreActiveSessions = restoreActiveSessions;
    }

    public boolean isConfirmExit() {
        return confirmExit;
    }

    public void setConfirmExit(boolean confirmExit) {
        this.confirmExit = confirmExit;
    }

    public boolean isClearAfterSend() {
        return clearAfterSend;
    }

    public void setClearAfterSend(boolean clearAfterSend) {
        this.clearAfterSend = clearAfterSend;
    }

    public boolean isAppendCR() {
        return appendCR;
    }

    public void setAppendCR(boolean appendCR) {
        this.appendCR = appendCR;
    }

    public String getCustomShfmtPath() {
        return customShfmtPath;
    }

    public void setCustomShfmtPath(String customShfmtPath) {
        this.customShfmtPath = customShfmtPath;
    }
}
