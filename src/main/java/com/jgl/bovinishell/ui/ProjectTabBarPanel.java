package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.core.event.OpenSessionEvent;
import com.jgl.bovinishell.core.event.SessionSwitchedEvent;
import com.jgl.bovinishell.core.event.TerminalTabSwitchedEvent;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.beans.Beans;
import java.util.ArrayList;
import java.util.List;

/**
 * 项目标签栏组件 (ProjectTabBarPanel)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class ProjectTabBarPanel extends JPanel implements ThemeRefreshable {
    private MainWindow mainWindow;
    private TerminalModel model;
    private JTabbedPane terminalTabbedPane;
    private ButtonGroup projectTabGroup;

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public ProjectTabBarPanel() {
        this(null, new TerminalModel(), new JTabbedPane());
    }

    public ProjectTabBarPanel(MainWindow mainWindow, TerminalModel model, JTabbedPane terminalTabbedPane) {
        this.mainWindow = mainWindow;
        this.model = model != null ? model : new TerminalModel();
        this.terminalTabbedPane = terminalTabbedPane != null ? terminalTabbedPane : new JTabbedPane();
        this.projectTabGroup = new ButtonGroup();
        initComponents();
        if (!Beans.isDesignTime()) {
            initEvents();
            refreshProjectTabs();
        } else {
            renderDesignTimeMock();
        }
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        setLayout(new GridLayout(1, 0, 4, 0));
        setOpaque(false);
        setBorder(new EmptyBorder(0, 0, 4, 0));
    }

    /**
     * 设计时示例渲染
     */
    private void renderDesignTimeMock() {
        removeAll();
        JPanel mockTab1 = new JPanel(new BorderLayout(5, 0));
        mockTab1.setOpaque(false);
        mockTab1.setBorder(new EmptyBorder(4, 8, 4, 12));
        JLabel lbl1 = new JLabel("Default - Terminal 1", SwingConstants.CENTER);
        lbl1.setFont(lbl1.getFont().deriveFont(Font.BOLD));
        mockTab1.add(lbl1, BorderLayout.CENTER);
        add(mockTab1);

        JPanel mockTab2 = new JPanel(new BorderLayout(5, 0));
        mockTab2.setOpaque(false);
        mockTab2.setBorder(new EmptyBorder(4, 8, 4, 12));
        JLabel lbl2 = new JLabel("Production", SwingConstants.CENTER);
        lbl2.setForeground(UIManager.getColor("Label.disabledForeground"));
        mockTab2.add(lbl2, BorderLayout.CENTER);
        add(mockTab2);
    }

    @Override
    public void refreshTheme() {
        refreshProjectTabs();
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        EventBusManager.subscribeWeak(this, FolderSwitchedEvent.class, e -> SwingUtilities.invokeLater(this::refreshProjectTabs));
        EventBusManager.subscribeWeak(this, LocalDataSavedEvent.class, e -> SwingUtilities.invokeLater(this::refreshProjectTabs));
        EventBusManager.subscribeWeak(this, OpenSessionEvent.class, e -> SwingUtilities.invokeLater(this::refreshProjectTabs));
        EventBusManager.subscribeWeak(this, TerminalTabSwitchedEvent.class, e -> SwingUtilities.invokeLater(this::refreshProjectTabs));
        EventBusManager.subscribeWeak(this, SessionSwitchedEvent.class, e -> SwingUtilities.invokeLater(this::refreshProjectTabs));
        terminalTabbedPane.addChangeListener(e -> SwingUtilities.invokeLater(this::refreshProjectTabs));
    }

    public void refreshProjectTabs() {
        removeAll();
        projectTabGroup.clearSelection();
        String currentFolder = model.getCurrentFolder();
        List<String> openedFolders = new ArrayList<>(model.getOpenedFolders());

        if (openedFolders.size() <= 1) {
            setVisible(false);
            if (mainWindow != null) {
                mainWindow.updateSidebarTopOffset(false);
            }
            revalidate();
            repaint();
            return;
        }
        setVisible(true);
        if (mainWindow != null) {
            mainWindow.updateSidebarTopOffset(true);
        }

        for (String folder : openedFolders) {
            String title = folder;
            if (folder.equals(currentFolder)) {
                int selectedIndex = terminalTabbedPane.getSelectedIndex();
                if (selectedIndex >= 0 && selectedIndex < terminalTabbedPane.getTabCount()) {
                    String subTitle = terminalTabbedPane.getTitleAt(selectedIndex);
                    if (subTitle != null) {
                        String connectingSuffix = I18nUtils.getString(I18nKeys.INDEX_TAB_CONNECTING);
                        if (connectingSuffix != null && !connectingSuffix.isEmpty() && subTitle.endsWith(connectingSuffix)) {
                            subTitle = subTitle.substring(0, subTitle.length() - connectingSuffix.length()).trim();
                        }
                        subTitle = subTitle.replace("连接中...", "").replace("Connecting...", "").trim();
                        if (!subTitle.isEmpty()) {
                            title = title + " - " + subTitle;
                        }
                    }
                }
            }
            boolean isSel = folder.equals(currentFolder);
            final boolean[] hoverState = new boolean[]{false, false}; // [0]: isTabHovered, [1]: isCloseHovered

            JPanel btn = new JPanel(new BorderLayout(6, 0)) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        ThemeUtils.paintFloatingTab(g2, getWidth(), getHeight(), ThemeUtils.getCardArc(), ThemeUtils.isDark(), isSel, hoverState[0] || hoverState[1]);
                    } finally {
                        g2.dispose();
                    }
                    super.paintComponent(g);
                }
            };
            btn.setOpaque(false);
            btn.setBorder(new EmptyBorder(3, 8, 3, 6));
            btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            JLabel textLabel = new JLabel(title, SwingConstants.CENTER);
            if (isSel) {
                textLabel.setFont(textLabel.getFont().deriveFont(Font.BOLD, 12f));
                textLabel.setForeground(ThemeUtils.isDark() ? Color.WHITE : new Color(0x1E, 0x1F, 0x22));
            } else {
                Color muted = ThemeUtils.isDark() ? new Color(0x9D, 0xA0, 0xA8) : new Color(0x6C, 0x70, 0x7E);
                textLabel.setFont(textLabel.getFont().deriveFont(Font.PLAIN, 12f));
                textLabel.setForeground(muted);
            }
            btn.add(textLabel, BorderLayout.CENTER);

            // 右侧关闭按钮（选中时直接显示 X，未选中时悬停标签显示；仅在鼠标放在 X 上时才呈现深色圆角阴影）
            JLabel closeLabel = new JLabel(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_BADGE)) {
                @Override
                protected void paintComponent(Graphics g) {
                    if (!isSel && !hoverState[0] && !hoverState[1]) {
                        return; // 非选中且鼠标未悬停在标签上时不显示 X
                    }
                    if (hoverState[1]) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        Color hoverBg = ThemeUtils.isDark()
                                ? (isSel ? new Color(0x4E, 0x68, 0x9B, 200) : new Color(255, 255, 255, 36))
                                : (isSel ? new Color(0xB5, 0xCB, 0xF5) : new Color(0, 0, 0, 24));
                        g2.setColor(hoverBg);
                        int size = Math.min(getWidth(), getHeight());
                        int x = (getWidth() - size) / 2;
                        int y = (getHeight() - size) / 2;
                        g2.fillRoundRect(x, y, size, size, 4, 4);
                        g2.dispose();
                    }
                    super.paintComponent(g);
                }
            };
            closeLabel.setOpaque(false);
            closeLabel.setPreferredSize(new Dimension(16, 16));
            closeLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            closeLabel.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hoverState[1] = true;
                    hoverState[0] = true;
                    btn.repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hoverState[1] = false;
                    Point p = SwingUtilities.convertPoint(closeLabel, e.getPoint(), btn);
                    hoverState[0] = btn.contains(p);
                    btn.repaint();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        closeProjectTab(folder, currentFolder);
                    }
                }
            });
            btn.add(closeLabel, BorderLayout.EAST);

            MouseAdapter tabMouseAdapter = new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hoverState[0] = true;
                    btn.repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    Point p = e.getPoint();
                    Component src = (Component) e.getSource();
                    if (src != btn) {
                        p = SwingUtilities.convertPoint(src, p, btn);
                    }
                    if (!btn.contains(p)) {
                        hoverState[0] = false;
                    }
                    btn.repaint();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        if (mainWindow != null) {
                            mainWindow.switchFolder(folder);
                        }
                    } else if (SwingUtilities.isMiddleMouseButton(e)) {
                        closeProjectTab(folder, currentFolder);
                    }
                }
            };
            btn.addMouseListener(tabMouseAdapter);
            textLabel.addMouseListener(tabMouseAdapter);

            add(btn);
        }
        revalidate();
        repaint();
    }

    private void closeProjectTab(String folder, String currentFolder) {
        model.closeFolder(folder);
        if (mainWindow != null && mainWindow.getTerminalAreaController() != null) {
            if (mainWindow.getTerminalAreaController().getSessionManager() != null) {
                mainWindow.getTerminalAreaController().getSessionManager().closeFolderTerminals(folder);
            }
            mainWindow.getTerminalAreaController().syncBroadcastTargetState();
        }
        if (folder.equals(currentFolder)) {
            String nextFolder = AppConstants.DEFAULT_FOLDER;
            if (!model.getOpenedFolders().isEmpty()) {
                nextFolder = model.getOpenedFolders().get(model.getOpenedFolders().size() - 1);
            }
            if (!model.getOpenedFolders().contains(nextFolder)) {
                model.openFolder(nextFolder);
            }
            if (mainWindow != null) {
                mainWindow.switchFolder(nextFolder);
            } else {
                EventBusManager.post(new FolderSwitchedEvent(nextFolder));
            }
        } else {
            refreshProjectTabs();
        }
    }
}
