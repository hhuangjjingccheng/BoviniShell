package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.extras.FlatSVGIcon;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.SessionSwitchedEvent;
import com.jgl.bovinishell.core.event.TerminalTabSwitchedEvent;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;

import javax.swing.*;
import java.awt.*;
import java.beans.Beans;
import java.util.HashMap;
import java.util.Map;

/**
 * 左侧 SFTP 文件管理卡片容器 (SftpPanelWrapper)
 * <p>
 * 卡片顶部与整体视觉风格严格对齐资源管理器 (ExplorerPanel) 标准。
 */
public class SftpPanelWrapper extends RoundedCardPanel {
    private final TerminalAreaController terminalAreaController;
    private final Map<String, SftpBrowserWidget> widgetCache = new HashMap<>();
    private final JPanel contentPanel;
    private final JLabel noSessionLabel;
    private JLabel titleLabel;
    private SftpBrowserWidget currentWidget;

    public SftpPanelWrapper() {
        this(null);
    }

    public SftpPanelWrapper(TerminalAreaController terminalAreaController) {
        super(new BorderLayout());
        this.terminalAreaController = terminalAreaController;

        // 1. 顶栏：标题 + 右侧操作按钮组 (与 ExplorerPanel 完全统一)
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(ThemeUtils.getCardBackgroundColor());
        headerPanel.setOpaque(true);
        headerPanel.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        headerPanel.setBorder(ThemeUtils.createHeaderBorder());

        titleLabel = new JLabel("SFTP");
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 12f));
        headerPanel.add(titleLabel, BorderLayout.WEST);

        JPanel btnPanel = new JPanel(new GridBagLayout());
        btnPanel.setOpaque(false);

        JButton refreshBtn = createHeaderBtn("refresh.svg", "刷新");
        refreshBtn.addActionListener(e -> {
            if (currentWidget != null) {
                currentWidget.refresh();
            } else {
                ToastUtils.showToast(this, "暂无活跃的连接");
            }
        });

        JButton uploadBtn = createHeaderBtn("upload.svg", "上传");
        uploadBtn.addActionListener(e -> {
            if (currentWidget != null) {
                currentWidget.upload();
            } else {
                ToastUtils.showToast(this, "暂无活跃的连接");
            }
        });

        JButton downloadBtn = createHeaderBtn("download.svg", "下载");
        downloadBtn.addActionListener(e -> {
            if (currentWidget != null) {
                currentWidget.download();
            } else {
                ToastUtils.showToast(this, "暂无活跃的连接");
            }
        });

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.CENTER;
        gbc.insets = new Insets(0, 0, 0, 2);
        btnPanel.add(refreshBtn, gbc);

        gbc.insets = new Insets(0, 2, 0, 2);
        btnPanel.add(uploadBtn, gbc);

        gbc.insets = new Insets(0, 2, 0, 0);
        btnPanel.add(downloadBtn, gbc);

        headerPanel.add(btnPanel, BorderLayout.EAST);
        add(headerPanel, BorderLayout.NORTH);

        // 2. 主体内容面板
        contentPanel = new JPanel(new BorderLayout());
        contentPanel.setBackground(ThemeUtils.getCardBackgroundColor());
        contentPanel.setOpaque(true);
        add(contentPanel, BorderLayout.CENTER);

        noSessionLabel = new JLabel("暂无活跃连接");
        noSessionLabel.setHorizontalAlignment(SwingConstants.CENTER);
        noSessionLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        noSessionLabel.setFont(noSessionLabel.getFont().deriveFont(12f));

        if (!Beans.isDesignTime()) {
            initEvents();
        }
        updateSftpView(null);
    }

    private void initEvents() {
        EventBusManager.subscribe(TerminalTabSwitchedEvent.class, event -> {
            SwingUtilities.invokeLater(() -> updateSftpView(event.getTabId()));
        });
        EventBusManager.subscribe(SessionSwitchedEvent.class, event -> {
            SwingUtilities.invokeLater(this::refreshCurrentSession);
        });
        EventBusManager.subscribe(FolderSwitchedEvent.class, event -> {
            SwingUtilities.invokeLater(this::refreshCurrentSession);
        });
    }

    private void refreshCurrentSession() {
        if (terminalAreaController == null || terminalAreaController.getModel() == null) {
            updateSftpView(null);
            return;
        }
        SwingTerminalPanel currentPanel = terminalAreaController.getSessionManager().getCurrentTerminalPanel();
        if (currentPanel != null) {
            TerminalTab tab = terminalAreaController.getModel().getTabByPanel(currentPanel);
            updateSftpView(tab != null ? tab.getId() : null);
        } else {
            updateSftpView(null);
        }
    }

    private void updateSftpView(String tabId) {
        contentPanel.removeAll();
        currentWidget = null;
        if (tabId == null || terminalAreaController == null) {
            titleLabel.setText("SFTP");
            titleLabel.setToolTipText("SFTP 文件管理器");
            contentPanel.add(noSessionLabel, BorderLayout.CENTER);
        } else {
            TerminalTab tab = terminalAreaController.getModel().getTab(tabId);
            if (tab != null && tab.getTerminalPanel() != null && tab.getTerminalPanel().getSshService() != null
                    && tab.getTerminalPanel().getSshService().getSession() != null
                    && !tab.getTerminalPanel().getSshService().getSession().isClosed()) {
                String name = tab.getConfig() != null && tab.getConfig().getName() != null && !tab.getConfig().getName().isEmpty()
                        ? tab.getConfig().getName() : (tab.getConfig() != null ? tab.getConfig().getHost() : "");
                titleLabel.setText("SFTP");
                titleLabel.setToolTipText(name.isEmpty() ? "SFTP 文件管理器" : "SFTP 文件管理器 - " + name);
                SftpBrowserWidget widget = widgetCache.computeIfAbsent(tabId, id -> new SftpBrowserWidget(tab.getTerminalPanel().getSshService()));
                currentWidget = widget;
                contentPanel.add(widget, BorderLayout.CENTER);
            } else {
                titleLabel.setText("SFTP");
                titleLabel.setToolTipText("SFTP 文件管理器");
                contentPanel.add(noSessionLabel, BorderLayout.CENTER);
            }
        }
        contentPanel.revalidate();
        contentPanel.repaint();
    }

    private JButton createHeaderBtn(String iconName, String tooltip) {
        JButton btn = new JButton();
        btn.setIcon(new FlatSVGIcon("icon/" + iconName, 14, 14));
        btn.setToolTipText(tooltip);
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.setFocusable(false);
        btn.setPreferredSize(new Dimension(24, 24));
        btn.setMinimumSize(new Dimension(24, 24));
        btn.setMaximumSize(new Dimension(24, 24));
        btn.setMargin(new Insets(2, 2, 2, 2));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    public void removeWidgetCache(String tabId) {
        widgetCache.remove(tabId);
    }
}
