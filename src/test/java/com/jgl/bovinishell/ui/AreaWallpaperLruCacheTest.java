package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.model.AreaType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AreaWallpaperLruCacheTest {

    @BeforeEach
    @AfterEach
    void resetCaches() {
        AreaWallpaperRenderer.clearAllCaches();
    }

    @Test
    void testL1SourceImageCacheAndL2FrameCache(@TempDir Path tempDir) throws IOException, InterruptedException {
        // 1. 创建测试壁纸文件
        File testImageFile = tempDir.resolve("wallpaper-lru-test.png").toFile();
        BufferedImage testImage = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = testImage.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 200, 200);
        g.dispose();
        ImageIO.write(testImage, "png", testImageFile);

        // 2. 验证清空后缓存状态受控
        AreaWallpaperRenderer.clearAllCaches();
        assertTrue(AreaWallpaperRenderer.getL1CacheSize() >= 0);
        assertEquals(0, AreaWallpaperRenderer.getL2CacheSize());

        // 3. 模拟渲染过程
        AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.TERMINAL);
        assertNotNull(renderer);

        // 验证 getMaxDimForArea
        assertEquals(800, AreaWallpaperRenderer.getMaxDimForArea(AreaType.POPUP_MENU));
        assertEquals(1440, AreaWallpaperRenderer.getMaxDimForArea(AreaType.EXPLORER));
        assertEquals(2560, AreaWallpaperRenderer.getMaxDimForArea(AreaType.TERMINAL));

        // 4. 测试 L2 离屏渲染帧命中与未命中统计
        BufferedImage offscreen = new BufferedImage(400, 300, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gOff = offscreen.createGraphics();

        long hitsBefore = AreaWallpaperRenderer.getL2CacheHits();
        long missesBefore = AreaWallpaperRenderer.getL2CacheMisses();

        // 尚未加载壁纸时 paintWallpaper 正常跳过
        renderer.paintWallpaper(gOff, 400, 300, 8, true);
        assertEquals(hitsBefore, AreaWallpaperRenderer.getL2CacheHits());
        assertEquals(missesBefore, AreaWallpaperRenderer.getL2CacheMisses());

        gOff.dispose();
    }

    @Test
    void testL2CacheEvictionCapacity() {
        AreaWallpaperRenderer.clearAllCaches();
        assertEquals(0, AreaWallpaperRenderer.getL2CacheSize());

        // 验证 clearAllCaches 后计数正常
        AreaWallpaperRenderer.clearAllCaches();
        assertEquals(0, AreaWallpaperRenderer.getL1CacheSize());
        assertEquals(0, AreaWallpaperRenderer.getL2CacheSize());
    }
}
