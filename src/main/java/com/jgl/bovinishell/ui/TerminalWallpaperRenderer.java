package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.model.AreaType;

import java.awt.Graphics;
import java.awt.image.BufferedImage;

/**
 * 终端全局背景壁纸渲染管理器。
 * <p>
 * 现已作为 {@link AreaWallpaperRenderer#forArea(AreaType)} (TERMINAL) 的统一门面委托，
 * 保持向前向后兼容性。
 *
 * @deprecated 建议直接调用 {@code AreaWallpaperRenderer.forArea(AreaType.TERMINAL)}
 */
@Deprecated
public class TerminalWallpaperRenderer {
    private static final TerminalWallpaperRenderer INSTANCE = new TerminalWallpaperRenderer();

    public static TerminalWallpaperRenderer getInstance() {
        return INSTANCE;
    }

    private final AreaWallpaperRenderer delegate;

    private TerminalWallpaperRenderer() {
        this.delegate = AreaWallpaperRenderer.forArea(AreaType.TERMINAL);
    }

    public void addChangeListener(Runnable listener) {
        delegate.addChangeListener(listener);
    }

    public void addWeakChangeListener(Object owner, Runnable listener) {
        delegate.addWeakChangeListener(owner, listener);
    }

    public void removeChangeListener(Runnable listener) {
        delegate.removeChangeListener(listener);
    }

    public void removeWeakChangeListener(Object owner) {
        delegate.removeWeakChangeListener(owner);
    }

    public void reloadWallpaperConfig() {
        delegate.reloadWallpaperConfig();
    }

    public boolean hasWallpaper() {
        return delegate.hasWallpaper();
    }

    public boolean hasWallpaperConfigured() {
        return delegate.hasWallpaperConfigured();
    }

    public String getWallpaperPath() {
        return delegate.getWallpaperPath();
    }

    public float getWallpaperOpacity() {
        return delegate.getWallpaperOpacity();
    }

    public String getWallpaperStyle() {
        return delegate.getWallpaperStyle();
    }

    public BufferedImage getWallpaperImage() {
        return delegate.getWallpaperImage();
    }

    public void paintWallpaper(Graphics g, int w, int h, int arc, boolean isDark) {
        delegate.paintWallpaper(g, w, h, arc, isDark);
    }
}
