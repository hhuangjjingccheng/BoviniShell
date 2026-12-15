package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ClearStatusBarEvent;
import com.jgl.bovinishell.ui.sync.GitTaskStatusBarWidget;
import com.jgl.bovinishell.ui.transfer.TransferStatusBarWidget;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.ComponentListener;
import java.awt.event.WindowStateListener;
import java.beans.Beans;

/**
 * 底部状态栏组件 (StatusBarPanel)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class StatusBarPanel extends JPanel implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(StatusBarPanel.class);
    private MainWindow mainWindow;
    private JLabel statusTextLabel;
    private JProgressBar progressBar;
    private JPanel rightBox;
    private GitTaskStatusBarWidget gitTaskStatusBarWidget;
    private TransferStatusBarWidget transferStatusBarWidget;
    private Component observedCenterWrapper;
    private Window observedWindow;
    private ComponentListener layoutSyncComponentListener;
    private WindowStateListener layoutSyncWindowStateListener;

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public StatusBarPanel() {
        this(null);
    }

    public StatusBarPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        initComponents();
        if (!Beans.isDesignTime()) {
            initEvents();
        }
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        setLayout(null);
        setOpaque(false);
        setBackground(ThemeUtils.getMainBackgroundColor());
        setPreferredSize(new Dimension(0, 24));
        setMinimumSize(new Dimension(0, 24));
        setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));

        statusTextLabel = new JLabel("");
        statusTextLabel.setFont(statusTextLabel.getFont().deriveFont(11f));
        add(statusTextLabel);

        rightBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        rightBox.setOpaque(false);
        rightBox.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));

        progressBar = new JProgressBar();
        progressBar.setPreferredSize(new Dimension(120, 14));
        progressBar.setVisible(false);
        rightBox.add(progressBar);

        gitTaskStatusBarWidget = new GitTaskStatusBarWidget();
        rightBox.add(gitTaskStatusBarWidget);

        transferStatusBarWidget = new TransferStatusBarWidget();
        rightBox.add(transferStatusBarWidget);

        add(rightBox);
        updateRightAlignment();
    }

    @Override
    public void refreshTheme() {
        setBackground(ThemeUtils.getMainBackgroundColor());
        if (statusTextLabel != null) {
            statusTextLabel.setForeground(UIManager.getColor("Label.foreground"));
        }
        repaint();
    }

    /**
     * 计算并获取 SFTP 卡片 / 主工作区在底栏坐标系下的像素级精确右边界 X 坐标。
     * <p>
     * 注意：主窗口 {@link BorderLayout} 会先布局 {@code SOUTH}（本底栏）再布局 {@code EAST}/{@code CENTER}。
     * 当窗口缩放、最大化或还原瞬间，{@code centerWrapper}/{@code sftpPanelWrapper} 往往仍持有上一次的陈旧尺寸；
     * 若直接信任陈旧坐标，会将右侧图标区（传输按钮 / Git 进度胶囊）推至可视区之外而被裁剪隐藏。
     * 因此仅在主工作区尺寸与当前底栏宽度同步一致时采信其转换坐标，否则按确定性几何关系兜底并严格钳制在底栏可见边界内。
     *
     * @return 底栏坐标系下的右边界 X 坐标
     */
    public int calculateCardRightX() {
        int w = getWidth();
        if (w <= 0 && mainWindow != null && mainWindow.getWidth() > 0) {
            w = mainWindow.getWidth();
        }
        int farLeftW = resolveSideBarWidth(mainWindow != null ? mainWindow.getFarLeftBarPanel() : null);
        int farRightW = resolveSideBarWidth(mainWindow != null ? mainWindow.getFarRightBarPanel() : null);
        Insets centerInsets = resolveCenterWrapperInsets();
        int deterministicRightX = Math.max(0, w - farRightW - centerInsets.right);
        int cardRightX = deterministicRightX;

        if (mainWindow != null && w > 0) {
            try {
                JPanel centerWrapper = mainWindow.getCenterWrapper();
                boolean centerWidthSynced = centerWrapper != null
                        && centerWrapper.getParent() != null
                        && centerWrapper.getWidth() > 0
                        && Math.abs(centerWrapper.getWidth() - Math.max(0, w - farLeftW - farRightW)) <= 4;

                Component sftpWrapper = mainWindow.getSftpPanelWrapper();
                if (centerWidthSynced && sftpWrapper != null && sftpWrapper.isShowing() && sftpWrapper.getWidth() > 0) {
                    Point p = SwingUtilities.convertPoint(sftpWrapper, sftpWrapper.getWidth(), 0, this);
                    if (p.x > 0 && p.x <= w) {
                        cardRightX = p.x;
                    }
                } else if (centerWidthSynced) {
                    Point p = SwingUtilities.convertPoint(centerWrapper, centerWrapper.getWidth() - centerInsets.right, 0, this);
                    if (p.x > 0 && p.x <= w) {
                        cardRightX = p.x;
                    }
                }
            } catch (Exception e) {
                log.trace("计算卡片右边界异常: {}", e.getMessage());
            }
        }
        return w > 0 ? Math.clamp(cardRightX, 0, w) : Math.max(0, cardRightX);
    }

    private int resolveSideBarWidth(Component sideBar) {
        if (sideBar == null) {
            return 36;
        }
        if (!sideBar.isVisible()) {
            return 0;
        }
        int actual = sideBar.getWidth();
        if (actual > 0) {
            return actual;
        }
        int pref = sideBar.getPreferredSize() != null ? sideBar.getPreferredSize().width : 0;
        return pref > 0 ? pref : 36;
    }

    private Insets resolveCenterWrapperInsets() {
        if (mainWindow != null && mainWindow.getCenterWrapper() != null
                && mainWindow.getCenterWrapper().getBorder() != null) {
            Insets insets = mainWindow.getCenterWrapper().getBorder().getBorderInsets(mainWindow.getCenterWrapper());
            if (insets != null) {
                return insets;
            }
        }
        return new Insets(0, 4, 4, 4);
    }

    /**
     * 动态更新右侧对齐布局
     */
    public void updateRightAlignment() {
        if (isDisplayable() && observedCenterWrapper == null && mainWindow != null && mainWindow.getCenterWrapper() != null) {
            attachLayoutListeners();
        }
        revalidate();
        repaint();
    }

    JPanel getRightBox() {
        return rightBox;
    }

    @Override
    public void doLayout() {
        int h = getHeight();
        if (h <= 0) {
            h = 24; // 确保离屏测试或未初始显示时以标准底栏高度 24px 计算
        }
        int w = getWidth();
        if (w <= 0 && mainWindow != null && mainWindow.getWidth() > 0) {
            w = mainWindow.getWidth();
        }

        // 1. 获取上方卡片右边界 cardRightX 与底边界 cardBottomY
        int cardRightX = calculateCardRightX();

        // 动态计算上方主卡片底部在底栏坐标系下的 Y 坐标
        // centerWrapper 底部具有 4px 外边距 (EmptyBorder(0, 4, 4, 4))，
        // 整个视觉底部区域总高度为 4px (卡片下方留白) + 24px (底栏自身) = 28px
        Insets centerInsets = resolveCenterWrapperInsets();
        int fallbackBottomY = -Math.max(0, centerInsets.bottom);
        int cardBottomY = fallbackBottomY;
        if (mainWindow != null && mainWindow.getCenterWrapper() != null && mainWindow.getCenterWrapper().getParent() != null) {
            try {
                Point p = SwingUtilities.convertPoint(mainWindow.getCenterWrapper(), 0,
                        mainWindow.getCenterWrapper().getHeight() - centerInsets.bottom, this);
                int maxNegOffset = Math.max(16, centerInsets.bottom * 2);
                if (p.y <= 0 && p.y >= -maxNegOffset) {
                    cardBottomY = p.y;
                }
            } catch (Exception e) {
                log.trace("计算卡片底边界坐标异常: {}", e.getMessage());
            }
        }

        // 计算整个视觉底部区域高度：从卡片底部到应用窗口最底端
        int visualAreaHeight = h - cardBottomY; // 例如 24 - (-4) = 28px
        int rh = Math.min(20, h); // 按钮/阴影标准高度 (20x20 正方形)
        // 视觉完美垂直居中：
        // 距上方卡片底部距离 = 距底栏最底部距离 = (visualAreaHeight - rh) / 2 = 4px
        int ry = cardBottomY + (visualAreaHeight - rh) / 2;
        ry = Math.clamp(ry, 0, Math.max(0, h - rh));

        // 2. 布局右侧操作区域 rightBox（包含传输组件与全局进度条）
        // 用户明确诉求：“是最右侧的图标阴影与上方卡片的右侧对齐”
        // StatusIconButton 按钮尺寸为 20x20，鼠标悬停时正方形高亮阴影严格贴合按钮外沿 (20x20)。
        // 因此将 rightBox 右边界严格对齐至 cardRightX (rx = cardRightX - rw)，
        // 并强制钳制在 [0, max(0, w - rw)] 内，确保任意窗口拉伸/放大/缩小场景下图标绝不越界隐藏！
        if (rightBox != null) {
            Dimension rd = rightBox.getPreferredSize();
            int rw = Math.max(0, rd.width);
            int maxRx = Math.max(0, w - rw);
            int rx = Math.clamp(cardRightX - rw, 0, maxRx);
            rightBox.setBounds(rx, ry, rw, rh);
            rightBox.doLayout();
            if (gitTaskStatusBarWidget != null) {
                gitTaskStatusBarWidget.doLayout();
            }
            if (transferStatusBarWidget != null) {
                transferStatusBarWidget.doLayout();
            }
        }

        // 3. 布局左侧状态提示文本 statusTextLabel（在同一视觉底部区域中垂直居中）
        if (statusTextLabel != null) {
            Dimension ld = statusTextLabel.getPreferredSize();
            int maxW = (rightBox != null) ? Math.max(0, rightBox.getX() - 16) : Math.max(0, w - 12);
            int lw = Math.min(ld.width, maxW);
            int ly = cardBottomY + (visualAreaHeight - ld.height) / 2;
            ly = Math.clamp(ly, 0, Math.max(0, h - ld.height));
            statusTextLabel.setBounds(6, ly, lw, ld.height);
        }
    }

    @Override
    public void addNotify() {
        super.addNotify();
        attachLayoutListeners();
        updateRightAlignment();
    }

    @Override
    public void removeNotify() {
        detachLayoutListeners();
        super.removeNotify();
    }

    private void attachLayoutListeners() {
        detachLayoutListeners();
        if (layoutSyncComponentListener == null) {
            layoutSyncComponentListener = new ComponentAdapter() {
                @Override
                public void componentResized(ComponentEvent e) {
                    updateRightAlignment();
                }
            };
        }
        if (mainWindow != null && mainWindow.getCenterWrapper() != null) {
            observedCenterWrapper = mainWindow.getCenterWrapper();
            observedCenterWrapper.addComponentListener(layoutSyncComponentListener);
        }
        Window ancestor = mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
        if (ancestor != null) {
            observedWindow = ancestor;
            observedWindow.addComponentListener(layoutSyncComponentListener);
            if (layoutSyncWindowStateListener == null) {
                layoutSyncWindowStateListener = e -> SwingUtilities.invokeLater(this::updateRightAlignment);
            }
            observedWindow.addWindowStateListener(layoutSyncWindowStateListener);
        }
    }

    private void detachLayoutListeners() {
        if (observedCenterWrapper != null && layoutSyncComponentListener != null) {
            observedCenterWrapper.removeComponentListener(layoutSyncComponentListener);
            observedCenterWrapper = null;
        }
        if (observedWindow != null) {
            if (layoutSyncComponentListener != null) {
                observedWindow.removeComponentListener(layoutSyncComponentListener);
            }
            if (layoutSyncWindowStateListener != null) {
                observedWindow.removeWindowStateListener(layoutSyncWindowStateListener);
            }
            observedWindow = null;
        }
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        EventBusManager.subscribeWeak(this, ClearStatusBarEvent.class, e -> clearStatus());
    }

    public void setStatusText(String text) {
        SwingUtilities.invokeLater(() -> statusTextLabel.setText(text));
    }

    public void clearStatus() {
        SwingUtilities.invokeLater(() -> {
            statusTextLabel.setText("");
            progressBar.setVisible(false);
            if (gitTaskStatusBarWidget != null) {
                gitTaskStatusBarWidget.hideTask();
            }
        });
    }

    public void showProgress(int percent) {
        SwingUtilities.invokeLater(() -> {
            progressBar.setVisible(true);
            progressBar.setValue(percent);
            if (gitTaskStatusBarWidget != null) {
                gitTaskStatusBarWidget.showTask("Updating...", percent, null);
            }
        });
    }

    public GitTaskStatusBarWidget getGitTaskStatusBarWidget() {
        return gitTaskStatusBarWidget;
    }

    public TransferStatusBarWidget getTransferStatusBarWidget() {
        return transferStatusBarWidget;
    }

    /**
     * 动态应用紧凑排版模式（调整状态栏高度）
     */
    public void applyCompactMode(boolean compact) {
        int height = compact ? 20 : 24;
        setPreferredSize(new Dimension(0, height));
        setMinimumSize(new Dimension(0, height));
        revalidate();
        repaint();
    }
}
