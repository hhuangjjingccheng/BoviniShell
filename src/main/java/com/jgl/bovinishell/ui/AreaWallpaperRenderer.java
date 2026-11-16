package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.render.GpuRenderPipeline;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 区域背景壁纸通用渲染与缓存管理器 (AreaWallpaperRenderer)。
 * <p>
 * 为四大工作区提供独立、高质量的背景壁纸解析、图像缓存、缩放绘制与动态热更新能力：
 * <ul>
 *   <li>{@link AreaType#TERMINAL}: 终端工作区</li>
 *   <li>{@link AreaType#EXPLORER}: 左侧资源管理器区域</li>
 *   <li>{@link AreaType#SYSTEM_INFO}: 右侧系统信息与通知区域</li>
 *   <li>{@link AreaType#SFTP}: 底部 SFTP 双栏文件浏览器与命令编辑器区域</li>
 * </ul>
 */
public class AreaWallpaperRenderer {
    private static final Logger log = LoggerFactory.getLogger(AreaWallpaperRenderer.class);
    private static final Map<AreaType, AreaWallpaperRenderer> INSTANCES = new EnumMap<>(AreaType.class);

    static {
        for (AreaType type : AreaType.values()) {
            INSTANCES.put(type, new AreaWallpaperRenderer(type));
        }
    }

    /**
     * 获取指定区域的壁纸渲染管理器单例实例。
     *
     * @param areaType 区域类型
     * @return 对应区域的 AreaWallpaperRenderer 实例
     */
    public static AreaWallpaperRenderer forArea(AreaType areaType) {
        if (areaType == null) {
            areaType = AreaType.TERMINAL;
        }
        return INSTANCES.get(areaType);
    }

    /**
     * 应用程序冷启动阶段全局预热预加载所有已配置区域背景壁纸。
     * 在后台 IO 线程池并发解码并提前生成 GPU 显存纹理，确保窗口首帧呈现即具有完备壁纸视效，杜绝首次绘制竞争与卡顿。
     */
    public static void preloadAllConfiguredWallpapers() {
        for (AreaWallpaperRenderer renderer : INSTANCES.values()) {
            renderer.reloadWallpaperConfig();
        }
    }

    private final AreaType areaType;
    private volatile String wallpaperPath = "";
    private volatile float wallpaperOpacity = 0.25f;
    private volatile String wallpaperStyle = "COVER";
    private volatile BufferedImage wallpaperImage = null;
    private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();
    private final List<WeakListener> weakListeners = new CopyOnWriteArrayList<>();

    private record WeakListener(java.lang.ref.WeakReference<Object> ownerRef, Runnable delegate) {
        boolean isDead() {
            return ownerRef.get() == null;
        }
    }

    // 预缩放与遮罩合成离屏缓存，避免 JPopupMenu / 面板重绘时在 EDT 每帧对高分辨率原图重复执行双线性插值缩放
    private volatile BufferedImage cachedRenderedWallpaper;
    private volatile BufferedImage cachedSourceImage;
    private volatile int cachedPixelW = -1;
    private volatile int cachedPixelH = -1;
    private volatile int cachedLogicW = -1;
    private volatile int cachedLogicH = -1;
    private volatile int cachedArc = -1;
    private volatile boolean cachedDark = false;
    private volatile float cachedOpacity = -1f;
    private volatile String cachedStyle = "";
    private volatile int cachedBaseBgRgb = 0;
    private volatile int lastLogicW = -1;
    private volatile int lastLogicH = -1;

    private void invalidateRenderCache() {
        cachedRenderedWallpaper = null;
        cachedSourceImage = null;
        lastLogicW = -1;
        lastLogicH = -1;
    }

    private AreaWallpaperRenderer(AreaType areaType) {
        this.areaType = areaType;
        reloadWallpaperConfig();
        EventBusManager.subscribe(AppConfigChangedEvent.class, event -> reloadWallpaperConfig());
    }

    public AreaType getAreaType() {
        return areaType;
    }

    /**
     * 注册壁纸变更监听器（当壁纸图片加载完成或配置改变时触发回调）
     */
    public void addChangeListener(Runnable listener) {
        if (listener != null && !changeListeners.contains(listener)) {
            changeListeners.add(listener);
        }
    }

    /**
     * 弱引用注册壁纸变更监听器（绑定拥有者对象）。
     * 当拥有者（如 SwingTerminalPanel / SftpFileEditorPanel）被关闭并由垃圾回收时，自动移除失效监听，杜绝内存泄漏。
     */
    public void addWeakChangeListener(Object owner, Runnable listener) {
        if (owner == null || listener == null) return;
        weakListeners.add(new WeakListener(new java.lang.ref.WeakReference<>(owner), listener));
    }

    /**
     * 移除壁纸变更监听器
     */
    public void removeChangeListener(Runnable listener) {
        if (listener != null) {
            changeListeners.remove(listener);
            weakListeners.removeIf(wl -> wl.delegate() == listener);
        }
    }

    /**
     * 移除指定拥有者绑定的弱引用监听器
     */
    public void removeWeakChangeListener(Object owner) {
        if (owner == null) return;
        weakListeners.removeIf(wl -> {
            Object o = wl.ownerRef().get();
            return o == null || o == owner;
        });
    }

    private void notifyChange() {
        SwingUtilities.invokeLater(() -> {
            for (Runnable listener : changeListeners) {
                try {
                    listener.run();
                } catch (Exception e) {
                    log.debug("Wallpaper change listener execution error in area: {}", areaType, e);
                }
            }
            List<WeakListener> deadListeners = null;
            for (WeakListener wl : weakListeners) {
                if (wl.isDead()) {
                    if (deadListeners == null) deadListeners = new java.util.ArrayList<>();
                    deadListeners.add(wl);
                } else {
                    try {
                        wl.delegate().run();
                    } catch (Exception e) {
                        log.debug("Wallpaper weak change listener execution error in area: {}", areaType, e);
                    }
                }
            }
            if (deadListeners != null) {
                weakListeners.removeAll(deadListeners);
            }
        });
    }

    /**
     * 从持久化配置中重新加载本区域壁纸设置与图片文件
     */
    public synchronized void reloadWallpaperConfig() {
        AppConfig config = AppConfigManager.loadConfig();
        if (config == null) return;

        String path = config.getAreaBackgroundImagePath(areaType);
        path = path != null ? path.trim() : "";
        float opacity = config.getAreaBackgroundOpacity(areaType);
        String style = config.getAreaBackgroundStyle(areaType);
        style = style != null ? style.trim() : "COVER";

        this.wallpaperOpacity = opacity;
        this.wallpaperStyle = style;
        invalidateRenderCache();

        if (path.isEmpty()) {
            this.wallpaperPath = "";
            this.wallpaperImage = null;
            notifyChange();
            return;
        }

        if (path.equals(this.wallpaperPath) && this.wallpaperImage != null) {
            notifyChange();
            return;
        }

        this.wallpaperPath = path;
        File file = new File(path);
        if (!file.exists() || !file.isFile() || !file.canRead()) {
            log.warn("[{}] 区域背景壁纸文件不存在或不可读: {}", areaType, path);
            this.wallpaperImage = null;
            notifyChange();
            return;
        }

        final String targetPath = path;
        AppExecutors.io().execute(() -> {
            try {
                BufferedImage rawImg = ImageIO.read(file);
                if (rawImg == null) {
                    log.warn("[{}] 背景壁纸文件无法被 ImageIO 解析解码 (返回 null，格式不受支持或文件损坏): {}", areaType, targetPath);
                    synchronized (AreaWallpaperRenderer.this) {
                        if (targetPath.equals(wallpaperPath)) {
                            wallpaperImage = null;
                            invalidateRenderCache();
                        }
                    }
                    notifyChange();
                    return;
                }
                // 预缩放后转换为屏幕设备兼容的托管图像，使其常驻 GPU 显存纹理（Metal / Direct3D / XRender）
                BufferedImage optimizedImg = GpuRenderPipeline.toCompatibleAcceleratedImage(
                        prepareOptimizedSourceImage(rawImg, areaType));
                synchronized (AreaWallpaperRenderer.this) {
                    if (targetPath.equals(wallpaperPath)) {
                        wallpaperImage = optimizedImg;
                        invalidateRenderCache();
                    }
                }
                notifyChange();
            } catch (IOException e) {
                log.error("[{}] 读取区域背景壁纸异常: {}", areaType, targetPath, e);
                synchronized (AreaWallpaperRenderer.this) {
                    if (targetPath.equals(wallpaperPath)) {
                        wallpaperImage = null;
                        invalidateRenderCache();
                    }
                }
                notifyChange();
            }
        });
    }

    /**
     * 在后台 IO 线程将解码后的原始图像（通常为非加速的 TYPE_3BYTE_BGR 2K/4K 大图）
     * 预缩放并转换为与 macOS Metal / Java2D 硬件管线兼容的 TYPE_INT_ARGB_PRE 格式，
     * 避免首次在 EDT 渲染弹出菜单或面板时因同步转换色彩空间与大幅缩图引发卡顿。
     */
    private static BufferedImage prepareOptimizedSourceImage(BufferedImage raw, AreaType areaType) {
        if (raw == null) {
            return null;
        }
        int srcW = raw.getWidth();
        int srcH = raw.getHeight();
        if (srcW <= 0 || srcH <= 0) {
            return raw;
        }
        int maxDim = switch (areaType) {
            case POPUP_MENU, FLOATING_POPOVER -> 800;
            case EXPLORER, SYSTEM_INFO -> 1440;
            default -> 2560;
        };
        double scale = 1.0;
        int maxSrc = Math.max(srcW, srcH);
        if (maxSrc > maxDim) {
            scale = (double) maxDim / maxSrc;
        }
        int dstW = Math.max(1, (int) Math.round(srcW * scale));
        int dstH = Math.max(1, (int) Math.round(srcH * scale));
        if (dstW == srcW && dstH == srcH && raw.getType() == BufferedImage.TYPE_INT_ARGB_PRE) {
            return raw;
        }
        BufferedImage compatible = new BufferedImage(dstW, dstH, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g2 = compatible.createGraphics();
        try {
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2.drawImage(raw, 0, 0, dstW, dstH, null);
        } finally {
            g2.dispose();
        }
        return compatible;
    }

    public boolean hasWallpaper() {
        return wallpaperImage != null && wallpaperPath != null && !wallpaperPath.isEmpty();
    }

    /**
     * 判断当前区域是否配置了有效的壁纸路径（无论底层图片是否已完成异步 IO 解码）
     */
    public boolean hasWallpaperConfigured() {
        return wallpaperPath != null && !wallpaperPath.trim().isEmpty();
    }

    public String getWallpaperPath() {
        return wallpaperPath;
    }

    public float getWallpaperOpacity() {
        return wallpaperOpacity;
    }

    public String getWallpaperStyle() {
        return wallpaperStyle;
    }

    public BufferedImage getWallpaperImage() {
        return wallpaperImage;
    }

    /**
     * 在指定容器与裁剪范围内统一绘制贯通大壁纸及半透明对比度遮罩
     *
     * @param g      Graphics 绘图上下文
     * @param w      宽度
     * @param h      高度
     * @param arc    圆角弧度 (0 为无圆角裁剪)
     * @param isDark 是否为暗色主题
     */
    public void paintWallpaper(Graphics g, int w, int h, int arc, boolean isDark) {
        if (!hasWallpaper() || w <= 0 || h <= 0) return;
        BufferedImage img = wallpaperImage;
        if (img == null) return;

        Color baseBg = isDark ? ThemeUtils.getCardBackgroundColor() : Color.WHITE;
        String style = wallpaperStyle != null ? wallpaperStyle.toUpperCase() : "COVER";
        float opacity = wallpaperOpacity;

        double sx = 1.0;
        double sy = 1.0;
        if (g instanceof Graphics2D g2d) {
            AffineTransform tx = g2d.getTransform();
            double txSx = Math.abs(tx.getScaleX());
            double txSy = Math.abs(tx.getScaleY());
            if (txSx > 0 && !Double.isNaN(txSx)) sx = txSx;
            if (txSy > 0 && !Double.isNaN(txSy)) sy = txSy;
        }
        int pixelW = Math.max(1, (int) Math.round(w * sx));
        int pixelH = Math.max(1, (int) Math.round(h * sy));

        boolean sizeChanged = (lastLogicW != w || lastLogicH != h);
        lastLogicW = w;
        lastLogicH = h;

        if (pixelW <= 4096 && pixelH <= 4096) {
            BufferedImage rendered = cachedRenderedWallpaper;
            boolean paramsMatch = (rendered != null
                    && cachedSourceImage == img
                    && cachedPixelW == pixelW
                    && cachedPixelH == pixelH
                    && cachedLogicW == w
                    && cachedLogicH == h
                    && cachedArc == arc
                    && cachedDark == isDark
                    && Float.compare(cachedOpacity, opacity) == 0
                    && Objects.equals(cachedStyle, style)
                    && cachedBaseBgRgb == baseBg.getRGB());

            if (paramsMatch) {
                g.drawImage(rendered, 0, 0, w, h, null);
                return;
            }

            // 动态拖拽或双击窗口缩放过渡期：尺寸持续快速变动，直接利用 Metal/GPU 硬件纹理快速上屏，彻底消除每帧 20MB 缓冲分配与 GC 掉帧
            if (sizeChanged) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    renderWallpaperDirect(g2, w, h, arc, baseBg, img, style, opacity);
                } finally {
                    g2.dispose();
                }
                return;
            }

            // 窗口尺寸稳定后：生成当前静态尺寸的托管显存离屏缓冲，供后续高频局部刷新极速复用
            rendered = GpuRenderPipeline.createCompatibleTranslucentImage(pixelW, pixelH);
            Graphics2D gOff = rendered.createGraphics();
            try {
                if (sx != 1.0 || sy != 1.0) {
                    gOff.scale(sx, sy);
                }
                renderWallpaperDirect(gOff, w, h, arc, baseBg, img, style, opacity);
            } finally {
                gOff.dispose();
            }
            cachedSourceImage = img;
            cachedPixelW = pixelW;
            cachedPixelH = pixelH;
            cachedLogicW = w;
            cachedLogicH = h;
            cachedArc = arc;
            cachedDark = isDark;
            cachedOpacity = opacity;
            cachedStyle = style;
            cachedBaseBgRgb = baseBg.getRGB();
            cachedRenderedWallpaper = rendered;

            g.drawImage(rendered, 0, 0, w, h, null);
            return;
        }

        Graphics2D g2 = (Graphics2D) g.create();
        try {
            renderWallpaperDirect(g2, w, h, arc, baseBg, img, style, opacity);
        } finally {
            g2.dispose();
        }
    }

    private void renderWallpaperDirect(Graphics2D g2, int w, int h, int arc, Color baseBg,
                                       BufferedImage img, String style, float opacity) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        if (arc > 0) {
            g2.clip(ThemeUtils.createCardClip(w, h, arc));
        }

        // 1. 底层基底卡片色彩
        g2.setColor(baseBg);
        g2.fillRect(0, 0, w, h);

        // 2. 根据样式模式计算缩放与平铺几何
        int imgW = img.getWidth();
        int imgH = img.getHeight();
        if (imgW > 0 && imgH > 0) {
            int drawX = 0, drawY = 0, drawW = w, drawH = h;
            switch (style) {
                case "CONTAIN": {
                    double scale = Math.min((double) w / imgW, (double) h / imgH);
                    drawW = (int) Math.round(imgW * scale);
                    drawH = (int) Math.round(imgH * scale);
                    drawX = (w - drawW) / 2;
                    drawY = (h - drawH) / 2;
                    break;
                }
                case "CENTER": {
                    drawW = imgW;
                    drawH = imgH;
                    drawX = (w - drawW) / 2;
                    drawY = (h - drawH) / 2;
                    break;
                }
                case "STRETCH": {
                    drawW = w;
                    drawH = h;
                    drawX = 0;
                    drawY = 0;
                    break;
                }
                case "COVER":
                default: {
                    double scale = Math.max((double) w / imgW, (double) h / imgH);
                    drawW = (int) Math.round(imgW * scale);
                    drawH = (int) Math.round(imgH * scale);
                    drawX = (w - drawW) / 2;
                    drawY = (h - drawH) / 2;
                    break;
                }
            }
            g2.drawImage(img, drawX, drawY, drawW, drawH, null);

            // 3. 叠加半透明暗化/亮化遮罩，兼顾壁纸视觉美感与字符极致清晰度
            float maskAlpha = Math.max(0.0f, Math.min(1.0f, 1.0f - opacity));
            if (maskAlpha > 0.01f) {
                int alpha = Math.min(255, Math.round(maskAlpha * 255));
                Color maskColor = new Color(baseBg.getRed(), baseBg.getGreen(), baseBg.getBlue(), alpha);
                g2.setColor(maskColor);
                g2.fillRect(0, 0, w, h);
            }
        }
    }
}
