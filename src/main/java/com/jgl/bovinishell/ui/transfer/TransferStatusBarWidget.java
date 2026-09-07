package com.jgl.bovinishell.ui.transfer;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.transfer.TransferManager;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

/**
 * 底部状态栏总进度胶囊组件 (TransferStatusBarWidget)
 * <p>
 * 位于主界面底栏右侧（红框区域），集中展示全局总进行指标，点击即展开或收起任务详情卡片。
 */
public class TransferStatusBarWidget extends JPanel {
    private JLabel iconLabel;
    private JLabel summaryLabel;
    private JProgressBar miniProgressBar;
    private TransferProgressPopup popup;
    private boolean hovered = false;

    public TransferStatusBarWidget() {
        initComponents();
        initEvents();
        updateDisplay(TransferManager.getInstance().calculateOverallProgress());
    }

    private void initComponents() {
        setLayout(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        setOpaque(false);
        setBorder(new EmptyBorder(1, 6, 1, 6));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText("点击查看文件传输详情");

        // 1. 传输指示图标
        iconLabel = new JLabel();
        iconLabel.setVerticalAlignment(SwingConstants.CENTER);
        add(iconLabel);

        // 2. 状态与总进度文案
        summaryLabel = new JLabel();
        summaryLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        summaryLabel.setForeground(UIManager.getColor("Label.foreground"));
        add(summaryLabel);

        // 3. 微型圆角总进度条
        miniProgressBar = new JProgressBar(0, 100);
        miniProgressBar.setPreferredSize(new Dimension(80, 8));
        miniProgressBar.setMaximumSize(new Dimension(80, 8));
        miniProgressBar.putClientProperty(FlatClientProperties.STYLE, "arc: 4;");
        miniProgressBar.setVisible(false);
        add(miniProgressBar);
    }

    private void initEvents() {
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    togglePopup();
                }
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                hovered = true;
                repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hovered = false;
                repaint();
            }
        });

        TransferManager.getInstance().addListener(new TransferManager.TransferListener() {
            @Override
            public void onOverallProgressChanged(TransferManager.OverallProgress progress) {
                updateDisplay(progress);
            }
        });
    }

    private void updateDisplay(TransferManager.OverallProgress progress) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> updateDisplay(progress));
            return;
        }

        if (progress.hasActive()) {
            iconLabel.setIcon(AppIcons.UPLOAD.get(AppIcons.SIZE_TINY, ThemeUtils.getInfoColor()));
            String text = I18nUtils.getString(I18nKeys.SFTP_TRANSFER_ACTIVE_HINT,
                    progress.getCompletedCount(), progress.getTotalCount(), progress.getPercent());
            summaryLabel.setText(text);
            summaryLabel.setForeground(UIManager.getColor("Label.foreground"));
            miniProgressBar.setVisible(true);
            miniProgressBar.setValue(progress.getPercent());
            miniProgressBar.setForeground(ThemeUtils.getInfoColor());
        } else if (progress.getTotalCount() > 0 && progress.getCompletedCount() == progress.getTotalCount()) {
            iconLabel.setIcon(AppIcons.DOWNLOAD.get(AppIcons.SIZE_TINY, ThemeUtils.getSuccessColor()));
            String text = I18nUtils.getString(I18nKeys.SFTP_TRANSFER_COMPLETED_HINT,
                    progress.getCompletedCount(), progress.getTotalCount());
            summaryLabel.setText(text);
            summaryLabel.setForeground(ThemeUtils.getSuccessColor());
            miniProgressBar.setVisible(false);
        } else {
            iconLabel.setIcon(AppIcons.REFRESH.get(AppIcons.SIZE_TINY, UIManager.getColor("Label.disabledForeground")));
            summaryLabel.setText(I18nUtils.getString(I18nKeys.SFTP_TRANSFER_BUTTON));
            summaryLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
            miniProgressBar.setVisible(false);
        }

        revalidate();
        repaint();
    }

    public void togglePopup() {
        if (popup == null) {
            Window window = SwingUtilities.getWindowAncestor(this);
            popup = new TransferProgressPopup(window, this);
        }
        popup.togglePopup();
    }

    @Override
    protected void paintComponent(Graphics g) {
        if (hovered) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ThemeUtils.getToolButtonHoverBackground());
                g2.fill(new RoundRectangle2D.Float(1, 1, getWidth() - 2, getHeight() - 2, 6, 6));
            } finally {
                g2.dispose();
            }
        }
        super.paintComponent(g);
    }
}
