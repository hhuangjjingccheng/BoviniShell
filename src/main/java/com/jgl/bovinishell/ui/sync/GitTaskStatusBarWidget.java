package com.jgl.bovinishell.ui.sync;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.GitTaskProgressEvent;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 底部状态栏 Git 任务与分支拉取进度胶囊组件 (GitTaskStatusBarWidget)。
 * <p>
 * 1:1 复刻 IntelliJ IDEA 底部状态栏更新拉取 (Updating branches...) 体验：
 * 1. 任务标题提示（如 "Updating branches..."、"Fetching remote..."）；
 * 2. 微型高雅圆角滑动进度条（高 7px，圆角 4px，IDEA 青蓝色调 #389FD6）；
 * 3. 任务中止/取消按钮 (⏹)，鼠标悬停微圆角高亮正方形背景，点击立即终止正在运行的 Git 进程；
 * 4. 闲置状态完全隐藏不占空间，与 SFTP 传输指示组件自适应对齐。
 */
public class GitTaskStatusBarWidget extends JPanel {
    private static final Logger log = LoggerFactory.getLogger(GitTaskStatusBarWidget.class);

    private JLabel taskTitleLabel;
    private JProgressBar progressBar;
    private StatusIconButton cancelButton;

    private Runnable currentCancelAction;
    private final AtomicInteger activeTaskCount = new AtomicInteger(0);

    public GitTaskStatusBarWidget() {
        initComponents();
        initEvents();
    }

    private void initComponents() {
        setLayout(null);
        setOpaque(false);
        setVisible(false);
        setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));

        // 1. 任务标题文案
        taskTitleLabel = new JLabel("Updating branches...");
        taskTitleLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        taskTitleLabel.setForeground(UIManager.getColor("Label.foreground"));
        add(taskTitleLabel);

        // 2. 微型圆角不确定性/确定性进度条
        progressBar = new JProgressBar(0, 100);
        progressBar.setIndeterminate(true);
        progressBar.setPreferredSize(new Dimension(100, 7));
        progressBar.setMaximumSize(new Dimension(100, 7));
        progressBar.putClientProperty(FlatClientProperties.STYLE, "arc: 4;");
        // 使用与 IDEA 状态栏一致的青蓝主题色 (#389FD6)
        Color accentColor = ThemeUtils.getInfoColor() != null ? ThemeUtils.getInfoColor() : new Color(0x38, 0x9F, 0xD6);
        progressBar.setForeground(accentColor);
        add(progressBar);

        // 3. 中止/取消按钮 (⏹)
        cancelButton = new StatusIconButton(
                AppIcons.STOP.get(AppIcons.SIZE_TINY, UIManager.getColor("Label.foreground")),
                "Cancel",
                this::onCancelClicked
        );
        add(cancelButton);
    }

    private void initEvents() {
        EventBusManager.subscribeWeak(this, GitTaskProgressEvent.class, this::onGitTaskProgressEvent);
    }

    private void onGitTaskProgressEvent(GitTaskProgressEvent event) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> onGitTaskProgressEvent(event));
            return;
        }

        if (event.isActive()) {
            activeTaskCount.incrementAndGet();
            if (event.getTaskTitle() != null && !event.getTaskTitle().isBlank()) {
                taskTitleLabel.setText(event.getTaskTitle());
            }
            if (event.getPercent() >= 0 && event.getPercent() <= 100) {
                progressBar.setIndeterminate(false);
                progressBar.setValue(event.getPercent());
            } else {
                progressBar.setIndeterminate(true);
            }
            if (event.getCancelAction() != null) {
                this.currentCancelAction = event.getCancelAction();
                cancelButton.setEnabled(true);
                cancelButton.setVisible(true);
            } else if (this.currentCancelAction == null) {
                cancelButton.setVisible(false);
            }
            setVisible(true);
        } else {
            if (activeTaskCount.decrementAndGet() <= 0) {
                activeTaskCount.set(0);
                hideTask();
            }
        }

        notifyLayoutUpdate();
    }

    private void onCancelClicked() {
        taskTitleLabel.setText("Cancelling...");
        cancelButton.setEnabled(false);
        Runnable action = this.currentCancelAction;
        if (action != null) {
            try {
                action.run();
            } catch (Exception ex) {
                log.warn("执行 Git 任务取消异常: {}", ex.getMessage());
            }
        }
    }

    public void showTask(String title, Runnable cancelAction) {
        showTask(title, -1, cancelAction);
    }

    public void showTask(String title, int percent, Runnable cancelAction) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> showTask(title, percent, cancelAction));
            return;
        }
        activeTaskCount.incrementAndGet();
        taskTitleLabel.setText(title != null ? title : "Updating branches...");
        if (percent >= 0 && percent <= 100) {
            progressBar.setIndeterminate(false);
            progressBar.setValue(percent);
        } else {
            progressBar.setIndeterminate(true);
        }
        this.currentCancelAction = cancelAction;
        cancelButton.setEnabled(cancelAction != null);
        cancelButton.setVisible(cancelAction != null);
        setVisible(true);
        notifyLayoutUpdate();
    }

    public void updateProgress(int percent) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> updateProgress(percent));
            return;
        }
        if (percent >= 0 && percent <= 100) {
            progressBar.setIndeterminate(false);
            progressBar.setValue(percent);
        } else {
            progressBar.setIndeterminate(true);
        }
        repaint();
    }

    public void hideTask() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::hideTask);
            return;
        }
        activeTaskCount.set(0);
        this.currentCancelAction = null;
        cancelButton.setEnabled(false);
        setVisible(false);
        notifyLayoutUpdate();
    }

    private void notifyLayoutUpdate() {
        revalidate();
        repaint();
        Container parent = getParent();
        if (parent != null) {
            parent.revalidate();
            parent.repaint();
            Container grandParent = parent.getParent();
            if (grandParent != null) {
                grandParent.revalidate();
                grandParent.repaint();
            }
        }
    }

    @Override
    public Dimension getPreferredSize() {
        if (!isVisible()) {
            return new Dimension(0, 0);
        }
        int titleW = (taskTitleLabel != null && taskTitleLabel.isVisible()) ? taskTitleLabel.getPreferredSize().width : 0;
        int barW = (progressBar != null && progressBar.isVisible()) ? 100 : 0;
        int btnW = (cancelButton != null && cancelButton.isVisible()) ? 18 : 0;

        int totalW = titleW;
        if (barW > 0) {
            totalW += (totalW > 0 ? 6 : 0) + barW;
        }
        if (btnW > 0) {
            totalW += (totalW > 0 ? 6 : 0) + btnW;
        }
        // 与右侧 SFTP 传输区域保留 8px 视觉间隔
        totalW += (totalW > 0 ? 8 : 0);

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
        if (h <= 0) h = 20;
        int x = 0;

        // 1. 任务标题（垂直居中）
        if (taskTitleLabel != null && taskTitleLabel.isVisible()) {
            Dimension td = taskTitleLabel.getPreferredSize();
            int ty = (h - td.height) / 2;
            taskTitleLabel.setBounds(x, ty, td.width, td.height);
            x += td.width + 6;
        }

        // 2. 进度条（垂直居中，标准高 7px）
        if (progressBar != null && progressBar.isVisible()) {
            int barW = 100;
            int barH = 7;
            int by = (h - barH) / 2;
            progressBar.setBounds(x, by, barW, barH);
            x += barW + 6;
        }

        // 3. 取消按钮（垂直居中，尺寸 18x18）
        if (cancelButton != null && cancelButton.isVisible()) {
            int btnSize = 18;
            int cy = (h - btnSize) / 2;
            cancelButton.setBounds(x, cy, btnSize, btnSize);
        }
    }

    public void performCancel() {
        onCancelClicked();
    }

    public boolean isTaskActive() {
        return isVisible();
    }

    public String getTaskTitle() {
        return taskTitleLabel != null ? taskTitleLabel.getText() : "";
    }

    public JLabel getTaskTitleLabel() {
        return taskTitleLabel;
    }

    public JProgressBar getProgressBar() {
        return progressBar;
    }

    public StatusIconButton getCancelButton() {
        return cancelButton;
    }

    /**
     * 专属正方形中止按钮，具备微圆角悬停背景
     */
    public static class StatusIconButton extends JLabel {
        private boolean hovered = false;
        private final Runnable onClick;

        public StatusIconButton(Icon icon, String tooltip, Runnable onClick) {
            super(icon);
            this.onClick = onClick;
            setToolTipText(tooltip);
            setHorizontalAlignment(SwingConstants.CENTER);
            setVerticalAlignment(SwingConstants.CENTER);
            setPreferredSize(new Dimension(18, 18));
            setMinimumSize(new Dimension(18, 18));
            setMaximumSize(new Dimension(18, 18));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setOpaque(false);

            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    if (isEnabled()) {
                        hovered = true;
                        repaint();
                    }
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hovered = false;
                    repaint();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (isEnabled() && SwingUtilities.isLeftMouseButton(e)) {
                        performClick();
                    }
                }
            });
        }

        public void performClick() {
            if (isEnabled() && onClick != null) {
                onClick.run();
            }
        }

        public boolean isHovered() {
            return hovered;
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (hovered && isEnabled()) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(ThemeUtils.getToolButtonHoverBackground());
                    int w = getWidth();
                    int h = getHeight();
                    int size = Math.min(w, h);
                    int x = (w - size) / 2;
                    int y = (h - size) / 2;
                    g2.fill(new RoundRectangle2D.Float(x, y, size, size, 4, 4));
                } finally {
                    g2.dispose();
                }
            }
            super.paintComponent(g);
        }
    }
}
