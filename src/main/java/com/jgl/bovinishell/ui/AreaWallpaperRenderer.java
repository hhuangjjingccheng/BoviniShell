package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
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

    private final AreaType areaType;
    private volatile String wallpaperPath = "";
    private volatile float wallpaperOpacity = 0.25f;
    private volatile String wallpaperStyle = "COVER";
    private volatile BufferedImage wallpaperImage = null;
    private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();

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
     * 移除壁纸变更监听器
     */
    public void removeChangeListener(Runnable listener) {
        if (listener != null) {
            changeListeners.remove(listener);
        }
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
                BufferedImage img = ImageIO.read(file);
                synchronized (AreaWallpaperRenderer.this) {
                    if (targetPath.equals(wallpaperPath)) {
                        wallpaperImage = img;
                    }
                }
                notifyChange();
            } catch (IOException e) {
                log.error("[{}] 读取区域背景壁纸异常: {}", areaType, targetPath, e);
                synchronized (AreaWallpaperRenderer.this) {
                    if (targetPath.equals(wallpaperPath)) {
                        wallpaperImage = null;
                    }
                }
                notifyChange();
            }
        });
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

        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

            if (arc > 0) {
                g2.clip(ThemeUtils.createCardClip(w, h, arc));
            }

            // 1. 底层基底卡片色彩
            Color baseBg = isDark ? ThemeUtils.getCardBackgroundColor() : Color.WHITE;
            g2.setColor(baseBg);
            g2.fillRect(0, 0, w, h);

            // 2. 根据样式模式计算缩放与平铺几何
            int imgW = img.getWidth();
            int imgH = img.getHeight();
            if (imgW > 0 && imgH > 0) {
                String style = wallpaperStyle != null ? wallpaperStyle.toUpperCase() : "COVER";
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
                float maskAlpha = Math.max(0.0f, Math.min(1.0f, 1.0f - wallpaperOpacity));
                if (maskAlpha > 0.01f) {
                    int alpha = Math.min(255, Math.round(maskAlpha * 255));
                    Color maskColor = new Color(baseBg.getRed(), baseBg.getGreen(), baseBg.getBlue(), alpha);
                    g2.setColor(maskColor);
                    g2.fillRect(0, 0, w, h);
                }
            }
        } finally {
            g2.dispose();
        }
    }
}
