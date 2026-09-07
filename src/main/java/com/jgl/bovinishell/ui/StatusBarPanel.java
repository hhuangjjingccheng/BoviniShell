package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ClearStatusBarEvent;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.beans.Beans;

/**
 * 底部状态栏组件 (StatusBarPanel)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class StatusBarPanel extends JPanel {
    private MainWindow mainWindow;
    private JLabel statusTextLabel;
    private JProgressBar progressBar;
    private JPanel rightBox;
    private com.jgl.bovinishell.ui.transfer.TransferStatusBarWidget transferStatusBarWidget;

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
        setLayout(new BorderLayout());
        setOpaque(true);
        setBackground(ThemeUtils.getMainBackgroundColor());
        setPreferredSize(new Dimension(0, 24));
        setBorder(new EmptyBorder(2, 6, 2, 0));

        statusTextLabel = new JLabel("");
        statusTextLabel.setFont(statusTextLabel.getFont().deriveFont(11f));
        add(statusTextLabel, BorderLayout.WEST);

        rightBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        rightBox.setOpaque(false);

        progressBar = new JProgressBar();
        progressBar.setPreferredSize(new Dimension(120, 14));
        progressBar.setVisible(false);
        rightBox.add(progressBar);

        transferStatusBarWidget = new com.jgl.bovinishell.ui.transfer.TransferStatusBarWidget();
        rightBox.add(transferStatusBarWidget);

        add(rightBox, BorderLayout.EAST);
        updateRightAlignment();
    }

    /**
     * 动态计算并更新右侧外边距，使传输胶囊的最右侧与 SFTP / 主工作区卡片的右边框严格对齐
     */
    public void updateRightAlignment() {
        int rightMargin = 44; // 默认备用值：farRightBarPanel (40) + centerWrapper 边距 (4)
        if (mainWindow != null && mainWindow.getFarRightBarPanel() != null) {
            int farRightW = mainWindow.getFarRightBarPanel().getWidth();
            if (farRightW <= 0) {
                farRightW = mainWindow.getFarRightBarPanel().getPreferredSize().width;
                if (mainWindow.getFarRightBarPanel().getBorder() != null) {
                    Insets insets = mainWindow.getFarRightBarPanel().getBorder().getBorderInsets(mainWindow.getFarRightBarPanel());
                    if (insets != null) {
                        farRightW += insets.left + insets.right;
                    }
                }
            }
            int centerWrapperRight = 4;
            if (mainWindow.getCenterWrapper() != null && mainWindow.getCenterWrapper().getBorder() != null) {
                Insets insets = mainWindow.getCenterWrapper().getBorder().getBorderInsets(mainWindow.getCenterWrapper());
                if (insets != null) {
                    centerWrapperRight = insets.right;
                }
            }
            rightMargin = farRightW + centerWrapperRight;
        }
        if (rightBox != null) {
            rightBox.setBorder(new EmptyBorder(0, 0, 0, rightMargin));
        }
    }

    @Override
    public void doLayout() {
        updateRightAlignment();
        super.doLayout();
    }

    @Override
    public void addNotify() {
        super.addNotify();
        updateRightAlignment();
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        EventBusManager.subscribe(ClearStatusBarEvent.class, e -> clearStatus());
    }

    public void setStatusText(String text) {
        SwingUtilities.invokeLater(() -> statusTextLabel.setText(text));
    }

    public void clearStatus() {
        SwingUtilities.invokeLater(() -> {
            statusTextLabel.setText("");
            progressBar.setVisible(false);
        });
    }

    public void showProgress(int percent) {
        SwingUtilities.invokeLater(() -> {
            progressBar.setVisible(true);
            progressBar.setValue(percent);
        });
    }

    public com.jgl.bovinishell.ui.transfer.TransferStatusBarWidget getTransferStatusBarWidget() {
        return transferStatusBarWidget;
    }
}
