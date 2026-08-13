package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ClearStatusBarEvent;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.utils.I18nUtils;

import javax.swing.*;
import java.awt.*;

/**
 * 底部状态栏组件 (StatusBarPanel)
 * 显示程序全局状态提示、后台任务进度条与清除按钮
 */
public class StatusBarPanel extends JPanel {
    private final MainWindow mainWindow;
    private final JLabel statusTextLabel;
    private final JProgressBar progressBar;

    public StatusBarPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        setLayout(new BorderLayout());
        setOpaque(true);
        setPreferredSize(new Dimension(0, 24));
        setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));

        statusTextLabel = new JLabel("");
        statusTextLabel.setFont(statusTextLabel.getFont().deriveFont(11f));
        add(statusTextLabel, BorderLayout.WEST);

        JPanel rightBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightBox.setOpaque(false);

        progressBar = new JProgressBar();
        progressBar.setPreferredSize(new Dimension(120, 14));
        progressBar.setVisible(false);

        rightBox.add(progressBar);

        add(rightBox, BorderLayout.EAST);

        // 订阅事件
        EventBusManager.subscribe(ClearStatusBarEvent.class, e -> clearStatus());
        // EventBusManager.subscribe(NewNotificationEvent.class, ...);
    }

    public void setStatusText(String text) {
        // SwingUtilities.invokeLater(() -> statusTextLabel.setText(text));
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
