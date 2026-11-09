package com.jgl.bovinishell.ui.render;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.Transparency;
import java.awt.image.BufferedImage;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * 跨平台 GPU 硬件加速渲染管线引导器 (GpuRenderPipeline)。
 * <p>
 * 零第三方依赖地充分挖掘 JDK 21 内置 Java2D 硬件加速后端：
 * <ul>
 *   <li><b>macOS</b>：激活 Apple Metal 渲染管线（{@code sun.java2d.metal=true}）；</li>
 *   <li><b>Windows</b>：激活 Direct3D 9 管线 + 半透明图像显存加速 + 强制 VRAM 驻留；</li>
 *   <li><b>Linux</b>：激活 XRender 硬件合成扩展管线；</li>
 *   <li><b>VRAM 纹理缓存</b>：将缩放后的壁纸与离屏缓存转换为与当前屏幕设备兼容、
 *       并提升加速优先级的托管图像（Managed Image），使其常驻 GPU 显存纹理，消除每帧 CPU→GPU 上传带宽。</li>
 * </ul>
 * 用户若已通过 {@code -Dsun.java2d.*} 显式指定任意参数，则严格尊重用户配置，不做任何覆盖。
 */
public final class GpuRenderPipeline {
    private static final Logger log = LoggerFactory.getLogger(GpuRenderPipeline.class);

    /**
     * 允许用户显式关闭本引导器的系统属性开关。
     */
    public static final String DISABLE_PROPERTY = "bovinishell.gpu.disable";

    private static volatile boolean bootstrapped = false;

    /**
     * 仅供单元测试重置引导标志位。
     */
    public static void resetBootstrapForTesting() {
        bootstrapped = false;
    }

    /**
     * 当前进程实际生效的 Java2D 渲染管线类型。
     */
    public enum GpuPipelineType {
        /**
         * Apple Metal（macOS）
         */
        METAL("Apple Metal"),
        /**
         * Microsoft Direct3D（Windows）
         */
        DIRECT3D("Direct3D"),
        /**
         * X Rendering Extension（Linux）
         */
        XRENDER("XRender"),
        /**
         * OpenGL 通用管线
         */
        OPENGL("OpenGL"),
        /**
         * 无头环境（CI / 单元测试）
         */
        HEADLESS("Headless"),
        /**
         * 纯 CPU 软件光栅化
         */
        SOFTWARE("Software");

        private final String displayName;

        GpuPipelineType(String displayName) {
            this.displayName = displayName;
        }

        /**
         * 获取管线的人类可读名称。
         *
         * @return 展示名称
         */
        public String getDisplayName() {
            return displayName;
        }
    }

    private GpuRenderPipeline() {
    }

    /**
     * 在任何 AWT/Swing 工具包初始化之前调用，按操作系统注入最优 Java2D 硬件加速系统属性。
     * <p>
     * 必须作为 {@code main} 方法的首批语句执行；重复调用为幂等空操作。
     */
    public static void bootstrapHardwarePipeline() {
        if (bootstrapped) {
            return;
        }
        bootstrapped = true;
        if (Boolean.getBoolean(DISABLE_PROPERTY)) {
            log.info("GPU 硬件加速渲染管线引导已被用户通过 -D{}=true 显式关闭", DISABLE_PROPERTY);
            return;
        }
        if (Boolean.getBoolean("java.awt.headless")) {
            log.debug("当前处于无头环境，跳过 GPU 渲染管线引导");
            return;
        }
        Map<String, String> props = resolveRecommendedProperties(System.getProperty("os.name", ""));
        props.forEach((key, value) -> applyIfAbsent(key, value, System::getProperty));
        log.info("GPU 硬件加速渲染管线引导完成: os={}, props={}", System.getProperty("os.name"), props);
    }

    /**
     * 根据操作系统名称计算推荐的 Java2D 硬件加速系统属性集合（纯函数，便于单元测试）。
     *
     * @param osName 操作系统名称（{@code os.name}）
     * @return 推荐属性键值表（不可变）
     */
    public static Map<String, String> resolveRecommendedProperties(String osName) {
        String os = osName != null ? osName.toLowerCase(Locale.ROOT) : "";
        if (os.contains("mac")) {
            return Map.of("sun.java2d.metal", "true");
        }
        if (os.contains("win")) {
            return Map.of(
                    "sun.java2d.d3d", "true",
                    "sun.java2d.translaccel", "true",
                    "sun.java2d.ddforcevram", "true"
            );
        }
        if (os.contains("linux") || os.contains("nux") || os.contains("bsd")) {
            return Map.of("sun.java2d.xrender", "true");
        }
        return Map.of();
    }

    /**
     * 仅当用户未显式配置该系统属性时才写入推荐值。
     *
     * @param key          属性键
     * @param value        推荐值
     * @param currentValue 当前属性读取函数
     * @return 实际写入返回 true，尊重用户已有配置返回 false
     */
    public static boolean applyIfAbsent(String key, String value, Function<String, String> currentValue) {
        String existing = currentValue.apply(key);
        if (existing != null && !existing.isBlank()) {
            log.debug("尊重用户显式 Java2D 配置: {}={}", key, existing);
            return false;
        }
        System.setProperty(key, value);
        return true;
    }

    /**
     * 探测当前进程实际生效的 Java2D 渲染管线。
     *
     * @return 管线类型
     */
    public static GpuPipelineType detectActivePipeline() {
        if (GraphicsEnvironment.isHeadless()) {
            return GpuPipelineType.HEADLESS;
        }
        try {
            GraphicsConfiguration gc = GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .getDefaultScreenDevice()
                    .getDefaultConfiguration();
            String gcClass = gc.getClass().getName().toLowerCase(Locale.ROOT);
            GpuPipelineType byClass = classifyGraphicsConfigClass(gcClass);
            if (byClass != GpuPipelineType.SOFTWARE) {
                return byClass;
            }
        } catch (Exception e) {
            log.debug("探测 GraphicsConfiguration 渲染管线失败: {}", e.getMessage());
        }
        return GpuPipelineType.SOFTWARE;
    }

    /**
     * 根据 {@link GraphicsConfiguration} 实现类全名推断渲染管线类型（纯函数，便于单元测试）。
     *
     * @param gcClassNameLower 小写的实现类全名
     * @return 管线类型
     */
    public static GpuPipelineType classifyGraphicsConfigClass(String gcClassNameLower) {
        if (gcClassNameLower == null) {
            return GpuPipelineType.SOFTWARE;
        }
        if (gcClassNameLower.contains("mtl")) {
            return GpuPipelineType.METAL;
        }
        if (gcClassNameLower.contains("d3d")) {
            return GpuPipelineType.DIRECT3D;
        }
        if (gcClassNameLower.contains("xr")) {
            return GpuPipelineType.XRENDER;
        }
        if (gcClassNameLower.contains("ogl") || gcClassNameLower.contains("cgl") || gcClassNameLower.contains("glx")) {
            return GpuPipelineType.OPENGL;
        }
        return GpuPipelineType.SOFTWARE;
    }

    /**
     * 获取当前渲染管线状态摘要文本（用于设置面板展示）。
     *
     * @return 管线摘要
     */
    public static String describeActivePipeline() {
        GpuPipelineType type = detectActivePipeline();
        boolean accelerated = type == GpuPipelineType.METAL
                || type == GpuPipelineType.DIRECT3D
                || type == GpuPipelineType.XRENDER
                || type == GpuPipelineType.OPENGL;
        return type.getDisplayName() + (accelerated ? " ✓" : "");
    }

    /**
     * 将任意 {@link BufferedImage} 转换为与当前屏幕设备兼容、并提升加速优先级的半透明托管图像，
     * 使 Java2D 硬件管线将其缓存为 GPU 显存纹理。无头环境或异常时安全回退为原图。
     *
     * @param src 源图像
     * @return 显存加速兼容图像（或原图）
     */
    public static BufferedImage toCompatibleAcceleratedImage(BufferedImage src) {
        if (src == null) {
            return null;
        }
        if (GraphicsEnvironment.isHeadless()) {
            src.setAccelerationPriority(1.0f);
            return src;
        }
        try {
            GraphicsConfiguration gc = GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .getDefaultScreenDevice()
                    .getDefaultConfiguration();
            if (src.getColorModel().equals(gc.getColorModel(Transparency.TRANSLUCENT))) {
                src.setAccelerationPriority(1.0f);
                return src;
            }
            BufferedImage compatible = gc.createCompatibleImage(src.getWidth(), src.getHeight(), Transparency.TRANSLUCENT);
            Graphics2D g2 = compatible.createGraphics();
            try {
                g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_SPEED);
                g2.drawImage(src, 0, 0, null);
            } finally {
                g2.dispose();
            }
            compatible.setAccelerationPriority(1.0f);
            return compatible;
        } catch (Exception e) {
            log.debug("转换 GPU 显存兼容图像失败，回退为原始图像: {}", e.getMessage());
            return src;
        }
    }

    /**
     * 创建与当前屏幕设备兼容的半透明离屏缓存图像（无头环境回退为 {@code TYPE_INT_ARGB}）。
     *
     * @param width  像素宽度
     * @param height 像素高度
     * @return 兼容离屏图像
     */
    public static BufferedImage createCompatibleTranslucentImage(int width, int height) {
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        if (!GraphicsEnvironment.isHeadless()) {
            try {
                GraphicsConfiguration gc = GraphicsEnvironment.getLocalGraphicsEnvironment()
                        .getDefaultScreenDevice()
                        .getDefaultConfiguration();
                BufferedImage img = gc.createCompatibleImage(w, h, Transparency.TRANSLUCENT);
                img.setAccelerationPriority(1.0f);
                return img;
            } catch (Exception e) {
                log.debug("创建兼容离屏图像失败，回退为 TYPE_INT_ARGB: {}", e.getMessage());
            }
        }
        BufferedImage fallback = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        fallback.setAccelerationPriority(1.0f);
        return fallback;
    }
}
