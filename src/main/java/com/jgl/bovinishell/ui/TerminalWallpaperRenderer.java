package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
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
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 终端全局背景壁纸渲染与缓存管理器。
 * <p>
 * 负责解析、加载、缓存终端背景壁纸，并在整个终端工作区（向上包含标签栏、向右包含滚动条、向下包含命令行区域）
 * 提供统一、无缝贯通的高质量绘制与动态热更新能力。
 */
public class TerminalWallpaperRenderer {
    private static final Logger log = LoggerFactory.getLogger(TerminalWallpaperRenderer.class);
    private static final TerminalWallpaperRenderer INSTANCE = new TerminalWallpaperRenderer();

    public static TerminalWallpaperRenderer getInstance() {
        return INSTANCE;
    }

    private volatile String wallpaperPath = "";
    private volatile float wallpaperOpacity = 0.25f;
    private volatile String wallpaperStyle = "COVER";
    private volatile BufferedImage wallpaperImage = null;
    private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();

    private TerminalWallpaperRenderer() {
        reloadWallpaperConfig();
        EventBusManager.subscribe(AppConfigChangedEvent.class, event -> {
            reloadWallpaperConfig();
        });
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
                    log.debug("Terminal wallpaper change listener execution error", e);
                }
            }
        });
    }

    /**
     * 从持久化配置中重新加载终端壁纸设置与图片文件
     */
    public synchronized void reloadWallpaperConfig() {
        AppConfig config = AppConfigManager.loadConfig();
        if (config == null) return;

        String path = config.getTerminalBackgroundImagePath() != null ? config.getTerminalBackgroundImagePath().trim() : "";
        float opacity = config.getTerminalBackgroundOpacity();
        String style = config.getTerminalBackgroundStyle() != null ? config.getTerminalBackgroundStyle().trim() : "COVER";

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
            log.warn("终端背景壁纸文件不存在或不可读: {}", path);
            this.wallpaperImage = null;
            notifyChange();
            return;
        }

        final String targetPath = path;
        AppExecutors.io().execute(() -> {
            try {
                BufferedImage img = ImageIO.read(file);
                synchronized (TerminalWallpaperRenderer.this) {
                    if (targetPath.equals(wallpaperPath)) {
                        wallpaperImage = img;
                    }
                }
                notifyChange();
            } catch (IOException e) {
                log.error("读取终端背景壁纸异常: {}", targetPath, e);
                synchronized (TerminalWallpaperRenderer.this) {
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

                // 3. 叠加半透明暗化/亮化遮罩，兼顾壁纸视觉美感与终端字符极致清晰度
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
