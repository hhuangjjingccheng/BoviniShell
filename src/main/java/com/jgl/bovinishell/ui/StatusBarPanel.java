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
        setBorder(new EmptyBorder(2, 6, 2, 6));

        statusTextLabel = new JLabel("");
        statusTextLabel.setFont(statusTextLabel.getFont().deriveFont(11f));
        add(statusTextLabel, BorderLayout.WEST);

        rightBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightBox.setOpaque(false);

        progressBar = new JProgressBar();
        progressBar.setPreferredSize(new Dimension(120, 14));
        progressBar.setVisible(false);
        rightBox.add(progressBar);

        add(rightBox, BorderLayout.EAST);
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
}
