package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.ui.render.GpuRenderPipeline;
import com.jgl.bovinishell.ui.render.GpuRenderPipeline.GpuPipelineType;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 跨平台 GPU 硬件加速渲染管线引导器单元测试。
 */
class GpuRenderPipelineTest {

    @Test
    void testRecommendedPropertiesPerOperatingSystem() {
        Map<String, String> mac = GpuRenderPipeline.resolveRecommendedProperties("Mac OS X");
        assertEquals(Map.of("sun.java2d.metal", "true"), mac);

        Map<String, String> win = GpuRenderPipeline.resolveRecommendedProperties("Windows 11");
        assertEquals("true", win.get("sun.java2d.d3d"));
        assertEquals("true", win.get("sun.java2d.translaccel"));
        assertEquals("true", win.get("sun.java2d.ddforcevram"));

        Map<String, String> linux = GpuRenderPipeline.resolveRecommendedProperties("Linux");
        assertEquals(Map.of("sun.java2d.xrender", "true"), linux);

        assertTrue(GpuRenderPipeline.resolveRecommendedProperties("SunOS").isEmpty());
        assertTrue(GpuRenderPipeline.resolveRecommendedProperties(null).isEmpty());
    }

    @Test
    void testClassifyGraphicsConfigurationImplementation() {
        assertEquals(GpuPipelineType.METAL, GpuRenderPipeline.classifyGraphicsConfigClass("sun.java2d.metal.mtlgraphicsconfig"));
        assertEquals(GpuPipelineType.DIRECT3D, GpuRenderPipeline.classifyGraphicsConfigClass("sun.java2d.d3d.d3dgraphicsconfig"));
        assertEquals(GpuPipelineType.XRENDER, GpuRenderPipeline.classifyGraphicsConfigClass("sun.java2d.xr.xrgraphicsconfig"));
        assertEquals(GpuPipelineType.OPENGL, GpuRenderPipeline.classifyGraphicsConfigClass("sun.java2d.opengl.glxgraphicsconfig"));
        assertEquals(GpuPipelineType.SOFTWARE, GpuRenderPipeline.classifyGraphicsConfigClass("sun.awt.win32graphicsconfig"));
        assertEquals(GpuPipelineType.SOFTWARE, GpuRenderPipeline.classifyGraphicsConfigClass(null));
        GpuPipelineType active = GpuRenderPipeline.detectActivePipeline();
        assertNotNull(active);
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            assertEquals(GpuPipelineType.HEADLESS, active, "无头环境应识别为 HEADLESS 管线");
        }
        assertFalse(GpuRenderPipeline.describeActivePipeline().isBlank());
    }

    @Test
    void testAcceleratedImageConversionPreservesPixelsInHeadless() {
        assertNull(GpuRenderPipeline.toCompatibleAcceleratedImage(null));

        BufferedImage src = new BufferedImage(32, 16, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = src.createGraphics();
        try {
            g.setColor(new Color(30, 144, 255, 200));
            g.fillRect(0, 0, 32, 16);
        } finally {
            g.dispose();
        }
        BufferedImage converted = GpuRenderPipeline.toCompatibleAcceleratedImage(src);
        assertNotNull(converted);
        assertEquals(32, converted.getWidth());
        assertEquals(16, converted.getHeight());
        assertEquals(src.getRGB(5, 5), converted.getRGB(5, 5));
        assertEquals(1.0f, converted.getAccelerationPriority(), 0.0001f);

        BufferedImage offscreen = GpuRenderPipeline.createCompatibleTranslucentImage(0, -5);
        assertEquals(1, offscreen.getWidth());
        assertEquals(1, offscreen.getHeight());
        assertTrue(offscreen.getColorModel().hasAlpha());
    }

    @Test
    void testBootstrapLifecycleAndDisableFlag() {
        // 测试禁用开关生效且幂等
        System.setProperty(GpuRenderPipeline.DISABLE_PROPERTY, "true");
        try {
            GpuRenderPipeline.resetBootstrapForTesting();
            GpuRenderPipeline.bootstrapHardwarePipeline();
            GpuRenderPipeline.bootstrapHardwarePipeline();
        } finally {
            System.clearProperty(GpuRenderPipeline.DISABLE_PROPERTY);
            GpuRenderPipeline.resetBootstrapForTesting();
        }

        // 测试用户已有配置保护机制
        boolean applied = GpuRenderPipeline.applyIfAbsent("test.dummy.gpu.prop", "val1", k -> "existing");
        assertFalse(applied, "已存在的用户配置不应被覆盖");
        boolean fresh = GpuRenderPipeline.applyIfAbsent("test.dummy.gpu.prop.new", "val2", k -> null);
        assertTrue(fresh, "未存在的配置应允许注入");
        System.clearProperty("test.dummy.gpu.prop.new");
    }
}
