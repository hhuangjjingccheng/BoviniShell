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

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        TerminalConfig that = (TerminalConfig) o;
        return fontSize == that.fontSize &&
                cursorBlink == that.cursorBlink &&
                defaultPort == that.defaultPort &&
                Float.compare(that.backgroundOpacity, backgroundOpacity) == 0 &&
                Objects.equals(fontFamily, that.fontFamily) &&
                Objects.equals(cursorShape, that.cursorShape) &&
                Objects.equals(backgroundImagePath, that.backgroundImagePath) &&
                Objects.equals(backgroundStyle, that.backgroundStyle);
    }

    @Override
    public int hashCode() {
        return Objects.hash(fontFamily, fontSize, cursorShape, cursorBlink, defaultPort, backgroundImagePath, backgroundOpacity, backgroundStyle);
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
                '}';
    }
}
