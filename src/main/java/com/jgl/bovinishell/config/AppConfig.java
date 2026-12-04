package com.jgl.bovinishell.config;

import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.repository.ProjectRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Color;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 应用程序的全局配置实体类。
 * <p>
 * 用于存储语言设置、界面主题、字体、终端偏好及会话分类等全局配置。
 */

public class AppConfig {
    private static final Logger log = LoggerFactory.getLogger(AppConfig.class);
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
     * 资源管理器区域背景壁纸图片绝对路径。
     */
    private String explorerBackgroundImagePath = "";
    private float explorerBackgroundOpacity = 0.25f;
    private String explorerBackgroundStyle = "COVER";
    /**
     * 系统信息与通知区域背景壁纸图片绝对路径。
     */
    private String systemInfoBackgroundImagePath = "";
    private float systemInfoBackgroundOpacity = 0.25f;
    private String systemInfoBackgroundStyle = "COVER";
    /**
     * SFTP与命令编辑器区域背景壁纸图片绝对路径。
     */
    private String sftpBackgroundImagePath = "";
    private float sftpBackgroundOpacity = 0.25f;
    private String sftpBackgroundStyle = "COVER";
    /**
     * 独立对话框区域 (AreaType.DIALOG) 背景壁纸图片绝对路径。
     */
    private String dialogBackgroundImagePath = "";
    private float dialogBackgroundOpacity = 0.25f;
    private String dialogBackgroundStyle = "COVER";
    /**
     * 右键与下拉菜单区域 (AreaType.POPUP_MENU) 背景壁纸图片绝对路径。
     */
    private String popupMenuBackgroundImagePath = "";
    private float popupMenuBackgroundOpacity = 0.25f;
    private String popupMenuBackgroundStyle = "COVER";
    /**
     * 悬浮卡片区域 (AreaType.FLOATING_POPOVER) 背景壁纸图片绝对路径。
     */
    private String floatingPopoverBackgroundImagePath = "";
    private float floatingPopoverBackgroundOpacity = 0.25f;
    private String floatingPopoverBackgroundStyle = "COVER";
    /**
     * 主窗口四边半透明边框自定义 RGB 颜色（#RRGGBB 十六进制格式，留空则跟随主题默认色）。
     */
    private String frameBackgroundColor = "";
    /**
     * 主窗口四边半透明边框透明度百分比（0 ~ 100，默认 100 表示 100% 纯净毛玻璃透光）。
     */
    private int frameBackgroundTransparency = 100;
    /**
     * 全局统一选中高亮颜色（默认截图中会话树的标准亮蓝 #2F64CA）。
     */
    private String selectionColor = "#2F64CA";
    /**
     * 全局统一选中高亮不透明度百分比（0 ~ 100，默认 100 表示 100% 纯色，可按需调节半透明度）。
     */
    private int selectionOpacity = 100;
    /**
     * 全局自定义 SVG 图标 RGB 颜色（#RRGGBB 十六进制格式，留空表示跟随当前主题默认：深色纯白、浅色纯黑）。
     */
    private String iconColor = "";
    /**
     * 单个 SVG 图标自定义 RGB 颜色映射表（Key 为规范化后的 SVG 文件名如 folder.svg，Value 为 #RRGGBB）。
     * 优先级高于全局 {@link #iconColor}。
     */
    private Map<String, String> customIconColors = new LinkedHashMap<>();
    /**
     * SSH 连接超时时间（秒）。
     */
    private int sshTimeoutSeconds = 15;
    /**
     * SSH 心跳保活周期（秒）。
     */
    private int sshKeepAliveInterval = 30;
    /**
     * 客户端 SSH 空闲自动断开超时时间（分钟）。
     * <p>
     * 默认 {@code 0} 表示禁用客户端空闲强踢（永不因本地空闲主动断开）；
     * 正整数表示在无数据交互达到指定分钟数后由客户端主动断开连接（范围 1 ~ 1440 分钟）。
     */
    private int sshIdleTimeoutMinutes = 0;
    /**
     * SSH 主机公钥校验策略：
     * <ul>
     *   <li>{@code PROMPT} - 变更时弹窗确认并自动更新（默认推荐）</li>
     *   <li>{@code AUTO_ACCEPT} - 自动接受并更新（适合常重置的内网/测试机）</li>
     *   <li>{@code STRICT} - 严格模式，公钥变更时直接阻断连接</li>
     *   <li>{@code OFF} - 完全禁用主机公钥校验 (StrictHostKeyChecking=no)</li>
     * </ul>
     */
    private String sshHostKeyPolicy = "PROMPT";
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
     * 运维剧本执行默认失败策略 (ABORT / CONTINUE)。
     * 默认值为 ABORT (遇错立即中止)。
     */
    private String playbookFailurePolicy = "ABORT";
    /**
     * 用户自定义的 shfmt Shell 脚本格式化工具路径。
     */
    private String customShfmtPath = "";
    /**
     * 文件/文件夹选择器水平滚动速度默认百分比（50% = 系统原速的 1/2，滑块按 1% ~ 100% 满量程展示）。
     */
    public static final int DEFAULT_FILE_CHOOSER_HSCROLL_SPEED = 50;
    public static final int MIN_FILE_CHOOSER_HSCROLL_SPEED = 1;
    public static final int MAX_FILE_CHOOSER_HSCROLL_SPEED = 100;

    /**
     * 启动时是否自动检查 GitHub Releases 新版本更新。
     */
    private boolean autoCheckUpdate = true;
    /**
     * 文件/文件夹选择器水平滚动条速度百分比（1 ~ 100，默认 50 表示原速的 1/2）。
     */
    private int fileChooserHorizontalScrollSpeed = DEFAULT_FILE_CHOOSER_HSCROLL_SPEED;
    /**
     * MCP (Model Context Protocol) 本地服务与安全护栏配置。
     */
    private McpConfig mcp = new McpConfig();
    /**
     * 无服务器端到端加密云同步配置。
     */
    private CloudSyncConfig cloudSync = new CloudSyncConfig();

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
            ProjectRepository repo = AppContext.getService(ProjectRepository.class);
            if (repo != null) {
                return repo.findAll();
            }
        } catch (Exception ignored) {
        }
        List<String> fallback = new ArrayList<>();
        fallback.add(AppConstants.DEFAULT_FOLDER);
        return fallback;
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
            ProjectRepository repo = AppContext.getService(ProjectRepository.class);
            if (repo != null) {
                repo.saveAll(folders);
            }
        } catch (Exception e) {
            log.debug("兼容保存项目列表异常: {}", e.getMessage());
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

    public boolean isTerminalInlineAutocomplete() {
        return getTerminal().isInlineAutocomplete();
    }

    public void setTerminalInlineAutocomplete(boolean inlineAutocomplete) {
        getTerminal().setInlineAutocomplete(inlineAutocomplete);
    }

    public boolean isTerminalKeywordHighlight() {
        return getTerminal().isKeywordHighlight();
    }

    public void setTerminalKeywordHighlight(boolean keywordHighlight) {
        getTerminal().setKeywordHighlight(keywordHighlight);
    }

    public boolean isTerminalMmapScrollbackEnabled() {
        return getTerminal().isMmapScrollbackEnabled();
    }

    public void setTerminalMmapScrollbackEnabled(boolean enabled) {
        getTerminal().setMmapScrollbackEnabled(enabled);
    }

    public int getTerminalMmapScrollbackMaxMb() {
        return getTerminal().getMmapScrollbackMaxMb();
    }

    public void setTerminalMmapScrollbackMaxMb(int maxMb) {
        getTerminal().setMmapScrollbackMaxMb(maxMb);
    }

    public boolean isTerminalAiErrorInterceptEnabled() {
        return getTerminal().isAiErrorInterceptEnabled();
    }

    public void setTerminalAiErrorInterceptEnabled(boolean enabled) {
        getTerminal().setAiErrorInterceptEnabled(enabled);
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

    public String getTerminalSelectionMode() {
        return getTerminal().getSelectionMode();
    }

    public void setTerminalSelectionMode(String selectionMode) {
        getTerminal().setSelectionMode(selectionMode);
    }

    public String getTerminalSelectionColor() {
        return getTerminal().getSelectionColor();
    }

    public void setTerminalSelectionColor(String selectionColor) {
        getTerminal().setSelectionColor(selectionColor);
    }

    public float getTerminalSelectionOpacity() {
        return getTerminal().getSelectionOpacity();
    }

    public void setTerminalSelectionOpacity(float selectionOpacity) {
        getTerminal().setSelectionOpacity(selectionOpacity);
    }

    public String getTerminalSelectionForegroundColor() {
        return getTerminal().getSelectionForegroundColor();
    }

    public void setTerminalSelectionForegroundColor(String selectionForegroundColor) {
        getTerminal().setSelectionForegroundColor(selectionForegroundColor);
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

    /**
     * 获取客户端 SSH 空闲自动断开超时时间（分钟）。
     * {@code 0} 表示禁用客户端空闲强踢，正整数范围 {@code [1, 1440]}。
     */
    public int getSshIdleTimeoutMinutes() {
        return Math.max(0, Math.min(sshIdleTimeoutMinutes, 1440));
    }

    /**
     * 设置客户端 SSH 空闲自动断开超时时间（分钟）。
     * {@code <= 0} 自动归零（禁用），超过 1440 分钟自动封顶至 1440 分钟。
     */
    public void setSshIdleTimeoutMinutes(int sshIdleTimeoutMinutes) {
        this.sshIdleTimeoutMinutes = Math.max(0, Math.min(sshIdleTimeoutMinutes, 1440));
    }

    public String getSshHostKeyPolicy() {
        return (sshHostKeyPolicy != null && !sshHostKeyPolicy.isBlank()) ? sshHostKeyPolicy : "PROMPT";
    }

    public void setSshHostKeyPolicy(String sshHostKeyPolicy) {
        this.sshHostKeyPolicy = (sshHostKeyPolicy != null && !sshHostKeyPolicy.isBlank()) ? sshHostKeyPolicy : "PROMPT";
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

    public String getPlaybookFailurePolicy() {
        if (playbookFailurePolicy == null || playbookFailurePolicy.isBlank()) {
            return "ABORT";
        }
        return playbookFailurePolicy.trim().toUpperCase();
    }

    public void setPlaybookFailurePolicy(String playbookFailurePolicy) {
        this.playbookFailurePolicy = (playbookFailurePolicy != null && !playbookFailurePolicy.isBlank())
                ? playbookFailurePolicy.trim().toUpperCase()
                : "ABORT";
    }

    public String getCustomShfmtPath() {
        return customShfmtPath;
    }

    public void setCustomShfmtPath(String customShfmtPath) {
        this.customShfmtPath = customShfmtPath;
    }

    public String getFrameBackgroundColor() {
        return frameBackgroundColor != null ? frameBackgroundColor.trim() : "";
    }

    public void setFrameBackgroundColor(String frameBackgroundColor) {
        this.frameBackgroundColor = frameBackgroundColor != null ? frameBackgroundColor.trim() : "";
    }

    public int getFrameBackgroundTransparency() {
        return Math.clamp(frameBackgroundTransparency, 0, 100);
    }

    public void setFrameBackgroundTransparency(int frameBackgroundTransparency) {
        this.frameBackgroundTransparency = Math.clamp(frameBackgroundTransparency, 0, 100);
    }

    public String getSelectionColor() {
        return (selectionColor != null && !selectionColor.trim().isEmpty()) ? selectionColor.trim() : "#2F64CA";
    }

    public void setSelectionColor(String selectionColor) {
        this.selectionColor = (selectionColor != null && !selectionColor.trim().isEmpty()) ? selectionColor.trim() : "#2F64CA";
    }

    public int getSelectionOpacity() {
        return Math.clamp(selectionOpacity, 0, 100);
    }

    public void setSelectionOpacity(int selectionOpacity) {
        this.selectionOpacity = Math.clamp(selectionOpacity, 0, 100);
    }

    public String getIconColor() {
        return iconColor != null ? iconColor.trim() : "";
    }

    public void setIconColor(String iconColor) {
        this.iconColor = iconColor != null ? iconColor.trim() : "";
    }

    public Map<String, String> getCustomIconColors() {
        if (customIconColors == null) {
            customIconColors = new LinkedHashMap<>();
        }
        return customIconColors;
    }

    public void setCustomIconColors(Map<String, String> customIconColors) {
        Map<String, String> normalized = new LinkedHashMap<>();
        if (customIconColors != null) {
            for (Map.Entry<String, String> entry : customIconColors.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) {
                    continue;
                }
                String key = AppIcons.normalizeColorKey(entry.getKey());
                String val = entry.getValue().trim();
                if (!key.isEmpty() && !val.isEmpty()) {
                    normalized.put(key, val);
                }
            }
        }
        this.customIconColors = normalized;
    }

    /**
     * 获取带有透明度通道的生效选中背景高亮色。
     */
    public Color getEffectiveSelectionColor() {
        Color base;
        try {
            base = Color.decode(getSelectionColor());
        } catch (Exception e) {
            base = new Color(47, 100, 202);
        }
        int alpha = Math.round(getSelectionOpacity() * 255.0f / 100.0f);
        return new Color(base.getRed(), base.getGreen(), base.getBlue(), Math.clamp(alpha, 0, 255));
    }

    public String getExplorerBackgroundImagePath() {
        return explorerBackgroundImagePath != null ? explorerBackgroundImagePath : "";
    }

    public void setExplorerBackgroundImagePath(String explorerBackgroundImagePath) {
        this.explorerBackgroundImagePath = explorerBackgroundImagePath;
    }

    public float getExplorerBackgroundOpacity() {
        return explorerBackgroundOpacity > 0 ? explorerBackgroundOpacity : 0.25f;
    }

    public void setExplorerBackgroundOpacity(float explorerBackgroundOpacity) {
        this.explorerBackgroundOpacity = explorerBackgroundOpacity;
    }

    public String getExplorerBackgroundStyle() {
        return explorerBackgroundStyle != null ? explorerBackgroundStyle : "COVER";
    }

    public void setExplorerBackgroundStyle(String explorerBackgroundStyle) {
        this.explorerBackgroundStyle = explorerBackgroundStyle;
    }

    public String getSystemInfoBackgroundImagePath() {
        return systemInfoBackgroundImagePath != null ? systemInfoBackgroundImagePath : "";
    }

    public void setSystemInfoBackgroundImagePath(String systemInfoBackgroundImagePath) {
        this.systemInfoBackgroundImagePath = systemInfoBackgroundImagePath;
    }

    public float getSystemInfoBackgroundOpacity() {
        return systemInfoBackgroundOpacity > 0 ? systemInfoBackgroundOpacity : 0.25f;
    }

    public void setSystemInfoBackgroundOpacity(float systemInfoBackgroundOpacity) {
        this.systemInfoBackgroundOpacity = systemInfoBackgroundOpacity;
    }

    public String getSystemInfoBackgroundStyle() {
        return systemInfoBackgroundStyle != null ? systemInfoBackgroundStyle : "COVER";
    }

    public void setSystemInfoBackgroundStyle(String systemInfoBackgroundStyle) {
        this.systemInfoBackgroundStyle = systemInfoBackgroundStyle;
    }

    public String getSftpBackgroundImagePath() {
        return sftpBackgroundImagePath != null ? sftpBackgroundImagePath : "";
    }

    public void setSftpBackgroundImagePath(String sftpBackgroundImagePath) {
        this.sftpBackgroundImagePath = sftpBackgroundImagePath;
    }

    public float getSftpBackgroundOpacity() {
        return sftpBackgroundOpacity > 0 ? sftpBackgroundOpacity : 0.25f;
    }

    public void setSftpBackgroundOpacity(float sftpBackgroundOpacity) {
        this.sftpBackgroundOpacity = sftpBackgroundOpacity;
    }

    public String getSftpBackgroundStyle() {
        return sftpBackgroundStyle != null ? sftpBackgroundStyle : "COVER";
    }

    public void setSftpBackgroundStyle(String sftpBackgroundStyle) {
        this.sftpBackgroundStyle = sftpBackgroundStyle;
    }

    public String getDialogBackgroundImagePath() {
        return dialogBackgroundImagePath != null ? dialogBackgroundImagePath : "";
    }

    public void setDialogBackgroundImagePath(String dialogBackgroundImagePath) {
        this.dialogBackgroundImagePath = dialogBackgroundImagePath;
    }

    public float getDialogBackgroundOpacity() {
        return dialogBackgroundOpacity > 0 ? dialogBackgroundOpacity : 0.25f;
    }

    public void setDialogBackgroundOpacity(float dialogBackgroundOpacity) {
        this.dialogBackgroundOpacity = dialogBackgroundOpacity;
    }

    public String getDialogBackgroundStyle() {
        return dialogBackgroundStyle != null ? dialogBackgroundStyle : "COVER";
    }

    public void setDialogBackgroundStyle(String dialogBackgroundStyle) {
        this.dialogBackgroundStyle = dialogBackgroundStyle;
    }

    public String getPopupMenuBackgroundImagePath() {
        return popupMenuBackgroundImagePath != null ? popupMenuBackgroundImagePath : "";
    }

    public void setPopupMenuBackgroundImagePath(String popupMenuBackgroundImagePath) {
        this.popupMenuBackgroundImagePath = popupMenuBackgroundImagePath;
    }

    public float getPopupMenuBackgroundOpacity() {
        return popupMenuBackgroundOpacity > 0 ? popupMenuBackgroundOpacity : 0.25f;
    }

    public void setPopupMenuBackgroundOpacity(float popupMenuBackgroundOpacity) {
        this.popupMenuBackgroundOpacity = popupMenuBackgroundOpacity;
    }

    public String getPopupMenuBackgroundStyle() {
        return popupMenuBackgroundStyle != null ? popupMenuBackgroundStyle : "COVER";
    }

    public void setPopupMenuBackgroundStyle(String popupMenuBackgroundStyle) {
        this.popupMenuBackgroundStyle = popupMenuBackgroundStyle;
    }

    public String getFloatingPopoverBackgroundImagePath() {
        return floatingPopoverBackgroundImagePath != null ? floatingPopoverBackgroundImagePath : "";
    }

    public void setFloatingPopoverBackgroundImagePath(String floatingPopoverBackgroundImagePath) {
        this.floatingPopoverBackgroundImagePath = floatingPopoverBackgroundImagePath;
    }

    public float getFloatingPopoverBackgroundOpacity() {
        return floatingPopoverBackgroundOpacity > 0 ? floatingPopoverBackgroundOpacity : 0.25f;
    }

    public void setFloatingPopoverBackgroundOpacity(float floatingPopoverBackgroundOpacity) {
        this.floatingPopoverBackgroundOpacity = floatingPopoverBackgroundOpacity;
    }

    public String getFloatingPopoverBackgroundStyle() {
        return floatingPopoverBackgroundStyle != null ? floatingPopoverBackgroundStyle : "COVER";
    }

    public void setFloatingPopoverBackgroundStyle(String floatingPopoverBackgroundStyle) {
        this.floatingPopoverBackgroundStyle = floatingPopoverBackgroundStyle;
    }

    public String getAreaBackgroundImagePath(AreaType area) {
        if (area == null) return "";
        return switch (area) {
            case TERMINAL -> getTerminalBackgroundImagePath();
            case EXPLORER -> getExplorerBackgroundImagePath();
            case SYSTEM_INFO -> getSystemInfoBackgroundImagePath();
            case SFTP -> getSftpBackgroundImagePath();
            case DIALOG -> getDialogBackgroundImagePath();
            case POPUP_MENU -> getPopupMenuBackgroundImagePath();
            case FLOATING_POPOVER -> getFloatingPopoverBackgroundImagePath();
        };
    }

    public void setAreaBackgroundImagePath(AreaType area, String path) {
        if (area == null) return;
        String val = path != null ? path : "";
        switch (area) {
            case TERMINAL -> setTerminalBackgroundImagePath(val);
            case EXPLORER -> setExplorerBackgroundImagePath(val);
            case SYSTEM_INFO -> setSystemInfoBackgroundImagePath(val);
            case SFTP -> setSftpBackgroundImagePath(val);
            case DIALOG -> setDialogBackgroundImagePath(val);
            case POPUP_MENU -> setPopupMenuBackgroundImagePath(val);
            case FLOATING_POPOVER -> setFloatingPopoverBackgroundImagePath(val);
        }
    }

    public float getAreaBackgroundOpacity(AreaType area) {
        if (area == null) return 0.25f;
        return switch (area) {
            case TERMINAL -> getTerminalBackgroundOpacity();
            case EXPLORER -> getExplorerBackgroundOpacity();
            case SYSTEM_INFO -> getSystemInfoBackgroundOpacity();
            case SFTP -> getSftpBackgroundOpacity();
            case DIALOG -> getDialogBackgroundOpacity();
            case POPUP_MENU -> getPopupMenuBackgroundOpacity();
            case FLOATING_POPOVER -> getFloatingPopoverBackgroundOpacity();
        };
    }

    public void setAreaBackgroundOpacity(AreaType area, float opacity) {
        if (area == null) return;
        float val = Math.clamp(opacity, 0.01f, 1.0f);
        switch (area) {
            case TERMINAL -> setTerminalBackgroundOpacity(val);
            case EXPLORER -> setExplorerBackgroundOpacity(val);
            case SYSTEM_INFO -> setSystemInfoBackgroundOpacity(val);
            case SFTP -> setSftpBackgroundOpacity(val);
            case DIALOG -> setDialogBackgroundOpacity(val);
            case POPUP_MENU -> setPopupMenuBackgroundOpacity(val);
            case FLOATING_POPOVER -> setFloatingPopoverBackgroundOpacity(val);
        }
    }

    public String getAreaBackgroundStyle(AreaType area) {
        if (area == null) return "COVER";
        return switch (area) {
            case TERMINAL -> getTerminalBackgroundStyle();
            case EXPLORER -> getExplorerBackgroundStyle();
            case SYSTEM_INFO -> getSystemInfoBackgroundStyle();
            case SFTP -> getSftpBackgroundStyle();
            case DIALOG -> getDialogBackgroundStyle();
            case POPUP_MENU -> getPopupMenuBackgroundStyle();
            case FLOATING_POPOVER -> getFloatingPopoverBackgroundStyle();
        };
    }

    public void setAreaBackgroundStyle(AreaType area, String style) {
        if (area == null) return;
        String val = style != null ? style : "COVER";
        switch (area) {
            case TERMINAL -> setTerminalBackgroundStyle(val);
            case EXPLORER -> setExplorerBackgroundStyle(val);
            case SYSTEM_INFO -> setSystemInfoBackgroundStyle(val);
            case SFTP -> setSftpBackgroundStyle(val);
            case DIALOG -> setDialogBackgroundStyle(val);
            case POPUP_MENU -> setPopupMenuBackgroundStyle(val);
            case FLOATING_POPOVER -> setFloatingPopoverBackgroundStyle(val);
        }
    }

    public boolean isAutoCheckUpdate() {
        return autoCheckUpdate;
    }

    public void setAutoCheckUpdate(boolean autoCheckUpdate) {
        this.autoCheckUpdate = autoCheckUpdate;
    }

    /**
     * 获取 MCP 服务配置对象。
     *
     * @return McpConfig 实例（保证非空）
     */
    public McpConfig getMcp() {
        if (mcp == null) {
            mcp = new McpConfig();
        }
        return mcp;
    }

    /**
     * 设置 MCP 服务配置对象。
     *
     * @param mcp McpConfig 实例
     */
    public void setMcp(McpConfig mcp) {
        this.mcp = mcp != null ? mcp : new McpConfig();
    }

    /**
     * 获取无服务器云同步配置对象。
     *
     * @return CloudSyncConfig 实例（保证非空）
     */
    public CloudSyncConfig getCloudSync() {
        if (cloudSync == null) {
            cloudSync = new CloudSyncConfig();
        }
        return cloudSync;
    }

    /**
     * 设置无服务器云同步配置对象。
     *
     * @param cloudSync CloudSyncConfig 实例
     */
    public void setCloudSync(CloudSyncConfig cloudSync) {
        this.cloudSync = cloudSync != null ? cloudSync : new CloudSyncConfig();
    }

    private RagConfig rag = new RagConfig();

    public RagConfig getRag() {
        if (rag == null) {
            rag = new RagConfig();
        }
        return rag;
    }

    public void setRag(RagConfig rag) {
        this.rag = rag != null ? rag : new RagConfig();
    }

    /**
     * 获取文件/文件夹选择器水平滚动速度百分比（1 ~ 100，默认 50 即原速的 1/2）。
     */
    public int getFileChooserHorizontalScrollSpeed() {
        if (fileChooserHorizontalScrollSpeed <= 0) {
            return DEFAULT_FILE_CHOOSER_HSCROLL_SPEED;
        }
        return Math.clamp(fileChooserHorizontalScrollSpeed, MIN_FILE_CHOOSER_HSCROLL_SPEED, MAX_FILE_CHOOSER_HSCROLL_SPEED);
    }

    /**
     * 设置文件/文件夹选择器水平滚动速度百分比（自动裁剪至 1 ~ 100 区间）。
     */
    public void setFileChooserHorizontalScrollSpeed(int speedPercent) {
        if (speedPercent <= 0) {
            this.fileChooserHorizontalScrollSpeed = DEFAULT_FILE_CHOOSER_HSCROLL_SPEED;
        } else {
            this.fileChooserHorizontalScrollSpeed = Math.clamp(speedPercent, MIN_FILE_CHOOSER_HSCROLL_SPEED, MAX_FILE_CHOOSER_HSCROLL_SPEED);
        }
    }
}
