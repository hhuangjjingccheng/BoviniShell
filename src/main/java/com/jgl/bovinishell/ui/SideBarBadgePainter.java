package com.jgl.bovinishell.ui;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;

/**
 * 左右侧边图标导航栏对称角标圆点绘制器 (SideBarBadgePainter)。
 * <p>
 * 统一规范左侧（如云端同步，位于图标左上角）与右侧（如通知，位于图标右上角）的圆点尺寸、
 * 边距坐标与柔和光晕质感，确保两侧提示圆点在像素级上保持严格左右镜像对称。
 */
public final class SideBarBadgePainter {

    /**
     * 实心提示圆点直径 (px)。
     */
    public static final int BADGE_DIAMETER = 6;
    /**
     * 圆点距离按钮外侧水平边缘的距离 (px)。
     */
    public static final int BADGE_INSET_X = 4;
    /**
     * 圆点距离按钮顶部的垂直距离 (px)。
     */
    public static final int BADGE_INSET_Y = 4;

    private static final int HALO_EXPAND = 2;
    private static final int HALO_ALPHA = 72;

    /**
     * 角标圆点镜像方位枚举。
     */
    public enum BadgeCorner {
        /**
         * 图标左上角（用于左侧导航栏图标，如云端同步）。
         */
        TOP_LEFT,
        /**
         * 图标右上角（用于右侧导航栏图标，如通知中心）。
         */
        TOP_RIGHT
    }

    private SideBarBadgePainter() {
    }

    /**
     * 计算指定按钮尺寸与方位下的提示圆点外接矩形（严格左右镜像对称）。
     */
    public static Rectangle computeBadgeBounds(int width, int height, BadgeCorner corner) {
        int x = (corner == BadgeCorner.TOP_RIGHT)
                ? Math.max(0, width - BADGE_INSET_X - BADGE_DIAMETER)
                : BADGE_INSET_X;
        int y = BADGE_INSET_Y;
        return new Rectangle(x, y, BADGE_DIAMETER, BADGE_DIAMETER);
    }

    /**
     * 在导航图标按钮上绘制带柔和光晕的亮色状态提示圆点。
     */
    public static void paintBadge(Graphics g, int width, int height, Color badgeColor, BadgeCorner corner) {
        if (g == null || badgeColor == null || corner == null || width <= 0 || height <= 0) {
            return;
        }
        Rectangle bounds = computeBadgeBounds(width, height, corner);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

            // 1. 柔和外圈光晕，强化“圆点变亮”的呼吸感与暗/亮壁纸背景下的辨识度
            Color haloColor = new Color(badgeColor.getRed(), badgeColor.getGreen(), badgeColor.getBlue(), HALO_ALPHA);
            g2.setColor(haloColor);
            g2.fillOval(
                    bounds.x - HALO_EXPAND,
                    bounds.y - HALO_EXPAND,
                    bounds.width + HALO_EXPAND * 2,
                    bounds.height + HALO_EXPAND * 2
            );

            // 2. 锐利实心核心圆点
            g2.setColor(badgeColor);
            g2.fillOval(bounds.x, bounds.y, bounds.width, bounds.height);
        } finally {
            g2.dispose();
        }
    }
}
