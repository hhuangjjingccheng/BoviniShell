package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.core.event.SessionSwitchedEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.beans.Beans;

/**
 * 最右侧图标导航栏 (FarRightBarPanel)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 * 保持常态可点击视觉，若当前无活跃连接则弹出友好气泡提示。
 */
public class FarRightBarPanel extends JPanel {
    private MainWindow mainWindow;
    private RightToolIconButton sysInfoIcon;
    private RightToolIconButton notificationIcon;
    private RightToolIconButton keyManagerIcon;
    private RightToolIconButton mcpIcon;
    private RightToolIconButton playbookIcon;
    private RightToolIconButton knowledgeBaseIcon;
    private boolean hasActiveSession = false;
    private JPanel topGroup;
    private GridBagConstraints gbc_sysInfo;
    private Color notificationBadgeColor;
    private boolean hasUnreadErrorNotification = false;

    public static class RightToolIconButton extends JButton {
        private final AppIcons appIcon;

        public RightToolIconButton() {
            this(AppIcons.COMPUTER, I18nUtils.getString(I18nKeys.COMMON_INFO));
        }

        public RightToolIconButton(AppIcons icon, String tooltip) {
            this.appIcon = icon != null ? icon : AppIcons.COMPUTER;
            refreshThemeIcon();
            setToolTipText(tooltip);
            putClientProperty("JButton.buttonType", "toolBarButton");
            setFocusable(false);
            setAlignmentX(Component.CENTER_ALIGNMENT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setMargin(new Insets(4, 4, 4, 4));
            setMaximumSize(new Dimension(32, 32));
            setPreferredSize(new Dimension(32, 32));
        }

        public RightToolIconButton(String iconName, String tooltip) {
            this(AppIcons.fromFileName(iconName), tooltip);
        }

        public void refreshThemeIcon() {
            if (appIcon != null) {
                setIcon(appIcon.get(AppIcons.SIZE_LARGE));
            }
        }

        @Override
        public void updateUI() {
            super.updateUI();
            refreshThemeIcon();
        }

        @Override
        public Point getToolTipLocation(MouseEvent e) {
            JToolTip tip = createToolTip();
            tip.setTipText(getToolTipText());
            Dimension d = tip.getPreferredSize();
            return new Point(-d.width - 4, 0);
        }
    }

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public FarRightBarPanel() {
        this(null);
    }

    public FarRightBarPanel(MainWindow mainWindow) {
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
        setOpaque(false);
        setBackground(ThemeUtils.getMainBackgroundColor());
        setPreferredSize(new Dimension(36, 0));
        setMinimumSize(new Dimension(36, 0));
        setMaximumSize(new Dimension(36, Integer.MAX_VALUE));
        setBorder(new EmptyBorder(0, 0, 0, 4));

        topGroup = new JPanel(new GridBagLayout());
        topGroup.setOpaque(false);

        sysInfoIcon = new RightToolIconButton(AppIcons.COMPUTER,
                I18nUtils.getString(I18nKeys.SYSINFO_TITLE) + ShortcutManager.getToolWindowShortcutHint(4));
        gbc_sysInfo = new GridBagConstraints();
        gbc_sysInfo.gridx = 0;
        gbc_sysInfo.gridy = 0;
        gbc_sysInfo.anchor = GridBagConstraints.CENTER;
        gbc_sysInfo.insets = new Insets(28, 0, 4, 0);
        topGroup.add(sysInfoIcon, gbc_sysInfo);

        notificationIcon = new RightToolIconButton(AppIcons.NOTICE,
                I18nUtils.getString(I18nKeys.NOTIFICATION_TITLE) + ShortcutManager.getToolWindowShortcutHint(5)) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                SideBarBadgePainter.paintBadge(g, getWidth(), getHeight(), notificationBadgeColor,
                        SideBarBadgePainter.BadgeCorner.TOP_RIGHT);
            }
        };
        GridBagConstraints gbc_notification = new GridBagConstraints();
        gbc_notification.gridx = 0;
        gbc_notification.gridy = 1;
        gbc_notification.anchor = GridBagConstraints.CENTER;
        gbc_notification.insets = new Insets(0, 0, 4, 0);
        topGroup.add(notificationIcon, gbc_notification);

        keyManagerIcon = new RightToolIconButton(AppIcons.KEY,
                I18nUtils.getString(I18nKeys.KEYMANAGER_TITLE) + ShortcutManager.getToolWindowShortcutHint(6));
        GridBagConstraints gbc_keyManager = new GridBagConstraints();
        gbc_keyManager.gridx = 0;
        gbc_keyManager.gridy = 2;
        gbc_keyManager.anchor = GridBagConstraints.CENTER;
        gbc_keyManager.insets = new Insets(0, 0, 4, 0);
        topGroup.add(keyManagerIcon, gbc_keyManager);

        mcpIcon = new RightToolIconButton(AppIcons.AI,
                I18nUtils.getString(I18nKeys.MCP_TITLE));
        GridBagConstraints gbc_mcp = new GridBagConstraints();
        gbc_mcp.gridx = 0;
        gbc_mcp.gridy = 3;
        gbc_mcp.anchor = GridBagConstraints.CENTER;
        gbc_mcp.insets = new Insets(0, 0, 4, 0);
        topGroup.add(mcpIcon, gbc_mcp);

        playbookIcon = new RightToolIconButton(AppIcons.PLAYBOOK,
                I18nUtils.getString(I18nKeys.PLAYBOOK_NAV_TITLE));
        GridBagConstraints gbc_playbook = new GridBagConstraints();
        gbc_playbook.gridx = 0;
        gbc_playbook.gridy = 4;
        gbc_playbook.anchor = GridBagConstraints.CENTER;
        gbc_playbook.insets = new Insets(0, 0, 4, 0);
        topGroup.add(playbookIcon, gbc_playbook);

        knowledgeBaseIcon = new RightToolIconButton(AppIcons.FOLDER_SCRIPT,
                I18nUtils.getString(I18nKeys.RAG_PANEL_TITLE));
        GridBagConstraints gbc_kb = new GridBagConstraints();
        gbc_kb.gridx = 0;
        gbc_kb.gridy = 5;
        gbc_kb.anchor = GridBagConstraints.CENTER;
        gbc_kb.insets = new Insets(0, 0, 4, 0);
        topGroup.add(knowledgeBaseIcon, gbc_kb);

        add(topGroup, BorderLayout.NORTH);
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        sysInfoIcon.addActionListener(e -> toggleSystemInfo());
        notificationIcon.addActionListener(e -> {
            clearNotificationBadge();
            EventBusManager.post(new ToggleToolWindowEvent("Notification"));
        });
        keyManagerIcon.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("KeyManager")));
        mcpIcon.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("McpMonitor")));
        playbookIcon.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("Playbook")));
        knowledgeBaseIcon.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("KnowledgeBase")));

        EventBusManager.subscribeWeak(this, SessionSwitchedEvent.class, event -> {
            SwingUtilities.invokeLater(() -> {
                this.hasActiveSession = event.getSshService() != null &&
                        event.getSshService().getSession() != null &&
                        !event.getSshService().getSession().isClosed();
            });
        });

        EventBusManager.subscribeWeak(this, NewNotificationEvent.class, event -> {
            if (event != null && event.getItem() != null) {
                onNotificationReceived(event.getItem());
            }
        });

        EventBusManager.subscribeWeak(this, ToggleToolWindowEvent.class, event -> {
            if (event != null && "Notification".equalsIgnoreCase(event.getToolWindowId())) {
                clearNotificationBadge();
            }
        });
    }

    /**
     * 处理新到达的通知并在右上角点亮提示圆点：
     * <ul>
     *   <li>若通知面板当前已展开，则直接视为已读，不重复点亮圆点；</li>
     *   <li>错误通知（{@link NotificationItem.NotificationType#ERROR}）点亮为红色并具有最高优先级；</li>
     *   <li>正常通知（{@code INFO / SUCCESS / WARNING}）点亮为绿色（未读期间若有错误通知则保持红色直至已读）。</li>
     * </ul>
     */
    public void onNotificationReceived(NotificationItem item) {
        if (item == null) {
            return;
        }
        Runnable task = () -> {
            if (isNotificationPanelActive()) {
                return;
            }
            boolean isError = item.getType() == NotificationItem.NotificationType.ERROR;
            if (isError) {
                hasUnreadErrorNotification = true;
                notificationBadgeColor = ThemeUtils.getDangerColor();
            } else if (!hasUnreadErrorNotification) {
                notificationBadgeColor = ThemeUtils.getSuccessColor();
            }
            notificationIcon.repaint();
        };
        if (SwingUtilities.isEventDispatchThread()) {
            task.run();
        } else {
            SwingUtilities.invokeLater(task);
        }
    }

    /**
     * 清除右侧通知图标右上角的未读提示圆点。
     */
    public void clearNotificationBadge() {
        Runnable task = () -> {
            hasUnreadErrorNotification = false;
            notificationBadgeColor = null;
            notificationIcon.repaint();
        };
        if (SwingUtilities.isEventDispatchThread()) {
            task.run();
        } else {
            SwingUtilities.invokeLater(task);
        }
    }

    private boolean isNotificationPanelActive() {
        if (mainWindow != null && mainWindow.getToolWindowManager() != null) {
            return "Notification".equalsIgnoreCase(mainWindow.getToolWindowManager().getActiveRightWindow());
        }
        return false;
    }

    public Color getNotificationBadgeColor() {
        return notificationBadgeColor;
    }

    public Rectangle getNotificationBadgeBounds() {
        int w = notificationIcon.getWidth() > 0 ? notificationIcon.getWidth() : notificationIcon.getPreferredSize().width;
        int h = notificationIcon.getHeight() > 0 ? notificationIcon.getHeight() : notificationIcon.getPreferredSize().height;
        return SideBarBadgePainter.computeBadgeBounds(w, h, SideBarBadgePainter.BadgeCorner.TOP_RIGHT);
    }

    /**
     * 切换右侧系统信息面板（无活跃连接时弹出友好气泡提示）
     */
    public void toggleSystemInfo() {
        if (hasActiveSession) {
            if (mainWindow != null && mainWindow.getToolWindowManager() != null) {
                mainWindow.getToolWindowManager().toggleToolWindow("SystemInfo");
            } else {
                EventBusManager.post(new ToggleToolWindowEvent("SystemInfo"));
            }
        } else {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.COMMON_NO_ACTIVE_SESSION));
        }
    }

    public void setHasActiveSession(boolean hasActiveSession) {
        this.hasActiveSession = hasActiveSession;
    }

    /**
     * 动态应用紧凑排版模式（缩小右侧导航栏宽度与外边距）
     */
    public void applyCompactMode(boolean compact) {
        int width = compact ? 30 : 36;
        setPreferredSize(new Dimension(width, 0));
        setMinimumSize(new Dimension(width, 0));
        setMaximumSize(new Dimension(width, Integer.MAX_VALUE));
        setBorder(new EmptyBorder(0, 0, 0, compact ? 2 : 4));
        revalidate();
        repaint();
    }

    /**
     * 动态更新顶部首个图标的外边距，确保与中间主工作区卡片顶部水平对齐
     *
     * @param topInset 顶部间距 (px)
     */
    public void updateTopOffset(int topInset) {
        if (gbc_sysInfo != null && topGroup != null) {
            gbc_sysInfo.insets = new Insets(topInset, 0, 4, 0);
            ((GridBagLayout) topGroup.getLayout()).setConstraints(sysInfoIcon, gbc_sysInfo);
            topGroup.revalidate();
            topGroup.repaint();
        }
    }

    public RightToolIconButton getSysInfoIcon() {
        return sysInfoIcon;
    }

    public RightToolIconButton getNotificationIcon() {
        return notificationIcon;
    }

    public RightToolIconButton getKeyManagerIcon() {
        return keyManagerIcon;
    }

    public RightToolIconButton getMcpIcon() {
        return mcpIcon;
    }

    public RightToolIconButton getPlaybookIcon() {
        return playbookIcon;
    }

    public RightToolIconButton getKnowledgeBaseIcon() {
        return knowledgeBaseIcon;
    }
}
