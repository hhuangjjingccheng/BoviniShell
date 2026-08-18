package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.extras.FlatSVGIcon;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.TerminalTabSwitchedEvent;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import java.awt.*;
import java.util.HashMap;
import java.util.Map;

public class SftpPanelWrapper extends RoundedCardPanel {
    private final TerminalAreaController terminalAreaController;
    private final Map<String, SftpBrowserWidget> widgetCache = new HashMap<>();
    private final JPanel contentPanel;
    private final JLabel noSessionLabel;
    private SftpBrowserWidget currentWidget;

    public SftpPanelWrapper(TerminalAreaController terminalAreaController) {
        super(new BorderLayout());
        this.terminalAreaController = terminalAreaController;
        setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        // Header
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        headerPanel.setBorder(ThemeUtils.createHeaderBorder());
        JLabel titleLabel = new JLabel("SFTP");
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 12f));
        headerPanel.add(titleLabel, BorderLayout.WEST);
        JPanel btnPanel = new JPanel();
        btnPanel.setLayout(new BoxLayout(btnPanel, BoxLayout.X_AXIS));
        btnPanel.setOpaque(false);
        JButton refreshBtn = createHeaderBtn("refresh.svg", "刷新");
        refreshBtn.setAlignmentY(Component.CENTER_ALIGNMENT);
        refreshBtn.addActionListener(e -> {
            if (currentWidget != null) currentWidget.refresh();
        });
        JButton uploadBtn = createHeaderBtn("upload.svg", "上传");
        uploadBtn.setAlignmentY(Component.CENTER_ALIGNMENT);
        uploadBtn.addActionListener(e -> {
            if (currentWidget != null) currentWidget.upload();
        });
        JButton downloadBtn = createHeaderBtn("download.svg", "下载");
        downloadBtn.setAlignmentY(Component.CENTER_ALIGNMENT);
        downloadBtn.addActionListener(e -> {
            if (currentWidget != null) currentWidget.download();
        });
        btnPanel.add(refreshBtn);
        btnPanel.add(Box.createHorizontalStrut(4));
        btnPanel.add(uploadBtn);
        btnPanel.add(Box.createHorizontalStrut(4));
        btnPanel.add(downloadBtn);
        headerPanel.add(btnPanel, BorderLayout.EAST);
        add(headerPanel, BorderLayout.NORTH);
        contentPanel = new JPanel(new BorderLayout());
        contentPanel.setOpaque(false);
        add(contentPanel, BorderLayout.CENTER);
        noSessionLabel = new JLabel("暂无活跃连接");
        noSessionLabel.setHorizontalAlignment(SwingConstants.CENTER);
        // Listen for tab switch
        EventBusManager.subscribe(TerminalTabSwitchedEvent.class, event -> {
            SwingUtilities.invokeLater(() -> updateSftpView(event.getTabId()));
        });
        updateSftpView(null);
    }

    private void updateSftpView(String tabId) {
        contentPanel.removeAll();
        currentWidget = null;
        if (tabId == null) {
            contentPanel.add(noSessionLabel, BorderLayout.CENTER);
        } else {
            TerminalTab tab = terminalAreaController.getModel().getTab(tabId);
            if (tab != null && tab.getTerminalPanel() != null && tab.getTerminalPanel().getSshService() != null) {
                SftpBrowserWidget widget = widgetCache.computeIfAbsent(tabId, id -> new SftpBrowserWidget(tab.getTerminalPanel().getSshService()));
                currentWidget = widget;
                contentPanel.add(widget, BorderLayout.CENTER);
            } else {
                contentPanel.add(noSessionLabel, BorderLayout.CENTER);
            }
        }
        contentPanel.revalidate();
        contentPanel.repaint();
    }

    private JButton createHeaderBtn(String iconName, String tooltip) {
        JButton btn = new JButton();
        btn.setIcon(new FlatSVGIcon("icon/" + iconName, 16, 16));
        btn.setToolTipText(tooltip);
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.setFocusable(false);
        btn.setPreferredSize(new Dimension(28, 28));
        return btn;
    }

    public void removeWidgetCache(String tabId) {
        widgetCache.remove(tabId);
    }
}
