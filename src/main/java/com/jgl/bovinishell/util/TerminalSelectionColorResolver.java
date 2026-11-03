package com.jgl.bovinishell.util;

import com.jgl.bovinishell.config.TerminalConfig;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * 终端文本选区颜色解析与自适应决策器 (TerminalSelectionColorResolver)
 * <p>
 * 遵循工业级终端渲染规范，根据壁纸存在状态、全局暗黑/明亮主题以及用户自定义配置，
 * 动态决策选区背景色（RGBA 半透明通道）与高对比度文字前景色，彻底解决原生反色导致的实心大白块遮挡问题。
 */
public final class TerminalSelectionColorResolver {

    public static final String MODE_AUTO = "AUTO";
    public static final String MODE_IDEA_BLUE = "IDEA_BLUE";
    public static final String MODE_CYAN_BLUE = "CYAN_BLUE";
    public static final String MODE_FROST_WHITE = "FROST_WHITE";
    public static final String MODE_CUSTOM = "CUSTOM";

    // 默认方案一参数：IntelliJ IDEA New UI 官方经典半透明深天蓝 rgba(37, 85, 160, 0.65)
    public static final com.jediterm.core.Color COLOR_IDEA_BLUE_BG = new com.jediterm.core.Color(37, 85, 160, 166);
    public static final com.jediterm.core.Color COLOR_IDEA_BLUE_FG = new com.jediterm.core.Color(255, 255, 255, 255);

    // 默认纯黑无壁纸参数：经典高饱和选区蓝 #2B5388
    public static final com.jediterm.core.Color COLOR_DARK_NO_WP_BG = new com.jediterm.core.Color(43, 83, 136, 255);
    public static final com.jediterm.core.Color COLOR_DARK_NO_WP_FG = new com.jediterm.core.Color(255, 255, 255, 255);

    // 默认明亮浅色模式参数：柔和浅天蓝 rgba(180, 213, 255, 0.70)，文字深灰 #1E1E1E
    public static final com.jediterm.core.Color COLOR_LIGHT_THEME_BG = new com.jediterm.core.Color(180, 213, 255, 178);
    public static final com.jediterm.core.Color COLOR_LIGHT_THEME_FG = new com.jediterm.core.Color(30, 30, 30, 255);

    // 预设方案二：macOS / Bovini 品牌通透蓝 rgba(53, 116, 240, 0.45)
    public static final com.jediterm.core.Color COLOR_CYAN_BLUE_BG = new com.jediterm.core.Color(53, 116, 240, 115);
    public static final com.jediterm.core.Color COLOR_CYAN_BLUE_FG = new com.jediterm.core.Color(255, 255, 255, 255);

    // 预设方案三：磨砂冰霜灰白微光 rgba(255, 255, 255, 0.22)
    public static final com.jediterm.core.Color COLOR_FROST_WHITE_BG = new com.jediterm.core.Color(255, 255, 255, 56);
    public static final com.jediterm.core.Color COLOR_FROST_WHITE_FG = new com.jediterm.core.Color(255, 255, 255, 255);

    private TerminalSelectionColorResolver() {
    }

    /**
     * 根据终端配置、壁纸状态及主题解析最终选区样式
     *
     * @param config       终端配置（为 null 时使用默认配置）
     * @param hasWallpaper 终端当前是否有背景壁纸生效
     * @param isDarkTheme  当前是否处于暗黑主题
     * @return 最终生效的选区样式结果对象
     */
    @NotNull
    public static ResolvedSelectionStyle resolve(@Nullable TerminalConfig config,
                                                 boolean hasWallpaper,
                                                 boolean isDarkTheme) {
        String mode = (config != null) ? config.getSelectionMode() : MODE_AUTO;
        if (mode == null || mode.isBlank()) {
            mode = MODE_AUTO;
        }

        switch (mode.toUpperCase()) {
            case MODE_IDEA_BLUE:
                return new ResolvedSelectionStyle(COLOR_IDEA_BLUE_BG, COLOR_IDEA_BLUE_FG);

            case MODE_CYAN_BLUE:
                return new ResolvedSelectionStyle(COLOR_CYAN_BLUE_BG, COLOR_CYAN_BLUE_FG);

            case MODE_FROST_WHITE:
                return new ResolvedSelectionStyle(COLOR_FROST_WHITE_BG, COLOR_FROST_WHITE_FG);

            case MODE_CUSTOM:
                return resolveCustom(config);

            case MODE_AUTO:
            default:
                return resolveAuto(hasWallpaper, isDarkTheme);
        }
    }

    /**
     * 智能全场景自适应模式决策逻辑 (方案4)
     */
    @NotNull
    public static ResolvedSelectionStyle resolveAuto(boolean hasWallpaper, boolean isDarkTheme) {
        if (!isDarkTheme) {
            // 3. 明亮浅色模式 (Light Theme)：自动切换为柔和浅天蓝 rgba(180, 213, 255, 0.70)，文字深灰 #1E1E1E
            return new ResolvedSelectionStyle(COLOR_LIGHT_THEME_BG, COLOR_LIGHT_THEME_FG);
        }

        if (hasWallpaper) {
            // 1. 有壁纸 + 暗黑模式：应用方案一的半透明深天蓝 rgba(37, 85, 160, 0.65)，让壁纸通透呈现
            return new ResolvedSelectionStyle(COLOR_IDEA_BLUE_BG, COLOR_IDEA_BLUE_FG);
        } else {
            // 2. 无壁纸 + 纯黑暗黑模式：采用经典高饱和选区蓝 #2B5388，纯净对比度最高
            return new ResolvedSelectionStyle(COLOR_DARK_NO_WP_BG, COLOR_DARK_NO_WP_FG);
        }
    }

    /**
     * 用户自定义 RGBA 颜色决策逻辑
     */
    @NotNull
    private static ResolvedSelectionStyle resolveCustom(@Nullable TerminalConfig config) {
        String hex = (config != null) ? config.getSelectionColor() : "#2555A0";
        float opacity = (config != null) ? config.getSelectionOpacity() : 0.65f;
        opacity = Math.max(0.05f, Math.min(1.0f, opacity));
        int alpha = Math.round(opacity * 255f);

        int[] rgb = parseHexRgb(hex, new int[]{37, 85, 160});
        com.jediterm.core.Color bg = new com.jediterm.core.Color(rgb[0], rgb[1], rgb[2], alpha);

        // 前景文字色判定
        String fgHex = (config != null) ? config.getSelectionForegroundColor() : "";
        com.jediterm.core.Color fg;
        if (fgHex != null && !fgHex.isBlank()) {
            int[] fgRgb = parseHexRgb(fgHex, null);
            if (fgRgb != null) {
                fg = new com.jediterm.core.Color(fgRgb[0], fgRgb[1], fgRgb[2], 255);
            } else {
                fg = computeContrastingForeground(rgb[0], rgb[1], rgb[2]);
            }
        } else {
            fg = computeContrastingForeground(rgb[0], rgb[1], rgb[2]);
        }

        return new ResolvedSelectionStyle(bg, fg);
    }

    /**
     * 根据背景色彩明度计算最高对比度的前景色（黑/白）
     */
    @NotNull
    public static com.jediterm.core.Color computeContrastingForeground(int r, int g, int b) {
        // 国际标准相对明度公式
        double luminance = (0.299 * r + 0.587 * g + 0.114 * b);
        if (luminance > 160.0) {
            // 背景偏亮，选用深灰文字保证对比度
            return new com.jediterm.core.Color(30, 30, 30, 255);
        } else {
            // 背景偏深，选用高光纯白文字
            return new com.jediterm.core.Color(255, 255, 255, 255);
        }
    }

    /**
     * 安全解析十六进制 RGB 颜色
     */
    @Nullable
    public static int[] parseHexRgb(@Nullable String hex, @Nullable int[] fallback) {
        if (hex == null || hex.isBlank()) {
            return fallback;
        }
        String clean = hex.trim();
        if (clean.startsWith("#")) {
            clean = clean.substring(1);
        }
        if (clean.length() != 6 && clean.length() != 8) {
            return fallback;
        }
        try {
            int r = Integer.parseInt(clean.substring(0, 2), 16);
            int g = Integer.parseInt(clean.substring(2, 4), 16);
            int b = Integer.parseInt(clean.substring(4, 6), 16);
            return new int[]{r, g, b};
        } catch (Exception e) {
            return fallback;
        }
    }

    /**
     * 已解析选区样式结果封装
     */
    public static final class ResolvedSelectionStyle {
        private final com.jediterm.core.Color background;
        private final com.jediterm.core.Color foreground;

        public ResolvedSelectionStyle(@NotNull com.jediterm.core.Color background,
                                      @NotNull com.jediterm.core.Color foreground) {
            this.background = Objects.requireNonNull(background, "background cannot be null");
            this.foreground = Objects.requireNonNull(foreground, "foreground cannot be null");
        }

        @NotNull
        public com.jediterm.core.Color getBackground() {
            return background;
        }

        @NotNull
        public com.jediterm.core.Color getForeground() {
            return foreground;
        }

        @NotNull
        public java.awt.Color getAwtBackground() {
            return new java.awt.Color(background.getRGB(), true);
        }

        @NotNull
        public java.awt.Color getAwtForeground() {
            return new java.awt.Color(foreground.getRGB(), true);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            ResolvedSelectionStyle that = (ResolvedSelectionStyle) o;
            return Objects.equals(background, that.background) && Objects.equals(foreground, that.foreground);
        }

        @Override
        public int hashCode() {
            return Objects.hash(background, foreground);
        }

        @Override
        public String toString() {
            return "ResolvedSelectionStyle{" +
                    "background=rgba(" + background.getRed() + "," + background.getGreen() + "," + background.getBlue() + "," + background.getAlpha() + ")" +
                    ", foreground=rgba(" + foreground.getRed() + "," + foreground.getGreen() + "," + foreground.getBlue() + "," + foreground.getAlpha() + ")" +
                    '}';
        }
    }
}
