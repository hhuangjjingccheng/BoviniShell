package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/**
 * 现代悬浮气泡消息提示工具类 (ToastUtils)。
 * <p>
 * 提供非阻塞、自动淡出消失的优雅提示弹窗，全面采用微透水晶玻璃半透风格（方案 A 令牌体系），
 * 具有半透明透光基底、1px 冰晶微亮描边与精致微圆角，与系统视觉语言保持高度统一。
 */
public final class ToastUtils {
    private static final int TOAST_DISPLAY_DURATION_MS = 2200;
    private static final int TOAST_ARC = 8;

    /**
     * Toast 提示语义类型枚举
     */
    public enum ToastType {
        INFO,
        SUCCESS,
        WARNING,
        ERROR
    }

    private ToastUtils() {
    }

    public static int getToastArc() {
        return TOAST_ARC;
    }

    /**
     * 获取微透水晶玻璃半透基底色（暗色约 45% 透黑 #10121873，浅色约 59% 透白 #FAFAFA96）。
     */
    public static Color getToastBackground(boolean isDark) {
        return isDark ? new Color(0x10, 0x12, 0x18, 115) : new Color(0xFA, 0xFA, 0xFA, 150);
    }

    /**
     * 获取微透水晶玻璃表面光泽色（暗色 #FFFFFF1A，浅色 #FFFFFF64）。
     */
    public static Color getToastGlassSurface(boolean isDark) {
        return isDark ? new Color(255, 255, 255, 26) : new Color(255, 255, 255, 100);
    }

    /**
     * 获取 1px 冰晶微亮边框颜色（暗色 #FFFFFF2E 18% 透白，浅色 #00000026 15% 透黑）。
     */
    public static Color getToastBorder(boolean isDark) {
        return isDark ? new Color(255, 255, 255, 46) : new Color(0, 0, 0, 38);
    }

    /**
     * 获取提示文字前景色（暗色 #F0F2F5，浅色 #1E1F22）。
     */
    public static Color getToastTextColor(boolean isDark) {
        return isDark ? new Color(0xF0, 0xF2, 0xF5) : new Color(0x1E, 0x1F, 0x22);
    }

    /**
     * 统一绘制微透水晶玻璃气泡背景与精致描边。
     */
    public static void paintToastBackground(Graphics2D g2, int w, int h, int arc, boolean isDark) {
        if (w <= 0 || h <= 0) return;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // 1. 底层柔和微弱环境投影 (Elevation Drop Shadow)
        Color shadowClr = isDark ? new Color(0, 0, 0, 35) : new Color(0, 0, 0, 18);
        g2.setColor(shadowClr);
        g2.fill(new RoundRectangle2D.Float(0, 2, w, h - 2, arc, arc));

        // 2. 方案 A 水晶玻璃半透基底 (保证文字对比度，同时保持通透透光)
        g2.setColor(getToastBackground(isDark));
        g2.fill(new RoundRectangle2D.Float(0, 0, w, h, arc, arc));

        // 3. 若配置了浮动弹框壁纸 (AreaType.FLOATING_POPOVER)，叠加圆角微透壁纸
        AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.FLOATING_POPOVER);
        if (renderer != null && renderer.hasWallpaper()) {
            renderer.paintWallpaper(g2, w, h, arc, isDark);
        }

        // 4. 图二同款微透水晶冰晶白光表面 (#FFFFFF1A)
        g2.setColor(getToastGlassSurface(isDark));
        g2.fill(new RoundRectangle2D.Float(0, 0, w, h, arc, arc));

        // 5. 图二同款 1px 细微半透冰晶高光描边 (#FFFFFF2E)
        g2.setColor(getToastBorder(isDark));
        g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1, h - 1, arc, arc));
    }

    /**
     * 在指定组件所属的顶层窗口居中偏上位置弹出 Toast 气泡提示。
     *
     * @param parent  触发提示的组件
     * @param message 提示文本内容
     */
    public static void showToast(Component parent, String message) {
        showToast(parent, message, null);
    }

    /**
     * 在指定组件所属的顶层窗口居中偏上位置弹出指定语义类型的 Toast 气泡提示。
     *
     * @param parent  触发提示的组件
     * @param message 提示文本内容
     * @param explicitType 显式指定的提示类型，若为 null 则自动解析
     */
    public static void showToast(Component parent, String message, ToastType explicitType) {
        if (parent == null || message == null || message.trim().isEmpty()) {
            return;
        }

        SwingUtilities.invokeLater(() -> {
            Window window = SwingUtilities.getWindowAncestor(parent);
            if (window == null && parent instanceof Window) {
                window = (Window) parent;
            }
            if (window == null) {
                return;
            }

            if (!(window instanceof RootPaneContainer)) {
                return;
            }
            final JLayeredPane layeredPane = ((RootPaneContainer) window).getLayeredPane();
            if (layeredPane == null) {
                return;
            }

            // 移除已存在的 Toast 弹窗
            for (Component c : layeredPane.getComponentsInLayer(JLayeredPane.POPUP_LAYER)) {
                if (c instanceof JPanel && "ToastBubble".equals(c.getName())) {
                    Rectangle oldBounds = c.getBounds();
                    layeredPane.remove(c);
                    layeredPane.repaint(oldBounds);
                }
            }

            // 解析语义类型与纯净文本
            String cleanMessage = message.trim();
            ToastType type = explicitType;
            if (type == null) {
                if (cleanMessage.startsWith("✓  ") || cleanMessage.startsWith("✓ ")) {
                    type = ToastType.SUCCESS;
                    cleanMessage = cleanMessage.substring(cleanMessage.indexOf('✓') + 1).trim();
                } else if (cleanMessage.startsWith("⚠  ") || cleanMessage.startsWith("⚠ ")) {
                    type = ToastType.WARNING;
                    cleanMessage = cleanMessage.substring(cleanMessage.indexOf('⚠') + 1).trim();
                } else if (cleanMessage.startsWith("✕  ") || cleanMessage.startsWith("✕ ")) {
                    type = ToastType.ERROR;
                    cleanMessage = cleanMessage.substring(cleanMessage.indexOf('✕') + 1).trim();
                } else {
                    type = ToastType.INFO;
                }
            }

            final boolean isDark = ThemeUtils.isDark();

            // 构建新微透水晶玻璃 Toast 卡片
            JPanel toastPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0)) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        paintToastBackground(g2, getWidth(), getHeight(), TOAST_ARC, ThemeUtils.isDark());
                    } finally {
                        g2.dispose();
                    }
                }
            };
            toastPanel.setName("ToastBubble");
            toastPanel.setOpaque(false);
            toastPanel.setBorder(new EmptyBorder(6, 14, 6, 14));

            // 图标指示器：根据语义类型精准渲染状态图标
            JLabel iconLabel;
            if (type == ToastType.SUCCESS) {
                iconLabel = new JLabel("✓");
                iconLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
                iconLabel.setForeground(ThemeUtils.getSuccessColor());
            } else if (type == ToastType.WARNING) {
                iconLabel = new JLabel("⚠");
                iconLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
                iconLabel.setForeground(ThemeUtils.getWarningColor());
            } else if (type == ToastType.ERROR) {
                iconLabel = new JLabel("✕");
                iconLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
                iconLabel.setForeground(ThemeUtils.getDangerColor());
            } else {
                iconLabel = new JLabel(AppIcons.NOTICE_ACTIVE.get(AppIcons.SIZE_SMALL));
            }

            JLabel textLabel = new JLabel(cleanMessage);
            textLabel.setForeground(getToastTextColor(isDark));
            textLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));

            toastPanel.add(iconLabel);
            toastPanel.add(textLabel);

            Dimension prefSize = toastPanel.getPreferredSize();
            int x = (layeredPane.getWidth() - prefSize.width) / 2;
            int y = Math.max(60, (int) (layeredPane.getHeight() * 0.15));
            toastPanel.setBounds(x, y, prefSize.width, prefSize.height);

            layeredPane.add(toastPanel, JLayeredPane.POPUP_LAYER);
            layeredPane.repaint(toastPanel.getBounds());

            // 定时自动销毁
            Timer dismissTimer = new Timer(TOAST_DISPLAY_DURATION_MS, e -> {
                layeredPane.remove(toastPanel);
                layeredPane.repaint(toastPanel.getBounds());
            });
            dismissTimer.setRepeats(false);
            dismissTimer.start();
        });
    }

    public static void showSuccess(Component parent, String message) {
        showToast(parent, message, ToastType.SUCCESS);
    }

    public static void showWarning(Component parent, String message) {
        showToast(parent, message, ToastType.WARNING);
    }

    public static void showError(Component parent, String message) {
        showToast(parent, message, ToastType.ERROR);
    }
}
