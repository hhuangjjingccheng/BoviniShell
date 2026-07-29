package com.jgl.fxshell.ui;

import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.ClearStatusBarEvent;
import com.jgl.fxshell.core.event.NewNotificationEvent;
import com.jgl.fxshell.utils.I18nUtils;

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
    private final JButton clearBtn;

    public StatusBarPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        setLayout(new BorderLayout());
        setOpaque(true);
        setPreferredSize(new Dimension(0, 24));
        setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1, 0, 0, 0, UIManager.getColor("Separator.foreground")),
            BorderFactory.createEmptyBorder(2, 8, 2, 8)
        ));

        statusTextLabel = new JLabel(I18nUtils.getString("index.welcome.desc"));
        statusTextLabel.setFont(statusTextLabel.getFont().deriveFont(11f));
        add(statusTextLabel, BorderLayout.WEST);

        JPanel rightBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightBox.setOpaque(false);

        progressBar = new JProgressBar();
        progressBar.setPreferredSize(new Dimension(120, 14));
        progressBar.setVisible(false);

        clearBtn = new JButton("✕");
        clearBtn.setToolTipText("清除状态栏提示");
        clearBtn.setFocusable(false);
        clearBtn.setPreferredSize(new Dimension(16, 16));
        clearBtn.setMargin(new Insets(0, 0, 0, 0));
        clearBtn.setFont(clearBtn.getFont().deriveFont(9f));
        clearBtn.addActionListener(e -> clearStatus());

        rightBox.add(progressBar);
        rightBox.add(clearBtn);

        add(rightBox, BorderLayout.EAST);

        // 订阅事件
        EventBusManager.subscribe(ClearStatusBarEvent.class, e -> clearStatus());
        EventBusManager.subscribe(NewNotificationEvent.class, e -> {
            if (e.getItem() != null) {
                String text = e.getItem().getSubtitle() != null ? e.getItem().getSubtitle() : e.getItem().getTitle();
                setStatusText(text);
            }
        });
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
