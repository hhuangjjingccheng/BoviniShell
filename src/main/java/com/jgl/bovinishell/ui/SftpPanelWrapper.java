package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.SessionSwitchedEvent;
import com.jgl.bovinishell.core.event.SshSessionStatusEvent;
import com.jgl.bovinishell.core.event.TerminalTabSwitchedEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.utils.I18nUtils;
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
        headerPanel.setOpaque(false);
        headerPanel.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        headerPanel.setBorder(ThemeUtils.createHeaderBorder());

        titleLabel = new JLabel(I18nUtils.getString(I18nKeys.SFTP_TITLE));
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 12f));
        headerPanel.add(titleLabel, BorderLayout.WEST);

        JPanel btnPanel = new JPanel(new GridBagLayout());
        btnPanel.setOpaque(false);

        JButton refreshBtn = createHeaderBtn(AppIcons.REFRESH, I18nUtils.getString(I18nKeys.COMMON_REFRESH));
        refreshBtn.addActionListener(e -> {
            if (currentWidget != null) {
                currentWidget.refresh();
            } else {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.COMMON_NO_ACTIVE_SESSION));
            }
        });

        JButton uploadBtn = createHeaderBtn(AppIcons.UPLOAD, I18nUtils.getString(I18nKeys.COMMON_UPLOAD));
        uploadBtn.addActionListener(e -> {
            if (currentWidget != null) {
                currentWidget.showUploadMenu(uploadBtn);
            } else {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.COMMON_NO_ACTIVE_SESSION));
            }
        });

        JButton downloadBtn = createHeaderBtn(AppIcons.DOWNLOAD, I18nUtils.getString(I18nKeys.COMMON_DOWNLOAD));
        downloadBtn.addActionListener(e -> {
            if (currentWidget != null) {
                currentWidget.download();
            } else {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.COMMON_NO_ACTIVE_SESSION));
            }
        });

        JButton foldBtn = createHeaderBtn(AppIcons.MINUS, I18nUtils.getString(I18nKeys.COMMON_MINIMIZE));
        foldBtn.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("Sftp")));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.CENTER;
        gbc.insets = new Insets(0, 0, 0, 2);
        btnPanel.add(refreshBtn, gbc);

        gbc.insets = new Insets(0, 2, 0, 2);
        btnPanel.add(uploadBtn, gbc);

        gbc.insets = new Insets(0, 2, 0, 2);
        btnPanel.add(downloadBtn, gbc);

        gbc.insets = new Insets(0, 2, 0, 0);
        btnPanel.add(foldBtn, gbc);

        headerPanel.add(btnPanel, BorderLayout.EAST);
        add(headerPanel, BorderLayout.NORTH);

        // 2. 主体内容面板
        contentPanel = new JPanel(new BorderLayout());
        contentPanel.setBackground(ThemeUtils.getCardBackgroundColor());
        contentPanel.setOpaque(false);
        add(contentPanel, BorderLayout.CENTER);

        noSessionLabel = new JLabel(I18nUtils.getString(I18nKeys.COMMON_NO_ACTIVE_SESSION));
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
        EventBusManager.subscribe(SshSessionStatusEvent.class, event -> {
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
        String baseTitle = I18nUtils.getString(I18nKeys.SFTP_TITLE);
        if (tabId == null || terminalAreaController == null) {
            titleLabel.setText(baseTitle);
            titleLabel.setToolTipText(baseTitle);
            contentPanel.add(noSessionLabel, BorderLayout.CENTER);
        } else {
            TerminalTab tab = terminalAreaController.getModel().getTab(tabId);
            com.jgl.bovinishell.ssh.SshService sshService = tab != null ? tab.getSshService() : null;
            if (tab != null && sshService != null && sshService.isConnected()) {
                String name = tab.getConfig() != null && tab.getConfig().getName() != null && !tab.getConfig().getName().isEmpty()
                        ? tab.getConfig().getName() : (tab.getConfig() != null ? tab.getConfig().getHost() : "");
                titleLabel.setText(name.isEmpty() ? baseTitle : baseTitle + " - [" + name + "]");
                titleLabel.setToolTipText(name.isEmpty() ? baseTitle : baseTitle + " - " + name);

                SftpBrowserWidget existing = widgetCache.get(tabId);
                if (existing != null && existing.getSshService() != sshService) {
                    widgetCache.remove(tabId);
                    existing = null;
                }

                // If file tab, attempt to reuse widget matching same sshService
                if (existing == null) {
                    for (SftpBrowserWidget w : widgetCache.values()) {
                        if (w.getSshService() == sshService) {
                            existing = w;
                            break;
                        }
                    }
                }

                if (existing == null) {
                    existing = new SftpBrowserWidget(sshService, tab.getConfig());
                }
                widgetCache.put(tabId, existing);
                existing.setSessionConfig(tab.getConfig());
                currentWidget = existing;
                contentPanel.add(existing, BorderLayout.CENTER);
            } else {
                titleLabel.setText(baseTitle);
                titleLabel.setToolTipText(baseTitle);
                contentPanel.add(noSessionLabel, BorderLayout.CENTER);
            }
        }
        if (terminalAreaController != null && terminalAreaController.getModel() != null) {
            widgetCache.keySet().removeIf(id -> terminalAreaController.getModel().getTab(id) == null);
        }
        contentPanel.revalidate();
        contentPanel.repaint();
    }

    private JButton createHeaderBtn(AppIcons icon, String tooltip) {
        JButton btn = new JButton();
        btn.setIcon(icon.get(AppIcons.SIZE_SMALL));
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
