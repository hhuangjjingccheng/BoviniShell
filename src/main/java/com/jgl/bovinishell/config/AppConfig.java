package com.jgl.bovinishell.config;

import java.util.ArrayList;
import java.util.List;

/**
 * 应用程序的全局配置实体类。
 * <p>
 * 用于存储语言设置、界面主题、字体、终端偏好及会话分类等全局配置。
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
    private String javaHome = "";
    /**
     * 用户自定义的界面字体名称（留空表示使用系统原生默认字体）。
     */
    private String uiFontFamily = "";
    /**
     * 用户自定义的界面字体大小（默认 13pt）。
     */
    private int uiFontSize = 13;
    /**
     * 界面排版是否开启紧凑排版模式。
     */
    private boolean compactMode = false;
    /**
     * 终端与连接偏好配置。
     */
    private TerminalConfig terminal = new TerminalConfig();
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
     * 获取项目/分类列表。
     *
     * @deprecated 已迁移至独立的 {@link com.jgl.bovinishell.repository.ProjectRepository} 及 project_management.json
     * @return 项目名称列表
     */
    @Deprecated
    public List<String> getFolders() {
        try {
            return ProjectManager.getProjects();
        } catch (Exception ignored) {
            List<String> fallback = new ArrayList<>();
            fallback.add(AppConstants.DEFAULT_FOLDER);
            return fallback;
        }
    }

    /**
     * 设置项目/分类列表。
     *
     * @deprecated 已迁移至独立的 {@link com.jgl.bovinishell.repository.ProjectRepository} 及 project_management.json
     * @param folders 项目列表
     */
    @Deprecated
    public void setFolders(List<String> folders) {
        try {
            ProjectManager.saveProjects(folders);
        } catch (Exception ignored) {
        }
    }

    /**
     * 获取用户自定义的 Java 运行环境路径。
     */
    public String getJavaHome() {
        return javaHome != null ? javaHome : "";
    }

    /**
     * 设置用户自定义的 Java 运行环境路径。
     */
    public void setJavaHome(String javaHome) {
        this.javaHome = javaHome != null ? javaHome : "";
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

    public boolean isCompactMode() {
        return compactMode;
    }

    public void setCompactMode(boolean compactMode) {
        this.compactMode = compactMode;
    }

    public TerminalConfig getTerminal() {
        if (terminal == null) {
            terminal = new TerminalConfig();
        }
        return terminal;
    }

    public void setTerminal(TerminalConfig terminal) {
        this.terminal = terminal != null ? terminal : new TerminalConfig();
    }

    public String getTerminalFontFamily() {
        return getTerminal().getFontFamily();
    }

    public void setTerminalFontFamily(String terminalFontFamily) {
        getTerminal().setFontFamily(terminalFontFamily);
    }

    public int getTerminalFontSize() {
        return getTerminal().getFontSize();
    }

    public void setTerminalFontSize(int terminalFontSize) {
        getTerminal().setFontSize(terminalFontSize);
    }

    public String getTerminalCursorShape() {
        return getTerminal().getCursorShape();
    }

    public void setTerminalCursorShape(String terminalCursorShape) {
        getTerminal().setCursorShape(terminalCursorShape);
    }

    public boolean isTerminalCursorBlink() {
        return getTerminal().isCursorBlink();
    }

    public void setTerminalCursorBlink(boolean terminalCursorBlink) {
        getTerminal().setCursorBlink(terminalCursorBlink);
    }

    public int getDefaultPort() {
        return getTerminal().getDefaultPort();
    }

    public void setDefaultPort(int defaultPort) {
        getTerminal().setDefaultPort(defaultPort);
    }

    public String getTerminalBackgroundImagePath() {
        return getTerminal().getBackgroundImagePath();
    }

    public void setTerminalBackgroundImagePath(String path) {
        getTerminal().setBackgroundImagePath(path);
    }

    public float getTerminalBackgroundOpacity() {
        return getTerminal().getBackgroundOpacity();
    }

    public void setTerminalBackgroundOpacity(float opacity) {
        getTerminal().setBackgroundOpacity(opacity);
    }

    public String getTerminalBackgroundStyle() {
        return getTerminal().getBackgroundStyle();
    }

    public void setTerminalBackgroundStyle(String style) {
        getTerminal().setBackgroundStyle(style);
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
