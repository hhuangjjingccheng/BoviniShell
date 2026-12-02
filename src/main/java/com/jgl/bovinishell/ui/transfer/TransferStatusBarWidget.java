package com.jgl.bovinishell.ui.transfer;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.core.transfer.TransferManager;
import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.IconUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

/**
 * 底部状态栏总进度胶囊组件 (TransferStatusBarWidget)
 * <p>
 * 位于主界面底栏右侧：
 * 1. 包含上传（左侧，翻转向上）与下载（右侧，正常向下）两个独立传输图标；
 * 2. 鼠标悬停（Hover）阴影严格为正方形 (20x20)；
 * 3. 闲置状态不显示文字，有传输任务时展示进度与微型进度条。
 */
public class TransferStatusBarWidget extends JPanel implements ThemeRefreshable {
    private StatusIconButton uploadIconLabel;
    private StatusIconButton downloadIconLabel;
    private JLabel iconLabel; // 兼容旧接口引用，指向 downloadIconLabel
    private JLabel summaryLabel;
    private JProgressBar miniProgressBar;
    private TransferProgressPopup popup;

    public TransferStatusBarWidget() {
        initComponents();
        initEvents();
        updateDisplay(TransferManager.getInstance().calculateOverallProgress());
    }

    private void initComponents() {
        setLayout(null);
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));

        // 1. 微型圆角总进度条
        miniProgressBar = new JProgressBar(0, 100);
        miniProgressBar.setPreferredSize(new Dimension(70, 8));
        miniProgressBar.setMaximumSize(new Dimension(70, 8));
        miniProgressBar.putClientProperty(FlatClientProperties.STYLE, "arc: 4;");
        miniProgressBar.setVisible(false);
        add(miniProgressBar);

        // 2. 状态与总进度文案
        summaryLabel = new JLabel();
        summaryLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        summaryLabel.setForeground(UIManager.getColor("Label.foreground"));
        summaryLabel.setVisible(false);
        summaryLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        summaryLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    togglePopup();
                }
            }
        });
        add(summaryLabel);

        // 3. 上传指示图标（左侧，翻转向上）
        Color initialIdleColor = ThemeUtils.isDark()
                ? UIManager.getColor("Label.disabledForeground")
                : ThemeUtils.getDefaultIconColor();
        uploadIconLabel = new StatusIconButton(
                AppIcons.TRANSMISSION_UPLOAD.get(AppIcons.SIZE_SMALL, initialIdleColor),
                I18nUtils.getString(I18nKeys.SFTP_TRANSFER_UPLOAD_TITLE),
                () -> togglePopupMode(TransferProgressPopup.Mode.UPLOAD)
        );
        add(uploadIconLabel);

        // 4. 下载指示图标（右侧，正常向下）
        downloadIconLabel = new StatusIconButton(
                AppIcons.TRANSMISSION.get(AppIcons.SIZE_SMALL, initialIdleColor),
                I18nUtils.getString(I18nKeys.SFTP_TRANSFER_DOWNLOAD_TITLE),
                () -> togglePopupMode(TransferProgressPopup.Mode.DOWNLOAD)
        );
        iconLabel = downloadIconLabel;
        add(downloadIconLabel);
    }

    @Override
    public Dimension getPreferredSize() {
        int totalW = 0;
        if (downloadIconLabel != null && downloadIconLabel.isVisible()) {
            totalW += 20;
        }
        if (uploadIconLabel != null && uploadIconLabel.isVisible()) {
            totalW += (totalW > 0 ? 2 : 0) + 20;
        }
        if (summaryLabel != null && summaryLabel.isVisible()) {
            totalW += (totalW > 0 ? 6 : 0) + summaryLabel.getPreferredSize().width;
        }
        if (miniProgressBar != null && miniProgressBar.isVisible()) {
            totalW += (totalW > 0 ? 6 : 0) + miniProgressBar.getPreferredSize().width;
        }
        return new Dimension(totalW, 20);
    }

    @Override
    public Dimension getMinimumSize() {
        return getPreferredSize();
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(getPreferredSize().width, 20);
    }

    @Override
    public void doLayout() {
        int h = getHeight();
        int right = getWidth();

        // 1. 最右侧：下载图标（20x20，右侧 0 间隙严格贴合组件右边缘）
        if (downloadIconLabel != null && downloadIconLabel.isVisible()) {
            int w = 20;
            int y = (h - 20) / 2;
            downloadIconLabel.setBounds(right - w, y, w, 20);
            right -= w;
        }

        // 2. 左侧：上传图标（20x20，与下载图标之间保留 2px 独立方块间隔）
        if (uploadIconLabel != null && uploadIconLabel.isVisible()) {
            right -= 2;
            int w = 20;
            int y = (h - 20) / 2;
            uploadIconLabel.setBounds(right - w, y, w, 20);
            right -= w;
        }

        // 3. 进度提示文案（若可见，间隔 6px）
        if (summaryLabel != null && summaryLabel.isVisible()) {
            right -= 6;
            Dimension d = summaryLabel.getPreferredSize();
            int y = (h - d.height) / 2;
            summaryLabel.setBounds(right - d.width, y, d.width, d.height);
            right -= d.width;
        }

        // 4. 微型进度条（若可见，间隔 6px）
        if (miniProgressBar != null && miniProgressBar.isVisible()) {
            right -= 6;
            Dimension d = miniProgressBar.getPreferredSize();
            int y = (h - d.height) / 2;
            miniProgressBar.setBounds(right - d.width, y, d.width, d.height);
            right -= d.width;
        }
    }

    private void initEvents() {
        TransferManager.getInstance().addListener(new TransferManager.TransferListener() {
            @Override
            public void onOverallProgressChanged(TransferManager.OverallProgress progress) {
                updateDisplay(progress);
            }
        });
        EventBusManager.subscribeWeak(this, AppConfigChangedEvent.class, event ->
                updateDisplay(TransferManager.getInstance().calculateOverallProgress()));
    }

    private void updateDisplay(TransferManager.OverallProgress progress) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> updateDisplay(progress));
            return;
        }

        Color defaultColor = ThemeUtils.isDark()
                ? UIManager.getColor("Label.disabledForeground")
                : ThemeUtils.getDefaultIconColor();
        Color uploadIdleColor = IconUtils.getCustomIconColor(AppIcons.TRANSMISSION_UPLOAD);
        Color downloadIdleColor = IconUtils.getCustomIconColor(AppIcons.TRANSMISSION);
        Color effectiveUploadIdle = uploadIdleColor != null ? uploadIdleColor : defaultColor;
        Color effectiveDownloadIdle = downloadIdleColor != null ? downloadIdleColor : defaultColor;
        Color activeColor = ThemeUtils.getInfoColor();
        Color successColor = ThemeUtils.getSuccessColor();

        boolean isUpload = progress.isUpload();
        boolean hasActiveUpload = progress.getActiveUploadCount() > 0 || (progress.hasActive() && isUpload);
        boolean hasActiveDownload = progress.getActiveDownloadCount() > 0 || (progress.hasActive() && !isUpload);
        boolean hasCompletedUpload = progress.getCompletedUploadCount() > 0 || (progress.getCompletedCount() > 0 && isUpload);
        boolean hasCompletedDownload = progress.getCompletedDownloadCount() > 0 || (progress.getCompletedCount() > 0 && !isUpload);

        if (progress.hasActive()) {
            uploadIconLabel.setIcon(AppIcons.TRANSMISSION_UPLOAD.get(
                    AppIcons.SIZE_SMALL, hasActiveUpload ? activeColor : effectiveUploadIdle));
            downloadIconLabel.setIcon(AppIcons.TRANSMISSION.get(
                    AppIcons.SIZE_SMALL, hasActiveDownload ? activeColor : effectiveDownloadIdle));

            String text = I18nUtils.getString(I18nKeys.SFTP_TRANSFER_ACTIVE_HINT,
                    progress.getCompletedCount(), progress.getTotalCount(), progress.getPercent());
            summaryLabel.setText(text);
            summaryLabel.setVisible(true);
            summaryLabel.setForeground(UIManager.getColor("Label.foreground"));
            miniProgressBar.setVisible(true);
            miniProgressBar.setValue(progress.getPercent());
            miniProgressBar.setForeground(activeColor);
        } else if (progress.getTotalCount() > 0 && progress.getCompletedCount() == progress.getTotalCount()) {
            uploadIconLabel.setIcon(AppIcons.TRANSMISSION_UPLOAD.get(
                    AppIcons.SIZE_SMALL, hasCompletedUpload ? successColor : effectiveUploadIdle));
            downloadIconLabel.setIcon(AppIcons.TRANSMISSION.get(
                    AppIcons.SIZE_SMALL, hasCompletedDownload ? successColor : effectiveDownloadIdle));

            String text = I18nUtils.getString(I18nKeys.SFTP_TRANSFER_COMPLETED_HINT,
                    progress.getCompletedCount(), progress.getTotalCount());
            summaryLabel.setText(text);
            summaryLabel.setVisible(true);
            summaryLabel.setForeground(successColor);
            miniProgressBar.setVisible(false);
        } else {
            // 闲置状态：未自定义时沿用默认灰色，若用户配置了自定义图标色则实时响应
            uploadIconLabel.setIcon(AppIcons.TRANSMISSION_UPLOAD.get(AppIcons.SIZE_SMALL, effectiveUploadIdle));
            downloadIconLabel.setIcon(AppIcons.TRANSMISSION.get(AppIcons.SIZE_SMALL, effectiveDownloadIdle));
            summaryLabel.setText("");
            summaryLabel.setVisible(false);
            miniProgressBar.setVisible(false);
        }

        uploadIconLabel.setToolTipText(I18nUtils.getString(I18nKeys.SFTP_TRANSFER_UPLOAD_TITLE));
        downloadIconLabel.setToolTipText(I18nUtils.getString(I18nKeys.SFTP_TRANSFER_DOWNLOAD_TITLE));

        revalidate();
        repaint();
    }

    @Override
    public void refreshTheme() {
        updateDisplay(TransferManager.getInstance().calculateOverallProgress());
    }

    public void togglePopup() {
        TransferManager.OverallProgress progress = TransferManager.getInstance().calculateOverallProgress();
        TransferProgressPopup.Mode targetMode = progress.isUpload() ? TransferProgressPopup.Mode.UPLOAD : TransferProgressPopup.Mode.DOWNLOAD;
        togglePopupMode(targetMode);
    }

    public void togglePopupMode(TransferProgressPopup.Mode targetMode) {
        if (popup == null) {
            Window window = SwingUtilities.getWindowAncestor(this);
            popup = new TransferProgressPopup(window, this);
        }
        popup.toggleMode(targetMode);
    }

    public StatusIconButton getUploadIconLabel() {
        return uploadIconLabel;
    }

    public StatusIconButton getDownloadIconLabel() {
        return downloadIconLabel;
    }

    /**
     * 专属状态栏正方形图标按钮 (StatusIconButton)
     * <p>
     * 鼠标放上去时阴影/背景高亮严格呈现为正方形 (Square)。
     */
    public static class StatusIconButton extends JLabel {
        private boolean hovered = false;

        public StatusIconButton(Icon icon, String tooltip, Runnable onClick) {
            super(icon);
            setToolTipText(tooltip);
            setHorizontalAlignment(SwingConstants.CENTER);
            setVerticalAlignment(SwingConstants.CENTER);
            setPreferredSize(new Dimension(20, 20));
            setMinimumSize(new Dimension(20, 20));
            setMaximumSize(new Dimension(20, 20));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setOpaque(false);

            addMouseListener(new MouseAdapter() {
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

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e) && onClick != null) {
                        onClick.run();
                    }
                }
            });
        }

        public boolean isHovered() {
            return hovered;
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (hovered) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(ThemeUtils.getToolButtonHoverBackground());
                    int w = getWidth();
                    int h = getHeight();
                    int size = Math.min(w, h);
                    int x = (w - size) / 2;
                    int y = (h - size) / 2;
                    // 严格绘制正方形背景阴影 (size x size)，标准微圆角 4px
                    g2.fill(new RoundRectangle2D.Float(x, y, size, size, 4, 4));
                } finally {
                    g2.dispose();
                }
            }
            super.paintComponent(g);
        }
    }
}
