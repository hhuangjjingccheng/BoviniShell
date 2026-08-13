package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.ui.FlatNativeMacLibrary;
import com.jgl.bovinishell.config.*;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent;
import com.jgl.bovinishell.core.event.ShowExplorerViewEvent;
import com.jgl.bovinishell.ui.dialog.KeyManagerDialog;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.utils.I18nUtils;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.util.List;

/**
 * 顶栏组件 (TopBarPanel)
 * 包含：应用 Logo、项目/文件夹切换下拉菜单、新建会话按钮、搜索框、更多菜单 ("⋮")
 */
public class TopBarPanel extends JPanel {
    private final MainWindow mainWindow;
    private final JButton projectDropdownBtn;
    private final JButton moreBtn;
    private final JLabel avatarBadge;
    private Component nativeTrafficLightsPlaceholder;
    private Component avatarGapStrut;
    private JPanel fakeTrafficLightsPanel;
    private String currentFolder = AppConstants.DEFAULT_FOLDER;

    public TopBarPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        this.setLayout(new BorderLayout());
        this.setOpaque(false); // 必须设置为 transparent，才能透出后方 RoundedCard 的底色
        this.putClientProperty(FlatClientProperties.COMPONENT_TITLE_BAR_CAPTION, true);
        this.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 8));

        // 左侧：Avatar 徽章 + 项目/分类下拉按钮
        JPanel leftBox = new JPanel();
        leftBox.setLayout(new BoxLayout(leftBox, BoxLayout.X_AXIS));
        leftBox.setOpaque(false);
        
        // 侧边栏宽度 36，但如果在 Mac 上作为沉浸式标题栏，红绿灯区域约占据左侧 72px。
        // 所以我们需要留出足够的空间避免重叠
        String os = System.getProperty("os.name").toLowerCase();
        if (os.contains("mac")) {
            // 模拟 Mac 的红绿灯面板，仅在全屏时显示
            fakeTrafficLightsPanel = createFakeMacTrafficLights();
            fakeTrafficLightsPanel.setVisible(false);
            leftBox.add(fakeTrafficLightsPanel);
            
            // 原生红绿灯的固定占位符（非全屏时显示，让出原生红绿灯的区域）
            nativeTrafficLightsPlaceholder = Box.createHorizontalStrut(76);
            leftBox.add(nativeTrafficLightsPlaceholder);
            
            // 独立的间隙，用于控制项目图标与红绿灯区域的距离 (原来的间隙约16px，扩大4倍为 64px)
            avatarGapStrut = Box.createHorizontalStrut(16);
            leftBox.add(avatarGapStrut);
        } else {
            leftBox.add(Box.createHorizontalStrut(6)); // 非 Mac 系统保持与侧边栏 18px 中线对齐
        }

        // 带颜色的项目 Avatar 徽章（对标截图）
        avatarBadge = new JLabel();
        avatarBadge.setOpaque(false);
        
        String display = AppConstants.DEFAULT_FOLDER.equals(currentFolder) ?
            I18nUtils.getString("index.folder.default") : currentFolder;
        String initial = display.length() >= 2 
            ? display.substring(0, 2).toUpperCase() 
            : (display.length() > 0 ? String.valueOf(display.charAt(0)).toUpperCase() : "?");
        avatarBadge.setIcon(new AvatarIcon(initial, getAvatarColor(currentFolder)));
        leftBox.add(avatarBadge);

        leftBox.add(Box.createHorizontalStrut(6));

        projectDropdownBtn = new JButton("默认 ∨");
        projectDropdownBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        projectDropdownBtn.setFocusable(false);
        projectDropdownBtn.addActionListener(e -> {
            if (com.jgl.bovinishell.utils.PopupMenuUtils.shouldBlockPopupReopen(projectDropdownBtn)) {
                return;
            }
            showProjectPopupMenu(projectDropdownBtn);
        });
        leftBox.add(projectDropdownBtn);

        // 右侧：更多菜单按钮
        JPanel rightBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightBox.setOpaque(false);

        moreBtn = new JButton("⋮");
        moreBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        moreBtn.setToolTipText("更多");
        moreBtn.setFocusable(false);
        moreBtn.addActionListener(e -> {
            if (com.jgl.bovinishell.utils.PopupMenuUtils.shouldBlockPopupReopen(moreBtn)) {
                return;
            }
            showMorePopupMenu(moreBtn);
        });
        rightBox.add(moreBtn);

        add(leftBox, BorderLayout.WEST);
        add(rightBox, BorderLayout.EAST);

        // 订阅文件夹切换事件
        EventBusManager.subscribe(FolderSwitchedEvent.class, event -> {
            SwingUtilities.invokeLater(() -> updateProjectDropdown(event.getFolderName()));
        });
    }

    /**
     * 根据是否全屏动态调整左侧间距与红绿灯显示
     * (在 Mac 全屏下系统会隐藏红绿灯，我们显示假的红绿灯以对齐 IDEA 体验)
     */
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

    private JPanel createFakeMacTrafficLights() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.X_AXIS));
        panel.setOpaque(false);
        panel.setAlignmentY(Component.CENTER_ALIGNMENT);

        // 左边距 12px 以对齐原生红绿灯的位置，右边距 8px
        panel.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 8));

        // Mac 窗口按钮颜色
        Color closeColor = new Color(0xFF5F56);
        Color minColor = new Color(0x505050); // 全屏状态下最小化不可用，呈灰色
        Color maxColor = new Color(0x27C93F);

        panel.add(createMacDot(closeColor, "close", () -> System.exit(0)));
        panel.add(Box.createHorizontalStrut(8));
        panel.add(createMacDot(minColor, "min", null)); // 最小化不可用
        panel.add(Box.createHorizontalStrut(8));
        // 点击绿色按钮退出原生全屏
        panel.add(createMacDot(maxColor, "max", () -> {
            try {
                if (FlatNativeMacLibrary.isLoaded()) {
                    FlatNativeMacLibrary.toggleWindowFullScreen(mainWindow);
                } else {
                    mainWindow.setExtendedState(Frame.NORMAL);
                }
            } catch (Throwable t) {
                mainWindow.setExtendedState(Frame.NORMAL);
            }
        }));

        return panel;
    }

    private JComponent createMacDot(Color color, String type, Runnable onClick) {
        JPanel dot = new JPanel() {
            private boolean hovered = false;

            {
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
                    public void mouseEntered(MouseEvent e) { hovered = true; repaint(); }
                    @Override
                    public void mouseExited(MouseEvent e) { hovered = false; repaint(); }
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
                
                // 背景圆
                g2.setColor(color);
                g2.fill(new Ellipse2D.Float(0, 0, 12, 12));
                
                // 绘制悬浮图标
                if (hovered && onClick != null) {
                    g2.setColor(new Color(0, 0, 0, 150)); // 半透明黑色图标
                    g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    if ("close".equals(type)) {
                        g2.drawLine(3, 3, 9, 9);
                        g2.drawLine(9, 3, 3, 9);
                    } else if ("max".equals(type)) {
                        // 绘制两个相对的三角形代表退出全屏
                        Path2D path = new Path2D.Float();
                        // 左上三角
                        path.moveTo(6.5, 2.5);
                        path.lineTo(2.5, 2.5);
                        path.lineTo(2.5, 6.5);
                        path.closePath();
                        // 右下三角
                        path.moveTo(5.5, 9.5);
                        path.lineTo(9.5, 9.5);
                        path.lineTo(9.5, 5.5);
                        path.closePath();
                        g2.fill(path);
                    }
                }
                g2.dispose();
            }
        };
        return dot;
    }

    public void updateProjectDropdown(String folderName) {
        this.currentFolder = folderName;
        String display = AppConstants.DEFAULT_FOLDER.equals(folderName) ?
            I18nUtils.getString("index.folder.default") : folderName;
        projectDropdownBtn.setText(display + " ∨");
        
        // 同步更新 Avatar 徽章首字母和颜色
        String initial = display.length() >= 2 
            ? display.substring(0, 2).toUpperCase() 
            : (display.length() > 0 ? String.valueOf(display.charAt(0)).toUpperCase() : "?");
        avatarBadge.setIcon(new AvatarIcon(initial, getAvatarColor(folderName)));
    }

    // 项目 Avatar 头字颜色池（对标截图多彩徽章）
    private static final Color[] AVATAR_COLORS = {
        new Color(0x5B, 0x2D, 0xCF), // 紫
        new Color(0x0D, 0x71, 0xBB), // 蓝
        new Color(0xE8, 0x4B, 0x3A), // 红
        new Color(0x1F, 0xAA, 0x55), // 绿
        new Color(0xE6, 0x7E, 0x23), // 橙
        new Color(0xC0, 0x39, 0x8D), // 紫红
        new Color(0x20, 0x83, 0x8D), // 青绿
        new Color(0x8B, 0x44, 0xC1), // 蒸紫
    };

    private Color getAvatarColor(String name) {
        int idx = Math.abs(name.hashCode()) % AVATAR_COLORS.length;
        return AVATAR_COLORS[idx];
    }

    private void showProjectPopupMenu(JComponent invoker) {
        JPopupMenu menu = new JPopupMenu();
        AppConfig config = AppConfigManager.loadConfig();
        List<String> folders = config.getFolders();

        // 分区标题："New Project..."等操作
        JMenuItem newItem = new JMenuItem("新建会话...");
        newItem.setIcon(UIManager.getIcon("Tree.leafIcon")); // 使用一个默认图标，或者找个加号图标
        newItem.addActionListener(e -> EventBusManager.post(new OpenNewSessionDialogEvent()));
        menu.add(newItem);
        
        JMenuItem addFolderItem = new JMenuItem("新建项目分类...");
        addFolderItem.setIcon(UIManager.getIcon("Tree.closedIcon")); // 文件夹图标
        addFolderItem.addActionListener(e -> {
            String name = JOptionPane.showInputDialog(mainWindow, "请输入新分类名称：", "新建分类", JOptionPane.PLAIN_MESSAGE);
            if (name != null && !name.trim().isEmpty()) {
                String cleanName = name.trim();
                if (!config.getFolders().contains(cleanName)) {
                    config.getFolders().add(cleanName);
                    AppConfigManager.saveConfig(config);
                    mainWindow.switchFolder(cleanName);
                    mainWindow.refreshData();
                } else {
                    JOptionPane.showMessageDialog(mainWindow, "分类已存在！", "提示", JOptionPane.WARNING_MESSAGE);
                }
            }
        });
        menu.add(addFolderItem);
        menu.addSeparator();

        // 已打开的项目
        JLabel openedHeader = new JLabel("Open Projects");
        openedHeader.setFont(openedHeader.getFont().deriveFont(Font.BOLD, 10f));
        openedHeader.setForeground(UIManager.getColor("Label.disabledForeground"));
        openedHeader.setBorder(BorderFactory.createEmptyBorder(6, 12, 4, 12));
        menu.add(openedHeader);

        JMenuItem currentItem = buildFolderMenuItem(currentFolder, config, menu, invoker);
        menu.add(currentItem);
        menu.addSeparator();

        // 全部项目
        JLabel allHeader = new JLabel("Recent Projects");
        allHeader.setFont(allHeader.getFont().deriveFont(Font.BOLD, 10f));
        allHeader.setForeground(UIManager.getColor("Label.disabledForeground"));
        allHeader.setBorder(BorderFactory.createEmptyBorder(6, 12, 4, 12));
        menu.add(allHeader);

        for (String folder : folders) {
            if (!folder.equals(currentFolder)) {
                menu.add(buildFolderMenuItem(folder, config, menu, invoker));
            }
        }

        com.jgl.bovinishell.utils.PopupMenuUtils.installToggleListener(menu, invoker);

        menu.show(invoker, 0, invoker.getHeight() + 4);


    }

    /** 构建带彩色 Avatar 徽章的文件夹菜单项 */
    private JMenuItem buildFolderMenuItem(String folder, AppConfig config, JPopupMenu menu, JComponent invoker) {
        String displayName = AppConstants.DEFAULT_FOLDER.equals(folder)
            ? I18nUtils.getString("index.folder.default") : folder;
            
        // 获取首字母或前两个字母
        String initial = displayName.length() >= 2 
            ? displayName.substring(0, 2).toUpperCase() 
            : (displayName.length() > 0 ? String.valueOf(displayName.charAt(0)).toUpperCase() : "?");
            
        boolean isDark = UIManager.getBoolean("laf.dark");
        String pathColor = isDark ? "#7A7A7A" : "#8C8C8C";

        // 使用 HTML 构建双行文本 (Title + Path)
        String htmlText = String.format(
            "<html><div style='padding-left: 4px;'><b>%s</b><br/><font color='%s'>~/Projects/%s</font></div></html>",
            displayName, pathColor, displayName
        );

        JMenuItem item = new JMenuItem(htmlText);
        item.setIcon(new AvatarIcon(initial, getAvatarColor(folder)));
        item.setIconTextGap(8);
        item.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 16));
        
        item.addActionListener(e -> {
            mainWindow.switchFolder(folder);
            EventBusManager.post(new ShowExplorerViewEvent(ShowExplorerViewEvent.ViewType.SESSIONS));
        });
        if (!AppConstants.DEFAULT_FOLDER.equals(folder)) {
            item.addMouseListener(new MouseAdapter() {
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
                    mainWindow.switchFolder(newName.trim());
                    mainWindow.refreshData();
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
                mainWindow.switchFolder(AppConstants.DEFAULT_FOLDER);
                mainWindow.refreshData();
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

        com.jgl.bovinishell.utils.PopupMenuUtils.installToggleListener(menu, invoker);

        menu.show(invoker, 0, invoker.getHeight());
    }
}
