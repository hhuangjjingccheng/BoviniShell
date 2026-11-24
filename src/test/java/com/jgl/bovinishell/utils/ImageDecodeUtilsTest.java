package com.jgl.bovinishell.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("防 OOM 图像安全子采样解码工具单元测试")
public class ImageDecodeUtilsTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("验证超高分辨率图片的子采样步长计算能将单次解码控制在安全内存上限内")
    void testComputeSafeSubsamplingForLargeResolutions() {
        // 小图不子采样
        assertEquals(1, ImageDecodeUtils.computeSafeSubsampling(800, 600, 640));

        // 12000x8000 预览图 (maxDim=640): 长边 12000 / 1280 = 9
        int previewSub = ImageDecodeUtils.computeSafeSubsampling(12000, 8000, ImageDecodeUtils.PREVIEW_MAX_DIMENSION);
        assertTrue(previewSub >= 9, "12K 图预览子采样步长应 >= 9，实际: " + previewSub);

        // 12000x8000 (96MP) 即使 maxDim=2560，也受 800万像素上限保护 (sqrt(96M/8M) = 4)
        int wallpaperSub = ImageDecodeUtils.computeSafeSubsampling(12000, 8000, 2560);
        assertTrue(wallpaperSub >= 4, "96MP 壁纸原图受最大解码像素数保护，步长应 >= 4，实际: " + wallpaperSub);
    }

    @Test
    @DisplayName("验证实际大图解码能严格限制输出尺寸同时保留原始宽高元数据")
    void testDecodeWithOriginalSizeAndDownsampling() throws Exception {
        File largeImgFile = tempDir.resolve("high_res_wallpaper.jpg").toFile();
        BufferedImage src = new BufferedImage(3200, 1800, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = src.createGraphics();
        try {
            g.setColor(new Color(45, 90, 180));
            g.fillRect(0, 0, 3200, 1800);
        } finally {
            g.dispose();
        }
        assertTrue(ImageIO.write(src, "jpg", largeImgFile));
        src.flush();

        ImageDecodeUtils.DecodedImageResult res =
                ImageDecodeUtils.decodeWithOriginalSize(largeImgFile, ImageDecodeUtils.PREVIEW_MAX_DIMENSION);
        assertNotNull(res, "应成功解码高分辨率 JPEG");
        assertNotNull(res.image());
        assertEquals(3200, res.originalWidth(), "应保留真实原始宽度");
        assertEquals(1800, res.originalHeight(), "应保留真实原始高度");
        assertTrue(res.image().getWidth() <= ImageDecodeUtils.PREVIEW_MAX_DIMENSION,
                "输出宽度不得超过 PREVIEW_MAX_DIMENSION");
        assertTrue(res.image().getHeight() <= ImageDecodeUtils.PREVIEW_MAX_DIMENSION,
                "输出高度不得超过 PREVIEW_MAX_DIMENSION");
        res.image().flush();
    }

    @Test
    @DisplayName("验证多区域并发解码同一高分辨率壁纸时节流稳定无异常")
    void testConcurrentDownsampledDecoding() throws Exception {
        File imgFile = tempDir.resolve("concurrent_test.png").toFile();
        BufferedImage src = new BufferedImage(2400, 1600, BufferedImage.TYPE_INT_RGB);
        assertTrue(ImageIO.write(src, "png", imgFile));
        src.flush();

        try (ExecutorService pool = Executors.newFixedThreadPool(7)) {
            List<Callable<BufferedImage>> tasks = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                tasks.add(() -> ImageDecodeUtils.decodeDownsampled(imgFile, ImageDecodeUtils.PREVIEW_MAX_DIMENSION));
            }
            List<Future<BufferedImage>> futures = pool.invokeAll(tasks);
            for (Future<BufferedImage> f : futures) {
                BufferedImage img = f.get();
                assertNotNull(img);
                assertTrue(Math.max(img.getWidth(), img.getHeight()) <= ImageDecodeUtils.PREVIEW_MAX_DIMENSION);
                img.flush();
            }
        }
    }
}
