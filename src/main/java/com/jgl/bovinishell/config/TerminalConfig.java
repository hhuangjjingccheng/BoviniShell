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

    public TerminalConfig() {
    }

    public TerminalConfig(String fontFamily, int fontSize, String cursorShape, boolean cursorBlink, int defaultPort) {
        this.fontFamily = fontFamily != null ? fontFamily : "";
        this.fontSize = fontSize > 0 ? fontSize : 13;
        this.cursorShape = cursorShape != null ? cursorShape : "BLOCK";
        this.cursorBlink = cursorBlink;
        this.defaultPort = (defaultPort > 0 && defaultPort <= 65535) ? defaultPort : AppConstants.DEFAULT_SSH_PORT;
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

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        TerminalConfig that = (TerminalConfig) o;
        return fontSize == that.fontSize &&
                cursorBlink == that.cursorBlink &&
                defaultPort == that.defaultPort &&
                Objects.equals(fontFamily, that.fontFamily) &&
                Objects.equals(cursorShape, that.cursorShape);
    }

    @Override
    public int hashCode() {
        return Objects.hash(fontFamily, fontSize, cursorShape, cursorBlink, defaultPort);
    }

    @Override
    public String toString() {
        return "TerminalConfig{" +
                "fontFamily='" + fontFamily + '\'' +
                ", fontSize=" + fontSize +
                ", cursorShape='" + cursorShape + '\'' +
                ", cursorBlink=" + cursorBlink +
                ", defaultPort=" + defaultPort +
                '}';
    }
}
