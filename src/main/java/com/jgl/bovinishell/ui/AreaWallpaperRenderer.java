package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.ui.render.GpuRenderPipeline;
import com.jgl.bovinishell.utils.ImageDecodeUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.ref.SoftReference;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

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

    // ==================== 多级壁纸 LRU 缓存架构 ====================

    /**
     * L1: 原始解码图像与硬件加速源图 LRU 缓存键
     */
    public record SourceImageKey(String filePath, long lastModified, int maxDim) {}

    /**
     * L2: 离屏缩放与遮罩合成渲染帧 LRU 缓存键
     */
    public record RenderFrameKey(
            AreaType areaType,
            String wallpaperPath,
            int pixelW,
            int pixelH,
            int logicW,
            int logicH,
            int arc,
            boolean isDark,
            float opacity,
            String style,
            int baseBgRgb
    ) {}

    private static final int L1_SOURCE_CACHE_CAPACITY = 8;
    private static final int L2_FRAME_CACHE_CAPACITY = 10;

    private static final ReentrantLock CACHE_LOCK = new ReentrantLock();
    private static final ReentrantLock SOURCE_LOAD_LOCK = new ReentrantLock();
    private static final Map<SourceImageKey, BufferedImage> L1_SOURCE_CACHE =
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<SourceImageKey, BufferedImage> eldest) {
                    return size() > L1_SOURCE_CACHE_CAPACITY;
                }
            };

    private static final Map<RenderFrameKey, SoftReference<BufferedImage>> L2_FRAME_CACHE =
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<RenderFrameKey, SoftReference<BufferedImage>> eldest) {
                    if (size() > L2_FRAME_CACHE_CAPACITY) {
                        SoftReference<BufferedImage> ref = eldest.getValue();
                        BufferedImage old = ref != null ? ref.get() : null;
                        if (old != null) {
                            old.flush();
                        }
                        return true;
                    }
                    return false;
                }
            };

    private static final AtomicLong L2_CACHE_HITS = new AtomicLong();
    private static final AtomicLong L2_CACHE_MISSES = new AtomicLong();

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

    /**
     * 仅清空二级离屏渲染帧缓存（L2），用于在内存吃紧时快速释放 Retina 离屏缓冲且不影响原图渲染。
     */
    public static void clearL2Cache() {
        CACHE_LOCK.lock();
        try {
            for (SoftReference<BufferedImage> ref : L2_FRAME_CACHE.values()) {
                BufferedImage img = ref != null ? ref.get() : null;
                if (img != null) {
                    img.flush();
                }
            }
            L2_FRAME_CACHE.clear();
        } finally {
            CACHE_LOCK.unlock();
        }
    }

    /**
     * 清空全局所有级别的壁纸缓存（L1 原图加速纹理与 L2 离屏渲染帧）。
     */
    public static void clearAllCaches() {
        CACHE_LOCK.lock();
        try {
            L1_SOURCE_CACHE.clear();
            for (SoftReference<BufferedImage> ref : L2_FRAME_CACHE.values()) {
                BufferedImage img = ref != null ? ref.get() : null;
                if (img != null) {
                    img.flush();
                }
            }
            L2_FRAME_CACHE.clear();
        } finally {
            CACHE_LOCK.unlock();
        }
        for (AreaWallpaperRenderer renderer : INSTANCES.values()) {
            renderer.lastLogicW = -1;
            renderer.lastLogicH = -1;
        }
    }

    public static int getL1CacheSize() {
        CACHE_LOCK.lock();
        try {
            return L1_SOURCE_CACHE.size();
        } finally {
            CACHE_LOCK.unlock();
        }
    }

    public static int getL2CacheSize() {
        CACHE_LOCK.lock();
        try {
            return L2_FRAME_CACHE.size();
        } finally {
            CACHE_LOCK.unlock();
        }
    }

    public static long getL2CacheHits() {
        return L2_CACHE_HITS.get();
    }

    public static long getL2CacheMisses() {
        return L2_CACHE_MISSES.get();
    }

    public static int getMaxDimForArea(AreaType areaType) {
        if (areaType == null) {
            return 2560;
        }
        return switch (areaType) {
            case POPUP_MENU, FLOATING_POPOVER -> 800;
            case EXPLORER, SYSTEM_INFO -> 1440;
            default -> 2560;
        };
    }

    private final AreaType areaType;
    private volatile String wallpaperPath = "";
    private volatile float wallpaperOpacity = 0.25f;
    private volatile String wallpaperStyle = "COVER";
    private volatile BufferedImage wallpaperImage = null;
    private final ReentrantLock wallpaperLock = new ReentrantLock();
    private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();
    private final List<WeakListener> weakListeners = new CopyOnWriteArrayList<>();

    private record WeakListener(WeakReference<Object> ownerRef, Runnable delegate) {
        boolean isDead() {
            return ownerRef.get() == null;
        }
    }

    private volatile int lastLogicW = -1;
    private volatile int lastLogicH = -1;
    private volatile long lastResizeTimestamp = 0;

    public void invalidateRenderCache() {
        CACHE_LOCK.lock();
        try {
            L2_FRAME_CACHE.entrySet().removeIf(entry -> entry.getKey().areaType() == areaType);
        } finally {
            CACHE_LOCK.unlock();
        }
        lastLogicW = -1;
        lastLogicH = -1;
        lastResizeTimestamp = 0;
    }

    private AreaWallpaperRenderer(AreaType areaType) {
        this.areaType = areaType;
        reloadWallpaperConfig();
        EventBusManager.subscribeWeak(this, AppConfigChangedEvent.class, event -> reloadWallpaperConfig());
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
                    if (deadListeners == null) deadListeners = new ArrayList<>();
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
    public void reloadWallpaperConfig() {
        AppConfig config = null;
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            if (repo != null) {
                config = repo.loadConfig();
            }
        } catch (Throwable t) {
            log.trace("获取 ConfigRepository 异常: {}", t.getMessage());
        }
        if (config == null) return;

        wallpaperLock.lock();
        File fileToLoad = null;
        String targetPath = null;
        try {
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
            fileToLoad = file;
            targetPath = path;
        } finally {
            wallpaperLock.unlock();
        }

        final File loadFile = fileToLoad;
        final String effectiveTargetPath = targetPath;
        AppExecutors.io().execute(() -> {
            try {
                long lastModified = loadFile.lastModified();
                int maxDim = getMaxDimForArea(areaType);
                SourceImageKey sourceKey = new SourceImageKey(effectiveTargetPath, lastModified, maxDim);

                BufferedImage optimizedImg;
                SOURCE_LOAD_LOCK.lock();
                try {
                    BufferedImage cachedSource;
                    CACHE_LOCK.lock();
                    try {
                        cachedSource = L1_SOURCE_CACHE.get(sourceKey);
                    } finally {
                        CACHE_LOCK.unlock();
                    }

                    if (cachedSource != null) {
                        optimizedImg = cachedSource;
                    } else {
                        BufferedImage rawImg = ImageDecodeUtils.decodeDownsampled(loadFile, maxDim);
                        if (rawImg == null) {
                            log.warn("[{}] 背景壁纸文件无法安全解码 (格式不受支持、文件损坏或内存受限): {}", areaType, effectiveTargetPath);
                            wallpaperLock.lock();
                            try {
                                if (effectiveTargetPath.equals(wallpaperPath)) {
                                    wallpaperImage = null;
                                    invalidateRenderCache();
                                }
                            } finally {
                                wallpaperLock.unlock();
                            }
                            notifyChange();
                            return;
                        }
                        // 预缩放后转换为屏幕设备兼容的托管图像，使其常驻 GPU 显存纹理（Metal / Direct3D / XRender）
                        BufferedImage prepared = prepareOptimizedSourceImage(rawImg, areaType);
                        if (prepared != rawImg) {
                            rawImg.flush();
                        }
                        optimizedImg = GpuRenderPipeline.toCompatibleAcceleratedImage(prepared);
                        if (optimizedImg != prepared && prepared != null) {
                            prepared.flush();
                        }
                        CACHE_LOCK.lock();
                        try {
                            L1_SOURCE_CACHE.put(sourceKey, optimizedImg);
                        } finally {
                            CACHE_LOCK.unlock();
                        }
                    }
                } finally {
                    SOURCE_LOAD_LOCK.unlock();
                }

                wallpaperLock.lock();
                try {
                    if (effectiveTargetPath.equals(wallpaperPath)) {
                        wallpaperImage = optimizedImg;
                        invalidateRenderCache();
                    }
                } finally {
                    wallpaperLock.unlock();
                }
                notifyChange();
            } catch (Throwable e) {
                log.error("[{}] 读取区域背景壁纸异常: {}", areaType, effectiveTargetPath, e);
                if (e instanceof OutOfMemoryError) {
                    clearL2Cache();
                }
                wallpaperLock.lock();
                try {
                    if (effectiveTargetPath.equals(wallpaperPath)) {
                        wallpaperImage = null;
                        invalidateRenderCache();
                    }
                } finally {
                    wallpaperLock.unlock();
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

    private void ensureConfigLoaded() {
        if (wallpaperPath == null) {
            reloadWallpaperConfig();
        }
    }

    public boolean hasWallpaper() {
        ensureConfigLoaded();
        return wallpaperImage != null && wallpaperPath != null && !wallpaperPath.isEmpty();
    }

    /**
     * 判断当前区域是否配置了有效的壁纸路径（无论底层图片是否已完成异步 IO 解码）
     */
    public boolean hasWallpaperConfigured() {
        ensureConfigLoaded();
        return wallpaperPath != null && !wallpaperPath.trim().isEmpty();
    }

    public String getWallpaperPath() {
        ensureConfigLoaded();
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

        long now = System.currentTimeMillis();
        boolean sizeChanged = (lastLogicW != w || lastLogicH != h);
        if (sizeChanged) {
            lastResizeTimestamp = now;
            lastLogicW = w;
            lastLogicH = h;
        }
        boolean isLiveResizing = sizeChanged || (now - lastResizeTimestamp < 350);

        if (pixelW <= 4096 && pixelH <= 4096) {
            RenderFrameKey frameKey = new RenderFrameKey(
                    areaType, wallpaperPath, pixelW, pixelH, w, h,
                    arc, isDark, opacity, style, baseBg.getRGB()
            );

            BufferedImage rendered = null;
            CACHE_LOCK.lock();
            try {
                SoftReference<BufferedImage> ref = L2_FRAME_CACHE.get(frameKey);
                if (ref != null) {
                    rendered = ref.get();
                    if (rendered == null) {
                        L2_FRAME_CACHE.remove(frameKey);
                    }
                }
            } finally {
                CACHE_LOCK.unlock();
            }

            if (rendered != null) {
                L2_CACHE_HITS.incrementAndGet();
                g.drawImage(rendered, 0, 0, w, h, null);
                return;
            }

            L2_CACHE_MISSES.incrementAndGet();

            // 动态拖拽或双击窗口缩放过渡期 (350ms 滑动窗口)：尺寸持续快速变动，直接利用 Metal/GPU 硬件纹理快速上屏，彻底消除每帧 20MB 缓冲分配与 GC 掉帧
            if (isLiveResizing) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    renderWallpaperDirect(g2, w, h, arc, baseBg, img, style, opacity);
                } finally {
                    g2.dispose();
                }
                return;
            }

            // 窗口尺寸稳定后：生成当前静态尺寸的托管显存离屏缓冲，供后续高频局部刷新极速复用
            try {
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

                CACHE_LOCK.lock();
                try {
                    L2_FRAME_CACHE.put(frameKey, new SoftReference<>(rendered));
                } finally {
                    CACHE_LOCK.unlock();
                }

                g.drawImage(rendered, 0, 0, w, h, null);
                return;
            } catch (OutOfMemoryError oom) {
                log.warn("[{}] 分配离屏壁纸缓存帧触发内存紧张 ({}x{})，已清理 L2 缓存并降级为直绘模式", areaType, pixelW, pixelH);
                clearL2Cache();
            }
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
            float maskAlpha = Math.clamp(1.0f - opacity, 0.0f, 1.0f);
            if (maskAlpha > 0.01f) {
                int alpha = Math.min(255, Math.round(maskAlpha * 255));
                Color maskColor = new Color(baseBg.getRed(), baseBg.getGreen(), baseBg.getBlue(), alpha);
                g2.setColor(maskColor);
                g2.fillRect(0, 0, w, h);
            }
        }
    }
}
