package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.extras.FlatSVGIcon;
import com.formdev.flatlaf.ui.FlatNativeMacLibrary;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.config.SessionManager;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent;
import com.jgl.bovinishell.core.event.ShowExplorerViewEvent;
import com.jgl.bovinishell.ui.dialog.KeyManagerDialog;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.PopupMenuUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.beans.Beans;
import java.util.List;

/**
 * 顶栏组件 (TopBarPanel)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class TopBarPanel extends JPanel {
    private static final Color[] AVATAR_COLORS = {
            new Color(0x5B, 0x2D, 0xCF),
            new Color(0x0D, 0x71, 0xBB),
            new Color(0xE8, 0x4B, 0x3A),
            new Color(0x1F, 0xAA, 0x55),
            new Color(0xE6, 0x7E, 0x23),
            new Color(0xC0, 0x39, 0x8D),
            new Color(0x20, 0x83, 0x8D),
            new Color(0x8B, 0x44, 0xC1),
    };

    private MainWindow mainWindow;
    private JButton projectDropdownBtn;
    private JButton moreBtn;
    private JLabel avatarBadge;
    private Component nativeTrafficLightsPlaceholder;
    private Component avatarGapStrut;
    private JPanel fakeTrafficLightsPanel;
    private JPanel leftBox;
    private JPanel rightBox;
    private String currentFolder = AppConstants.DEFAULT_FOLDER;

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public TopBarPanel() {
        this(null);
    }

    public TopBarPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        initComponents();
        initData();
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
        putClientProperty(FlatClientProperties.COMPONENT_TITLE_BAR_CAPTION, true);
        setBorder(new EmptyBorder(4, 0, 4, 8));

        // 1. 左侧：Avatar 徽章 + 项目/分类下拉按钮
        leftBox = new JPanel();
        leftBox.setLayout(new BoxLayout(leftBox, BoxLayout.X_AXIS));
        leftBox.setOpaque(false);

        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("mac")) {
            fakeTrafficLightsPanel = createFakeMacTrafficLights();
            fakeTrafficLightsPanel.setVisible(false);
            leftBox.add(fakeTrafficLightsPanel);

            nativeTrafficLightsPlaceholder = Box.createHorizontalStrut(76);
            leftBox.add(nativeTrafficLightsPlaceholder);

            avatarGapStrut = Box.createHorizontalStrut(16);
            leftBox.add(avatarGapStrut);
        } else {
            leftBox.add(Box.createHorizontalStrut(6));
        }

        avatarBadge = new JLabel();
        avatarBadge.setOpaque(false);
        leftBox.add(avatarBadge);
        leftBox.add(Box.createHorizontalStrut(6));

        projectDropdownBtn = new JButton("默认 ∨");
        projectDropdownBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        projectDropdownBtn.setFocusable(false);
        leftBox.add(projectDropdownBtn);

        // 2. 右侧：更多菜单按钮
        rightBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightBox.setOpaque(false);

        moreBtn = new JButton();
        moreBtn.setIcon(new FlatSVGIcon("icon/more-vertical.svg", 16, 16));
        moreBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        moreBtn.setToolTipText("更多");
        moreBtn.setFocusable(false);
        rightBox.add(moreBtn);

        add(leftBox, BorderLayout.WEST);
        add(rightBox, BorderLayout.EAST);
    }

    /**
     * 运行时数据加载
     */
    private void initData() {
        String display = AppConstants.DEFAULT_FOLDER.equals(currentFolder) ?
                I18nUtils.getString(I18nKeys.INDEX_FOLDER_DEFAULT) : currentFolder;
        if (display == null || display.isEmpty() || display.startsWith("!")) {
            display = "默认";
        }
        String initial = display.length() >= 2
                ? display.substring(0, 2).toUpperCase()
                : (display.length() > 0 ? String.valueOf(display.charAt(0)).toUpperCase() : "?");
        avatarBadge.setIcon(new AvatarIcon(initial, getAvatarColor(currentFolder)));
        projectDropdownBtn.setText(display + " ∨");
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        projectDropdownBtn.addActionListener(e -> {
            if (PopupMenuUtils.shouldBlockPopupReopen(projectDropdownBtn)) {
                return;
            }
            showProjectPopupMenu(projectDropdownBtn);
        });

        moreBtn.addActionListener(e -> {
            if (PopupMenuUtils.shouldBlockPopupReopen(moreBtn)) {
                return;
            }
            showMorePopupMenu(moreBtn);
        });

        EventBusManager.subscribe(FolderSwitchedEvent.class, event -> {
            SwingUtilities.invokeLater(() -> updateProjectDropdown(event.getFolderName()));
        });
    }

    public void updateMacPadding(boolean isFullScreen) {
        if (fakeTrafficLightsPanel != null) {
            fakeTrafficLightsPanel.setVisible(isFullScreen);
        }
        if (nativeTrafficLightsPlaceholder != null) {
            nativeTrafficLightsPlaceholder.setVisible(!isFullScreen);
        }
        revalidate();
        repaint();
    }

    public static class MacTrafficDot extends JPanel {
        private final Color color;
        private final String type;
        private final Runnable onClick;
        private boolean hovered = false;

        public MacTrafficDot() {
            this(new Color(0xFF5F56), "close", null);
        }

        public MacTrafficDot(Color color, String type, Runnable onClick) {
            this.color = color;
            this.type = type;
            this.onClick = onClick;
            setPreferredSize(new Dimension(12, 12));
            setMaximumSize(new Dimension(12, 12));
            setMinimumSize(new Dimension(12, 12));
            setOpaque(false);
            setAlignmentY(Component.CENTER_ALIGNMENT);
            if (onClick != null) {
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            }
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hovered = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hovered = false;
                    repaint();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e) && onClick != null) {
                        onClick.run();
                    }
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(color);
            g2.fill(new Ellipse2D.Float(0, 0, 12, 12));
            if (hovered && onClick != null) {
                g2.setColor(new Color(0, 0, 0, 150));
                g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                if ("close".equals(type)) {
                    g2.drawLine(3, 3, 9, 9);
                    g2.drawLine(9, 3, 3, 9);
                } else if ("max".equals(type)) {
                    Path2D path = new Path2D.Float();
                    path.moveTo(6.5, 2.5);
                    path.lineTo(2.5, 2.5);
                    path.lineTo(2.5, 6.5);
                    path.closePath();
                    path.moveTo(5.5, 9.5);
                    path.lineTo(9.5, 9.5);
                    path.lineTo(9.5, 5.5);
                    path.closePath();
                    g2.fill(path);
                }
            }
            g2.dispose();
        }
    }

    private JPanel createFakeMacTrafficLights() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.X_AXIS));
        panel.setOpaque(false);
        panel.setAlignmentY(Component.CENTER_ALIGNMENT);
        panel.setBorder(new EmptyBorder(0, 12, 0, 8));

        Color closeColor = new Color(0xFF5F56);
        Color minColor = new Color(0x505050);
        Color maxColor = new Color(0x27C93F);

        MacTrafficDot closeDot = new MacTrafficDot(closeColor, "close", () -> System.exit(0));
        MacTrafficDot minDot = new MacTrafficDot(minColor, "min", null);
        MacTrafficDot maxDot = new MacTrafficDot(maxColor, "max", () -> {
            try {
                if (FlatNativeMacLibrary.isLoaded()) {
                    FlatNativeMacLibrary.toggleWindowFullScreen(mainWindow);
                } else if (mainWindow != null) {
                    mainWindow.setExtendedState(Frame.NORMAL);
                }
            } catch (Throwable t) {
                if (mainWindow != null) {
                    mainWindow.setExtendedState(Frame.NORMAL);
                }
            }
        });

        panel.add(closeDot);
        panel.add(Box.createHorizontalStrut(8));
        panel.add(minDot);
        panel.add(Box.createHorizontalStrut(8));
        panel.add(maxDot);
        return panel;
    }

    public void updateProjectDropdown(String folderName) {
        this.currentFolder = folderName;
        String display = AppConstants.DEFAULT_FOLDER.equals(folderName) ?
                I18nUtils.getString(I18nKeys.INDEX_FOLDER_DEFAULT) : folderName;
        if (display == null || display.isEmpty() || display.startsWith("!")) {
            display = "默认";
        }
        projectDropdownBtn.setText(display + " ∨");
        String initial = display.length() >= 2
                ? display.substring(0, 2).toUpperCase()
                : (display.length() > 0 ? String.valueOf(display.charAt(0)).toUpperCase() : "?");
        avatarBadge.setIcon(new AvatarIcon(initial, getAvatarColor(folderName)));
    }

    private Color getAvatarColor(String name) {
        int idx = Math.abs(name.hashCode()) % AVATAR_COLORS.length;
        return AVATAR_COLORS[idx];
    }

    private void showProjectPopupMenu(JComponent invoker) {
        JPopupMenu menu = new JPopupMenu();
        AppConfig config = AppConfigManager.loadConfig();
        List<String> folders = config.getFolders();

        JMenuItem newItem = new JMenuItem("新建会话...");
        newItem.setIcon(UIManager.getIcon("Tree.leafIcon"));
        newItem.addActionListener(e -> EventBusManager.post(new OpenNewSessionDialogEvent()));
        menu.add(newItem);

        JMenuItem addFolderItem = new JMenuItem("新建项目分类...");
        addFolderItem.setIcon(UIManager.getIcon("Tree.closedIcon"));
        addFolderItem.addActionListener(e -> {
            String name = JOptionPane.showInputDialog(mainWindow, "请输入新分类名称：", "新建分类", JOptionPane.PLAIN_MESSAGE);
            if (name != null && !name.trim().isEmpty()) {
                String cleanName = name.trim();
                if (!config.getFolders().contains(cleanName)) {
                    config.getFolders().add(cleanName);
                    AppConfigManager.saveConfig(config);
                    if (mainWindow != null) {
                        mainWindow.switchFolder(cleanName);
                        mainWindow.refreshData();
                    }
                } else {
                    JOptionPane.showMessageDialog(mainWindow, "分类已存在！", "提示", JOptionPane.WARNING_MESSAGE);
                }
            }
        });
        menu.add(addFolderItem);
        menu.addSeparator();

        JLabel openedHeader = new JLabel("Open Projects");
        openedHeader.setFont(openedHeader.getFont().deriveFont(Font.BOLD, 10f));
        openedHeader.setForeground(UIManager.getColor("Label.disabledForeground"));
        openedHeader.setBorder(new EmptyBorder(6, 12, 4, 12));
        menu.add(openedHeader);

        JMenuItem currentItem = buildFolderMenuItem(currentFolder, config, menu, invoker);
        menu.add(currentItem);
        menu.addSeparator();

        JLabel allHeader = new JLabel("Recent Projects");
        allHeader.setFont(allHeader.getFont().deriveFont(Font.BOLD, 10f));
        allHeader.setForeground(UIManager.getColor("Label.disabledForeground"));
        allHeader.setBorder(new EmptyBorder(6, 12, 4, 12));
        menu.add(allHeader);

        for (String folder : folders) {
            if (!folder.equals(currentFolder)) {
                menu.add(buildFolderMenuItem(folder, config, menu, invoker));
            }
        }
        PopupMenuUtils.installToggleListener(menu, invoker);
        menu.show(invoker, 0, invoker.getHeight() + 4);
    }

    private JMenuItem buildFolderMenuItem(String folder, AppConfig config, JPopupMenu menu, JComponent invoker) {
        String displayName = AppConstants.DEFAULT_FOLDER.equals(folder)
                ? I18nUtils.getString(I18nKeys.INDEX_FOLDER_DEFAULT) : folder;
        if (displayName == null || displayName.isEmpty() || displayName.startsWith("!")) {
            displayName = "默认";
        }
        String initial = displayName.length() >= 2
                ? displayName.substring(0, 2).toUpperCase()
                : (displayName.length() > 0 ? String.valueOf(displayName.charAt(0)).toUpperCase() : "?");
        boolean isDark = UIManager.getBoolean("laf.dark");
        String pathColor = isDark ? "#7A7A7A" : "#8C8C8C";
        String htmlText = String.format(
                "<html><div style='padding-left: 4px;'><b>%s</b><br/><font color='%s'>~/Projects/%s</font></div></html>",
                displayName, pathColor, displayName
        );
        JMenuItem item = new JMenuItem(htmlText);
        item.setIcon(new AvatarIcon(initial, getAvatarColor(folder)));
        item.setIconTextGap(8);
        item.setBorder(new EmptyBorder(4, 8, 4, 16));
        item.addActionListener(e -> {
            if (mainWindow != null) {
                mainWindow.switchFolder(folder);
            }
            EventBusManager.post(new ShowExplorerViewEvent(ShowExplorerViewEvent.ViewType.SESSIONS));
        });
        if (!AppConstants.DEFAULT_FOLDER.equals(folder)) {
            item.addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (SwingUtilities.isRightMouseButton(e)) {
                        menu.setVisible(false);
                        showFolderContextMenu(invoker, folder, e.getXOnScreen(), e.getYOnScreen());
                    }
                }
            });
        }
        return item;
    }

    private void showFolderContextMenu(JComponent invoker, String folder, int x, int y) {
        JPopupMenu popup = new JPopupMenu();
        JMenuItem renameItem = new JMenuItem("重命名");
        renameItem.addActionListener(e -> {
            String newName = JOptionPane.showInputDialog(mainWindow, "请输入新的分类名称：", folder);
            if (newName != null && !newName.trim().isEmpty() && !newName.equals(folder)) {
                AppConfig config = AppConfigManager.loadConfig();
                int idx = config.getFolders().indexOf(folder);
                if (idx >= 0) {
                    config.getFolders().set(idx, newName.trim());
                    AppConfigManager.saveConfig(config);
                    List<SessionConfig> sessions = SessionManager.loadSessions();
                    for (SessionConfig sc : sessions) {
                        if (folder.equals(sc.getFolderName())) {
                            sc.setFolderName(newName.trim());
                        }
                    }
                    SessionManager.saveSessions(sessions);
                    if (mainWindow != null) {
                        mainWindow.switchFolder(newName.trim());
                        mainWindow.refreshData();
                    }
                }
            }
        });
        JMenuItem deleteItem = new JMenuItem("删除");
        deleteItem.addActionListener(e -> {
            int confirm = JOptionPane.showConfirmDialog(mainWindow,
                    "确定要删除分类 [" + folder + "] 吗？(会话将被移至默认分类)", "确认删除", JOptionPane.YES_NO_OPTION);
            if (confirm == JOptionPane.YES_OPTION) {
                AppConfig config = AppConfigManager.loadConfig();
                config.getFolders().remove(folder);
                AppConfigManager.saveConfig(config);
                List<SessionConfig> sessions = SessionManager.loadSessions();
                for (SessionConfig sc : sessions) {
                    if (folder.equals(sc.getFolderName())) {
                        sc.setFolderName(AppConstants.DEFAULT_FOLDER);
                    }
                }
                SessionManager.saveSessions(sessions);
                if (mainWindow != null) {
                    mainWindow.switchFolder(AppConstants.DEFAULT_FOLDER);
                    mainWindow.refreshData();
                }
            }
        });
        popup.add(renameItem);
        popup.add(deleteItem);
        popup.show(invoker, 0, invoker.getHeight());
    }

    private void showMorePopupMenu(JComponent invoker) {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem keyManagerItem = new JMenuItem("🔑 密钥管理");
        keyManagerItem.addActionListener(e -> KeyManagerDialog.showDialog(mainWindow));
        menu.add(keyManagerItem);

        JMenuItem settingsItem = new JMenuItem("⚙ 设置");
        settingsItem.addActionListener(e -> SettingsDialog.showDialog(mainWindow));
        menu.add(settingsItem);

        menu.addSeparator();
        JMenuItem exitItem = new JMenuItem("🚪 退出");
        exitItem.addActionListener(e -> System.exit(0));
        menu.add(exitItem);

        PopupMenuUtils.installToggleListener(menu, invoker);
        menu.show(invoker, 0, invoker.getHeight());
    }
}
