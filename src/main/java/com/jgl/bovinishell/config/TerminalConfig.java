package com.jgl.bovinishell.config;

import java.util.Objects;

/**
 * 终端与连接配置实体。
 * <p>
 * 统一收敛终端显示（字体、字号）、光标样式（形状、闪烁）以及 SSH 默认连接端口等相关配置。
 */
public class TerminalConfig {
    /**
     * 终端等宽字体名称（如 Menlo、Monaco、JetBrains Mono 等，留空表示使用系统默认）。
     */
    private String fontFamily = "Menlo";

    /**
     * 终端字体大小（默认 13pt）。
     */
    private int fontSize = 13;

    /**
     * 终端光标样式 (BLOCK, UNDERLINE, VERTICAL_BAR)。
     */
    private String cursorShape = "BLOCK";

    /**
     * 终端光标是否周期闪烁。
     */
    private boolean cursorBlink = true;

    /**
     * 新建 SSH 会话默认端口号（默认 22）。
     */
    private int defaultPort = AppConstants.DEFAULT_SSH_PORT;

    /**
     * 终端背景壁纸图片绝对路径（留空表示无壁纸）。
     */
    private String backgroundImagePath = "";

    /**
     * 终端壁纸不透明度 (0.0f ~ 1.0f)，默认 0.25f。
     */
    private float backgroundOpacity = 0.25f;

    /**
     * 终端壁纸适应模式：COVER (等比裁剪铺满), CONTAIN (等比完整居中), STRETCH (拉伸填满), CENTER (居中原图)。
     */
    private String backgroundStyle = "COVER";

    /**
     * 终端文本选区样式策略：
     * AUTO: 全场景智能自适应 (默认推荐：有壁纸+暗黑/无壁纸+纯黑/明亮浅色动态适配)
     * IDEA_BLUE: 经典深天蓝 (IntelliJ IDEA New UI 标准)
     * CYAN_BLUE: 极简通透蓝 (macOS / Bovini 品牌色)
     * FROST_WHITE: 磨砂冰霜微光 (极客无偏色)
     * CUSTOM: 用户自定义 RGBA 颜色与不透明度
     */
    private String selectionMode = "AUTO";

    /**
     * 选区背景主颜色（十六进制 Hex，如 #2555A0）。
     */
    private String selectionColor = "#2555A0";

    /**
     * 选区不透明度 (0.05f ~ 1.0f)，默认 0.65f。
     */
    private float selectionOpacity = 0.65f;

    /**
     * 选区文字前景色（十六进制 Hex，留空表示根据背景亮度自动计算最优对比度）。
     */
    private String selectionForegroundColor = "";

    /**
     * 是否启用终端内联自动补全（光标跟随半透明玻璃补全浮窗，默认开启）。
     */
    private boolean inlineAutocomplete = true;

    /**
     * 是否启用终端输出关键字语法高亮（ERROR/WARN/INFO/IPv4/URL/时间戳，默认开启）。
     */
    private boolean keywordHighlight = true;

    /**
     * 是否启用堆外直接内存与 MMAP 环形文件回滚缓冲区（零 JVM 堆内存滞留，默认开启）。
     */
    private boolean mmapScrollbackEnabled = true;

    /**
     * 单个终端会话 MMAP 环形回滚缓冲区最大磁盘映射容量（MB，默认 16MB）。
     */
    private int mmapScrollbackMaxMb = AppConstants.DEFAULT_MMAP_SCROLLBACK_MB;

    /**
     * 是否启用终端标准错误/异常输出实时主动感知与 AI 智能诊断气泡（默认开启）。
     */
    private boolean aiErrorInterceptEnabled = true;

    public TerminalConfig() {
    }

    public TerminalConfig(String fontFamily, int fontSize, String cursorShape, boolean cursorBlink, int defaultPort) {
        this(fontFamily, fontSize, cursorShape, cursorBlink, defaultPort, "", 0.25f, "COVER");
    }

    public TerminalConfig(String fontFamily, int fontSize, String cursorShape, boolean cursorBlink, int defaultPort,
                          String backgroundImagePath, float backgroundOpacity, String backgroundStyle) {
        this.fontFamily = fontFamily != null ? fontFamily : "";
        this.fontSize = fontSize > 0 ? fontSize : 13;
        this.cursorShape = cursorShape != null ? cursorShape : "BLOCK";
        this.cursorBlink = cursorBlink;
        this.defaultPort = (defaultPort > 0 && defaultPort <= 65535) ? defaultPort : AppConstants.DEFAULT_SSH_PORT;
        this.backgroundImagePath = backgroundImagePath != null ? backgroundImagePath : "";
        this.backgroundOpacity = (backgroundOpacity >= 0.0f && backgroundOpacity <= 1.0f) ? backgroundOpacity : 0.25f;
        this.backgroundStyle = backgroundStyle != null && !backgroundStyle.isBlank() ? backgroundStyle : "COVER";
    }

    public String getFontFamily() {
        return fontFamily != null ? fontFamily : "";
    }

    public void setFontFamily(String fontFamily) {
        this.fontFamily = fontFamily != null ? fontFamily : "";
    }

    public int getFontSize() {
        return fontSize > 0 ? fontSize : 13;
    }

    public void setFontSize(int fontSize) {
        this.fontSize = fontSize > 0 ? fontSize : 13;
    }

    public String getCursorShape() {
        return cursorShape != null ? cursorShape : "BLOCK";
    }

    public void setCursorShape(String cursorShape) {
        this.cursorShape = cursorShape != null ? cursorShape : "BLOCK";
    }

    public boolean isCursorBlink() {
        return cursorBlink;
    }

    public void setCursorBlink(boolean cursorBlink) {
        this.cursorBlink = cursorBlink;
    }

    public int getDefaultPort() {
        return (defaultPort > 0 && defaultPort <= 65535) ? defaultPort : AppConstants.DEFAULT_SSH_PORT;
    }

    public void setDefaultPort(int defaultPort) {
        this.defaultPort = (defaultPort > 0 && defaultPort <= 65535) ? defaultPort : AppConstants.DEFAULT_SSH_PORT;
    }

    public String getBackgroundImagePath() {
        return backgroundImagePath != null ? backgroundImagePath : "";
    }

    public void setBackgroundImagePath(String backgroundImagePath) {
        this.backgroundImagePath = backgroundImagePath != null ? backgroundImagePath : "";
    }

    public float getBackgroundOpacity() {
        return (backgroundOpacity >= 0.0f && backgroundOpacity <= 1.0f) ? backgroundOpacity : 0.25f;
    }

    public void setBackgroundOpacity(float backgroundOpacity) {
        this.backgroundOpacity = (backgroundOpacity >= 0.0f && backgroundOpacity <= 1.0f) ? backgroundOpacity : 0.25f;
    }

    public String getBackgroundStyle() {
        return backgroundStyle != null && !backgroundStyle.isBlank() ? backgroundStyle : "COVER";
    }

    public void setBackgroundStyle(String backgroundStyle) {
        this.backgroundStyle = backgroundStyle != null && !backgroundStyle.isBlank() ? backgroundStyle : "COVER";
    }

    public String getSelectionMode() {
        return selectionMode != null && !selectionMode.isBlank() ? selectionMode : "AUTO";
    }

    public void setSelectionMode(String selectionMode) {
        this.selectionMode = selectionMode != null && !selectionMode.isBlank() ? selectionMode : "AUTO";
    }

    public String getSelectionColor() {
        return selectionColor != null && !selectionColor.isBlank() ? selectionColor : "#2555A0";
    }

    public void setSelectionColor(String selectionColor) {
        this.selectionColor = selectionColor != null && !selectionColor.isBlank() ? selectionColor : "#2555A0";
    }

    public float getSelectionOpacity() {
        return (selectionOpacity >= 0.05f && selectionOpacity <= 1.0f) ? selectionOpacity : 0.65f;
    }

    public void setSelectionOpacity(float selectionOpacity) {
        this.selectionOpacity = (selectionOpacity >= 0.05f && selectionOpacity <= 1.0f) ? selectionOpacity : 0.65f;
    }

    public String getSelectionForegroundColor() {
        return selectionForegroundColor != null ? selectionForegroundColor : "";
    }

    public void setSelectionForegroundColor(String selectionForegroundColor) {
        this.selectionForegroundColor = selectionForegroundColor != null ? selectionForegroundColor : "";
    }

    public boolean isInlineAutocomplete() {
        return inlineAutocomplete;
    }

    public void setInlineAutocomplete(boolean inlineAutocomplete) {
        this.inlineAutocomplete = inlineAutocomplete;
    }

    public boolean isKeywordHighlight() {
        return keywordHighlight;
    }

    public void setKeywordHighlight(boolean keywordHighlight) {
        this.keywordHighlight = keywordHighlight;
    }

    public boolean isMmapScrollbackEnabled() {
        return mmapScrollbackEnabled;
    }

    public void setMmapScrollbackEnabled(boolean mmapScrollbackEnabled) {
        this.mmapScrollbackEnabled = mmapScrollbackEnabled;
    }

    public int getMmapScrollbackMaxMb() {
        return (mmapScrollbackMaxMb >= 1 && mmapScrollbackMaxMb <= 256)
                ? mmapScrollbackMaxMb
                : AppConstants.DEFAULT_MMAP_SCROLLBACK_MB;
    }

    public void setMmapScrollbackMaxMb(int mmapScrollbackMaxMb) {
        this.mmapScrollbackMaxMb = (mmapScrollbackMaxMb >= 1 && mmapScrollbackMaxMb <= 256)
                ? mmapScrollbackMaxMb
                : AppConstants.DEFAULT_MMAP_SCROLLBACK_MB;
    }

    public boolean isAiErrorInterceptEnabled() {
        return aiErrorInterceptEnabled;
    }

    public void setAiErrorInterceptEnabled(boolean aiErrorInterceptEnabled) {
        this.aiErrorInterceptEnabled = aiErrorInterceptEnabled;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        TerminalConfig that = (TerminalConfig) o;
        return fontSize == that.fontSize &&
                cursorBlink == that.cursorBlink &&
                defaultPort == that.defaultPort &&
                inlineAutocomplete == that.inlineAutocomplete &&
                keywordHighlight == that.keywordHighlight &&
                mmapScrollbackEnabled == that.mmapScrollbackEnabled &&
                mmapScrollbackMaxMb == that.mmapScrollbackMaxMb &&
                aiErrorInterceptEnabled == that.aiErrorInterceptEnabled &&
                Float.compare(that.backgroundOpacity, backgroundOpacity) == 0 &&
                Float.compare(that.selectionOpacity, selectionOpacity) == 0 &&
                Objects.equals(fontFamily, that.fontFamily) &&
                Objects.equals(cursorShape, that.cursorShape) &&
                Objects.equals(backgroundImagePath, that.backgroundImagePath) &&
                Objects.equals(backgroundStyle, that.backgroundStyle) &&
                Objects.equals(selectionMode, that.selectionMode) &&
                Objects.equals(selectionColor, that.selectionColor) &&
                Objects.equals(selectionForegroundColor, that.selectionForegroundColor);
    }

    @Override
    public int hashCode() {
        return Objects.hash(fontFamily, fontSize, cursorShape, cursorBlink, defaultPort,
                backgroundImagePath, backgroundOpacity, backgroundStyle,
                selectionMode, selectionColor, selectionOpacity, selectionForegroundColor,
                inlineAutocomplete, keywordHighlight,
                mmapScrollbackEnabled, mmapScrollbackMaxMb, aiErrorInterceptEnabled);
    }

    @Override
    public String toString() {
        return "TerminalConfig{" +
                "fontFamily='" + fontFamily + '\'' +
                ", fontSize=" + fontSize +
                ", cursorShape='" + cursorShape + '\'' +
                ", cursorBlink=" + cursorBlink +
                ", defaultPort=" + defaultPort +
                ", backgroundImagePath='" + backgroundImagePath + '\'' +
                ", backgroundOpacity=" + backgroundOpacity +
                ", backgroundStyle='" + backgroundStyle + '\'' +
                ", selectionMode='" + selectionMode + '\'' +
                ", selectionColor='" + selectionColor + '\'' +
                ", selectionOpacity=" + selectionOpacity +
                ", selectionForegroundColor='" + selectionForegroundColor + '\'' +
                '}';
    }
}
