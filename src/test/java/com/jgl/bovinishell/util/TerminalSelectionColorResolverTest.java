package com.jgl.bovinishell.util;

import com.jgl.bovinishell.config.TerminalConfig;
import com.jgl.bovinishell.ui.terminal.TerminalSelectionColorResolver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.Color;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("TerminalSelectionColorResolver 选区颜色决策与自适应测试")
class TerminalSelectionColorResolverTest {

    @Test
    @DisplayName("测试方案4-场景1：有壁纸 + 暗黑模式自适应")
    void testAutoMode_WithWallpaper_DarkTheme() {
        TerminalConfig config = new TerminalConfig();
        config.setSelectionMode(TerminalSelectionColorResolver.MODE_AUTO);

        TerminalSelectionColorResolver.ResolvedSelectionStyle resolved =
                TerminalSelectionColorResolver.resolve(config, true, true);

        // 验证背景为半透明深天蓝 rgba(37, 85, 160, 0.65)
        com.jediterm.core.Color bg = resolved.getBackground();
        assertEquals(37, bg.getRed());
        assertEquals(85, bg.getGreen());
        assertEquals(160, bg.getBlue());
        assertEquals(166, bg.getAlpha());

        // 验证文字为纯白高光 #FFFFFF
        com.jediterm.core.Color fg = resolved.getForeground();
        assertEquals(255, fg.getRed());
        assertEquals(255, fg.getGreen());
        assertEquals(255, fg.getBlue());
        assertEquals(255, fg.getAlpha());

        Color awtBg = resolved.getAwtBackground();
        assertEquals(166, awtBg.getAlpha());
    }

    @Test
    @DisplayName("测试方案4-场景2：无壁纸 + 纯黑暗黑模式自适应")
    void testAutoMode_NoWallpaper_DarkTheme() {
        TerminalConfig config = new TerminalConfig();
        config.setSelectionMode(TerminalSelectionColorResolver.MODE_AUTO);

        TerminalSelectionColorResolver.ResolvedSelectionStyle resolved =
                TerminalSelectionColorResolver.resolve(config, false, true);

        // 验证背景为经典高饱和选区蓝 #2B5388
        com.jediterm.core.Color bg = resolved.getBackground();
        assertEquals(43, bg.getRed());
        assertEquals(83, bg.getGreen());
        assertEquals(136, bg.getBlue());
        assertEquals(255, bg.getAlpha());

        // 验证文字为纯白高光 #FFFFFF
        com.jediterm.core.Color fg = resolved.getForeground();
        assertEquals(255, fg.getRed());
        assertEquals(255, fg.getGreen());
        assertEquals(255, fg.getBlue());
        assertEquals(255, fg.getAlpha());
    }

    @Test
    @DisplayName("测试方案4-场景3：明亮浅色模式自适应")
    void testAutoMode_LightTheme() {
        TerminalConfig config = new TerminalConfig();
        config.setSelectionMode(TerminalSelectionColorResolver.MODE_AUTO);

        // 无论有无壁纸，浅色主题下均呈现柔和浅天蓝选区
        TerminalSelectionColorResolver.ResolvedSelectionStyle resolvedWithWp =
                TerminalSelectionColorResolver.resolve(config, true, false);
        TerminalSelectionColorResolver.ResolvedSelectionStyle resolvedNoWp =
                TerminalSelectionColorResolver.resolve(config, false, false);

        for (TerminalSelectionColorResolver.ResolvedSelectionStyle resolved : new TerminalSelectionColorResolver.ResolvedSelectionStyle[]{resolvedWithWp, resolvedNoWp}) {
            com.jediterm.core.Color bg = resolved.getBackground();
            assertEquals(180, bg.getRed());
            assertEquals(213, bg.getGreen());
            assertEquals(255, bg.getBlue());
            assertEquals(178, bg.getAlpha());

            // 浅色主题文字应为深灰 #1E1E1E
            com.jediterm.core.Color fg = resolved.getForeground();
            assertEquals(30, fg.getRed());
            assertEquals(30, fg.getGreen());
            assertEquals(30, fg.getBlue());
            assertEquals(255, fg.getAlpha());
        }
    }

    @Test
    @DisplayName("测试固定预设方案 (IDEA_BLUE, CYAN_BLUE, FROST_WHITE)")
    void testPresets() {
        TerminalConfig config = new TerminalConfig();

        // 1. IDEA_BLUE
        config.setSelectionMode(TerminalSelectionColorResolver.MODE_IDEA_BLUE);
        TerminalSelectionColorResolver.ResolvedSelectionStyle idea =
                TerminalSelectionColorResolver.resolve(config, false, false);
        assertEquals(37, idea.getBackground().getRed());
        assertEquals(85, idea.getBackground().getGreen());
        assertEquals(160, idea.getBackground().getBlue());
        assertEquals(166, idea.getBackground().getAlpha());
        assertEquals(255, idea.getForeground().getRed());

        // 2. CYAN_BLUE
        config.setSelectionMode(TerminalSelectionColorResolver.MODE_CYAN_BLUE);
        TerminalSelectionColorResolver.ResolvedSelectionStyle cyan =
                TerminalSelectionColorResolver.resolve(config, true, true);
        assertEquals(53, cyan.getBackground().getRed());
        assertEquals(116, cyan.getBackground().getGreen());
        assertEquals(240, cyan.getBackground().getBlue());
        assertEquals(115, cyan.getBackground().getAlpha());

        // 3. FROST_WHITE
        config.setSelectionMode(TerminalSelectionColorResolver.MODE_FROST_WHITE);
        TerminalSelectionColorResolver.ResolvedSelectionStyle frost =
                TerminalSelectionColorResolver.resolve(config, true, true);
        assertEquals(255, frost.getBackground().getRed());
        assertEquals(255, frost.getBackground().getGreen());
        assertEquals(255, frost.getBackground().getBlue());
        assertEquals(56, frost.getBackground().getAlpha());
    }

    @Test
    @DisplayName("测试用户自定义 RGBA 颜色与不透明度")
    void testCustomMode_RgbaAndLuminance() {
        TerminalConfig config = new TerminalConfig();
        config.setSelectionMode(TerminalSelectionColorResolver.MODE_CUSTOM);

        // 自定义暗红色 #990000，透明度 50%
        config.setSelectionColor("#990000");
        config.setSelectionOpacity(0.50f);

        TerminalSelectionColorResolver.ResolvedSelectionStyle customDark =
                TerminalSelectionColorResolver.resolve(config, true, true);

        assertEquals(153, customDark.getBackground().getRed());
        assertEquals(0, customDark.getBackground().getGreen());
        assertEquals(0, customDark.getBackground().getBlue());
        assertEquals(128, customDark.getBackground().getAlpha());
        // 背景偏暗，自动前景色应为高光纯白
        assertEquals(255, customDark.getForeground().getRed());
        assertEquals(255, customDark.getForeground().getGreen());
        assertEquals(255, customDark.getForeground().getBlue());

        // 自定义明黄色 #FFFF00，透明度 80%
        config.setSelectionColor("#FFFF00");
        config.setSelectionOpacity(0.80f);

        TerminalSelectionColorResolver.ResolvedSelectionStyle customLight =
                TerminalSelectionColorResolver.resolve(config, true, true);
        assertEquals(255, customLight.getBackground().getRed());
        assertEquals(255, customLight.getBackground().getGreen());
        assertEquals(0, customLight.getBackground().getBlue());
        assertEquals(204, customLight.getBackground().getAlpha());
        // 背景偏亮，自动前景色应为深灰 #1E1E1E 保证清晰对比度
        assertEquals(30, customLight.getForeground().getRed());
        assertEquals(30, customLight.getForeground().getGreen());
        assertEquals(30, customLight.getForeground().getBlue());

        // 自定义显式指定前景色 #00FF00
        config.setSelectionForegroundColor("#00FF00");
        TerminalSelectionColorResolver.ResolvedSelectionStyle customExplicitFg =
                TerminalSelectionColorResolver.resolve(config, true, true);
        assertEquals(0, customExplicitFg.getForeground().getRed());
        assertEquals(255, customExplicitFg.getForeground().getGreen());
        assertEquals(0, customExplicitFg.getForeground().getBlue());
    }

    @Test
    @DisplayName("测试边界异常值容错（null 配置、非法 hex、不合法透明度）")
    void testEdgeCasesAndFallbacks() {
        // null 配置回退至默认自适应
        TerminalSelectionColorResolver.ResolvedSelectionStyle nullResolved =
                TerminalSelectionColorResolver.resolve(null, true, true);
        assertNotNull(nullResolved);
        assertEquals(37, nullResolved.getBackground().getRed());

        // 非法 Hex 串容错
        TerminalConfig invalidConfig = new TerminalConfig();
        invalidConfig.setSelectionMode(TerminalSelectionColorResolver.MODE_CUSTOM);
        invalidConfig.setSelectionColor("INVALID_HEX");
        invalidConfig.setSelectionOpacity(-0.5f); // 越界负值
        TerminalSelectionColorResolver.ResolvedSelectionStyle fallbackResolved =
                TerminalSelectionColorResolver.resolve(invalidConfig, false, true);

        assertNotNull(fallbackResolved);
        // 回退默认 RGB (37, 85, 160)，透明度越界回退默认 0.65f (166)
        assertEquals(37, fallbackResolved.getBackground().getRed());
        assertEquals(85, fallbackResolved.getBackground().getGreen());
        assertEquals(160, fallbackResolved.getBackground().getBlue());
        assertEquals(166, fallbackResolved.getBackground().getAlpha());

        // 测试显式最低 5% 透明度
        invalidConfig.setSelectionOpacity(0.05f);
        TerminalSelectionColorResolver.ResolvedSelectionStyle minResolved =
                TerminalSelectionColorResolver.resolve(invalidConfig, false, true);
        assertEquals(13, minResolved.getBackground().getAlpha()); // 0.05 * 255 = 13
    }
}
