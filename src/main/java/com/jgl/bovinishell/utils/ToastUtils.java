package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/**
 * 现代悬浮气泡消息提示工具类 (ToastUtils)。
 * <p>
 * 提供非阻塞、自动淡出消失的优雅提示弹窗，完全贴合 IDEA New UI 质感。
 */
public final class ToastUtils {
    private static final int TOAST_DISPLAY_DURATION_MS = 2200;
    private static final int TOAST_ARC = 16;

    private ToastUtils() {
    }

    /**
     * 在指定组件所属的顶层窗口居中偏上位置弹出 Toast 气泡提示。
     *
     * @param parent  触发提示的组件
     * @param message 提示文本内容
     */
    public static void showToast(Component parent, String message) {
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
                    layeredPane.remove(c);
                }
            }

            // 构建新 Toast 卡片
            JPanel toastPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 4)) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean isDark = ThemeUtils.isDark();
                    Color bg = isDark ? new Color(0x2B, 0x2D, 0x30, 235) : new Color(0x1E, 0x1F, 0x22, 230);
                    g2.setColor(bg);
                    g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), TOAST_ARC, TOAST_ARC));

                    Color borderClr = isDark ? new Color(0x4E, 0x51, 0x57, 180) : new Color(0x60, 0x63, 0x66, 160);
                    g2.setColor(borderClr);
                    g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, TOAST_ARC, TOAST_ARC));
                    g2.dispose();
                }
            };
            toastPanel.setName("ToastBubble");
            toastPanel.setOpaque(false);
            toastPanel.setBorder(new EmptyBorder(4, 12, 4, 12));

            // 图标指示器 (通知矢量图标)
            JLabel dotLabel = new JLabel(AppIcons.NOTICE_ACTIVE.get(AppIcons.SIZE_SMALL));

            JLabel textLabel = new JLabel(message);
            textLabel.setForeground(Color.WHITE);
            textLabel.setFont(textLabel.getFont().deriveFont(Font.BOLD, 12f));

            toastPanel.add(dotLabel);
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
        showToast(parent, "✓  " + message);
    }

    public static void showWarning(Component parent, String message) {
        showToast(parent, "⚠  " + message);
    }

    public static void showError(Component parent, String message) {
        showToast(parent, "✕  " + message);
    }
}
