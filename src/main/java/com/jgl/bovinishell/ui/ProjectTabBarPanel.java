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
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.beans.Beans;
import java.util.ArrayList;
import java.util.List;

/**
 * 项目标签栏组件 (ProjectTabBarPanel)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class ProjectTabBarPanel extends JPanel implements ThemeRefreshable {
    static final int TAB_BAR_TOTAL_HEIGHT = 28;
    private static final int TAB_CLOSE_SLOT_SIZE = 16;
    private static final float TAB_CORNER_ARC = 8f;
    private static final float CLOSE_IDLE_ALPHA = 0.62f;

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
        setPreferredSize(new Dimension(0, TAB_BAR_TOTAL_HEIGHT));
        setMinimumSize(new Dimension(0, TAB_BAR_TOTAL_HEIGHT));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, TAB_BAR_TOTAL_HEIGHT));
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
            Color projectAccent = TopBarPanel.resolveAvatarColor(folder);

            JPanel btn = new JPanel(new BorderLayout(4, 0)) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        paintProjectTab(g2, getWidth(), getHeight(), ThemeUtils.isDark(), isSel, hoverState[0] || hoverState[1]);
                    } finally {
                        g2.dispose();
                    }
                    super.paintComponent(g);
                }
            };
            btn.setOpaque(false);
            btn.setBorder(new EmptyBorder(0, 6, 0, 6));
            btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            // 左侧与关闭按钮严格等宽的透明占位，确保标题在胶囊内绝对视觉居中且悬停显隐 X 时文字零抖动
            Component leftSymmetrySpacer = Box.createHorizontalStrut(TAB_CLOSE_SLOT_SIZE);
            btn.add(leftSymmetrySpacer, BorderLayout.WEST);

            JLabel textLabel = new JLabel(title, SwingConstants.CENTER);
            if (isSel) {
                textLabel.setIcon(new ProjectDotIcon(projectAccent));
                textLabel.setIconTextGap(6);
                textLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
                textLabel.setForeground(ThemeUtils.isDark() ? Color.WHITE : new Color(0x1E, 0x1F, 0x22));
            } else {
                Color muted = ThemeUtils.isDark() ? new Color(0x9D, 0xA0, 0xA8) : new Color(0x6C, 0x70, 0x7E);
                textLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
                textLabel.setForeground(muted);
            }
            btn.add(textLabel, BorderLayout.CENTER);

            // 右侧关闭按钮（选中时柔和常显，未选中时悬停标签显示；仅悬停在 X 上时全亮并呈现细腻圆角底色）
            JLabel closeLabel = new JLabel(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_BADGE)) {
                @Override
                protected void paintComponent(Graphics g) {
                    if (!isSel && !hoverState[0] && !hoverState[1]) {
                        return; // 非选中且鼠标未悬停在标签上时不显示 X
                    }
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        if (hoverState[1]) {
                            Color hoverBg = ThemeUtils.isDark()
                                    ? new Color(255, 255, 255, 32)
                                    : new Color(0, 0, 0, 18);
                            g2.setColor(hoverBg);
                            int size = Math.min(getWidth(), getHeight());
                            int x = (getWidth() - size) / 2;
                            int y = (getHeight() - size) / 2;
                            g2.fillRoundRect(x, y, size, size, 5, 5);
                        } else {
                            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, CLOSE_IDLE_ALPHA));
                        }
                        super.paintComponent(g2);
                    } finally {
                        g2.dispose();
                    }
                }
            };
            closeLabel.setOpaque(false);
            closeLabel.setPreferredSize(new Dimension(TAB_CLOSE_SLOT_SIZE, TAB_CLOSE_SLOT_SIZE));
            closeLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            Runnable syncLabelForeground = () -> {
                if (!isSel) {
                    boolean hovered = hoverState[0] || hoverState[1];
                    Color fg = ThemeUtils.isDark()
                            ? (hovered ? new Color(0xD5, 0xD8, 0xDF) : new Color(0x9D, 0xA0, 0xA8))
                            : (hovered ? new Color(0x3C, 0x3F, 0x48) : new Color(0x6C, 0x70, 0x7E));
                    textLabel.setForeground(fg);
                }
            };

            closeLabel.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hoverState[1] = true;
                    hoverState[0] = true;
                    syncLabelForeground.run();
                    btn.repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hoverState[1] = false;
                    Point p = SwingUtilities.convertPoint(closeLabel, e.getPoint(), btn);
                    hoverState[0] = btn.contains(p);
                    syncLabelForeground.run();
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
                    syncLabelForeground.run();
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
                    syncLabelForeground.run();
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

    /**
     * 绘制项目标签悬浮胶囊：
     * <ul>
     *   <li>激活态采用与下方悬浮工作区卡片统一的实体圆角岛屿材质（深色 #1E1E1E / 浅色 #FFFFFF）+ 柔和微阴影 +
     *       克制的 1px 玻璃高光描边，彻底消除突兀的整圈高饱和亮蓝硬边框；</li>
     *   <li>未选中悬停态呈现轻薄半透明微亮胶囊，视觉层级清晰可辨。</li>
     * </ul>
     */
    static void paintProjectTab(Graphics2D g2, int w, int h, boolean isDark, boolean isSelected, boolean isHovered) {
        if (w <= 1 || h <= 1) {
            return;
        }
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

        if (isSelected) {
            // 1. 柔和底层环境阴影，使激活项目标签呈现与主工作区卡片一致的微浮质感
            g2.setColor(isDark ? new Color(0, 0, 0, 52) : new Color(0, 0, 0, 18));
            g2.fill(new RoundRectangle2D.Float(0f, 1f, w, Math.max(1f, h - 1f), TAB_CORNER_ARC, TAB_CORNER_ARC));

            // 2. 实体悬浮岛屿表面（深色 #1E1E1E / 悬停微提亮 #25272B；浅色 #FFFFFF）
            Color surfaceColor = isDark
                    ? (isHovered ? new Color(0x25, 0x27, 0x2B) : new Color(0x1E, 0x1E, 0x1E))
                    : Color.WHITE;
            g2.setColor(surfaceColor);
            g2.fill(new RoundRectangle2D.Float(0f, 0f, w, Math.max(1f, h - 1f), TAB_CORNER_ARC, TAB_CORNER_ARC));

            // 3. 极细腻的 1px 物理玻璃高光内描边（半像素对齐，HiDPI 下无毛刺）
            Color rimColor = isDark
                    ? (isHovered ? new Color(255, 255, 255, 34) : new Color(255, 255, 255, 24))
                    : (isHovered ? new Color(0, 0, 0, 26) : new Color(0, 0, 0, 18));
            g2.setColor(rimColor);
            g2.setStroke(new BasicStroke(1f));
            g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, Math.max(1f, w - 1f), Math.max(1f, h - 2f), TAB_CORNER_ARC, TAB_CORNER_ARC));
        } else if (isHovered) {
            Color hoverFill = isDark ? new Color(255, 255, 255, 16) : new Color(0, 0, 0, 11);
            g2.setColor(hoverFill);
            g2.fill(new RoundRectangle2D.Float(0f, 0f, w, Math.max(1f, h - 1f), TAB_CORNER_ARC, TAB_CORNER_ARC));
        }
    }

    /**
     * 激活项目标签左侧专属品牌色微光圆点（6px 实心核心 + 1px 柔和光晕），与顶栏项目头像配色严格呼应。
     */
    private static final class ProjectDotIcon implements Icon {
        private static final int ICON_SIZE = 8;
        private static final float CORE_DIAMETER = 6f;
        private final Color color;

        private ProjectDotIcon(Color color) {
            this.color = color != null ? color : new Color(0x35, 0x74, 0xF0);
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 64));
                g2.fill(new Ellipse2D.Float(x, y, ICON_SIZE, ICON_SIZE));

                float offset = (ICON_SIZE - CORE_DIAMETER) / 2f;
                g2.setColor(color);
                g2.fill(new Ellipse2D.Float(x + offset, y + offset, CORE_DIAMETER, CORE_DIAMETER));
            } finally {
                g2.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return ICON_SIZE;
        }

        @Override
        public int getIconHeight() {
            return ICON_SIZE;
        }
    }
}
