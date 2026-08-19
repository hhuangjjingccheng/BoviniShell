package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.config.AppConstants;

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
     * @param message 提示文本
     */
    public static void showToast(Component parent, String message) {
        if (message == null || message.trim().isEmpty()) {
            return;
        }

        SwingUtilities.invokeLater(() -> {
            Window window = parent instanceof Window ? (Window) parent : SwingUtilities.getWindowAncestor(parent);
            if (window == null) {
                return;
            }

            JRootPane rootPane = null;
            if (window instanceof RootPaneContainer rpc) {
                rootPane = rpc.getRootPane();
            }
            if (rootPane == null) {
                return;
            }

            JLayeredPane layeredPane = rootPane.getLayeredPane();
            if (layeredPane == null) {
                return;
            }

            // 创建气泡面板
            JPanel toastPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 6)) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        boolean isDark = ThemeUtils.isDark();
                        Color bg = isDark ? new Color(43, 45, 48, 235) : new Color(30, 31, 34, 235);
                        Color border = isDark ? new Color(92, 96, 105, 120) : new Color(200, 204, 210, 180);

                        g2.setColor(bg);
                        g2.fill(new RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), TOAST_ARC, TOAST_ARC));

                        g2.setColor(border);
                        g2.draw(new RoundRectangle2D.Double(0.5, 0.5, getWidth() - 1, getHeight() - 1, TOAST_ARC, TOAST_ARC));
                    } finally {
                        g2.dispose();
                    }
                }
            };
            toastPanel.setOpaque(false);
            toastPanel.setBorder(new EmptyBorder(4, 12, 4, 12));

            // 图标指示器 (暖橙/琥珀警示色圆点)
            JLabel dotLabel = new JLabel("\u25CF");
            dotLabel.setForeground(ThemeUtils.getWarningColor());
            dotLabel.setFont(dotLabel.getFont().deriveFont(11f));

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
}
