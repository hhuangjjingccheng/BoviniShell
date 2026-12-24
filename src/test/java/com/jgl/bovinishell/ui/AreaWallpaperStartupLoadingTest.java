package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 区域背景壁纸冷启动预热加载与面板防透底底座架构测试。
 */
public class AreaWallpaperStartupLoadingTest {

    @TempDir
    Path tempDir;

    private File testImageFile;

    @BeforeEach
    void setUp() throws Exception {
        AppContext.init();
        // 本用例断言暗色卡片基底，显式固定深色主题，避免受其他用例遗留的主题状态影响
        ThemeUtils.setCurrentThemeOverride(AppConstants.THEME_DARK);
        ThemeUtils.initLookAndFeel();

        // 创建临时有效壁纸图像
        testImageFile = new File(tempDir.toFile(), "startup_test_wp.png");
        BufferedImage sample = new BufferedImage(200, 400, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sample.createGraphics();
        g.setColor(new Color(60, 80, 120));
        g.fillRect(0, 0, 200, 400);
        g.dispose();
        ImageIO.write(sample, "png", testImageFile);
    }

    @AfterEach
    void tearDown() {
        ThemeUtils.resetThemeOverride();
    }

    @Test
    void testPreloadAllConfiguredWallpapers() {
        assertDoesNotThrow(AreaWallpaperRenderer::preloadAllConfiguredWallpapers);
    }

    @Test
    void testExplorerPanelPaintsSolidCardWithoutTranslucencyHole() {
        ExplorerPanel panel = new ExplorerPanel();
        panel.setSize(new Dimension(150, 600));
        panel.doLayout();

        BufferedImage canvas = new BufferedImage(150, 600, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = canvas.createGraphics();
        panel.paint(g2);
        g2.dispose();

        // 验证中心点像素具有 100% 原始不透明度 (Alpha = 255)，杜绝穿透到 macOS NSVisualEffectView 浅灰底
        int centerPixel = canvas.getRGB(75, 300);
        int alpha = (centerPixel >> 24) & 0xFF;
        assertEquals(255, alpha, "ExplorerPanel 卡片中心点必须具备 100% 不透明物理底座，杜绝透视底色");

        // 验证暗色模式下底座为暗色系（RGB 均低于 100），杜绝白底或亮灰底 (#E0E3EA)
        int r = (centerPixel >> 16) & 0xFF;
        int g = (centerPixel >> 8) & 0xFF;
        int b = centerPixel & 0xFF;
        assertTrue(r < 100 && g < 100 && b < 100,
                String.format("冷启动或未完成解码期间必须坚实呈现暗色卡片基底，实际 RGB=(%d, %d, %d)", r, g, b));
    }
}
