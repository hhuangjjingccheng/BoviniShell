package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.extras.FlatSVGIcon;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.OpenSessionEvent;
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
public class ProjectTabBarPanel extends JPanel {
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
        JLabel lbl1 = new JLabel("默认项目 - 终端 1", SwingConstants.CENTER);
        lbl1.setFont(lbl1.getFont().deriveFont(Font.BOLD));
        mockTab1.add(lbl1, BorderLayout.CENTER);
        add(mockTab1);

        JPanel mockTab2 = new JPanel(new BorderLayout(5, 0));
        mockTab2.setOpaque(false);
        mockTab2.setBorder(new EmptyBorder(4, 8, 4, 12));
        JLabel lbl2 = new JLabel("生产环境", SwingConstants.CENTER);
        lbl2.setForeground(UIManager.getColor("Label.disabledForeground"));
        mockTab2.add(lbl2, BorderLayout.CENTER);
        add(mockTab2);
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        EventBusManager.subscribe(FolderSwitchedEvent.class, e -> SwingUtilities.invokeLater(this::refreshProjectTabs));
        EventBusManager.subscribe(OpenSessionEvent.class, e -> SwingUtilities.invokeLater(this::refreshProjectTabs));
        terminalTabbedPane.addChangeListener(e -> SwingUtilities.invokeLater(this::refreshProjectTabs));
    }

    public void refreshProjectTabs() {
        removeAll();
        projectTabGroup.clearSelection();
        String currentFolder = model.getCurrentFolder();
        List<String> openedFolders = new ArrayList<>(model.getOpenedFolders());

        for (String folder : openedFolders) {
            String title = folder;
            if (folder.equals(AppConstants.DEFAULT_FOLDER)) {
                title = I18nUtils.getString(I18nKeys.INDEX_FOLDER_DEFAULT);
                if (title == null || title.isEmpty() || title.startsWith("!")) {
                    title = "默认";
                }
            }
            if (folder.equals(currentFolder)) {
                int selectedIndex = terminalTabbedPane.getSelectedIndex();
                if (selectedIndex >= 0 && selectedIndex < terminalTabbedPane.getTabCount()) {
                    title = title + " - " + terminalTabbedPane.getTitleAt(selectedIndex);
                }
            }
            boolean isSel = folder.equals(currentFolder);
            JPanel btn = new JPanel(new BorderLayout(5, 0)) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color bgColor = UIManager.getColor("Panel.background");
                    if (bgColor == null) {
                        boolean isDark = ThemeUtils.getEffectiveTheme() != null && ThemeUtils.getEffectiveTheme().toLowerCase().contains("dark");
                        bgColor = isDark ? new Color(0x1E, 0x1F, 0x22) : new Color(0xFF, 0xFF, 0xFF);
                    }
                    g2.setColor(bgColor);
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                    if (isSel) {
                        Color borderColor = UIManager.getColor("Component.borderColor");
                        if (borderColor == null) borderColor = new Color(0x39, 0x3b, 0x40);
                        g2.setColor(borderColor);
                        g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                    }
                    g2.dispose();
                    super.paintComponent(g);
                }
            };
            btn.setOpaque(false);
            btn.setBorder(new EmptyBorder(4, 8, 4, 12));
            btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            JLabel textLabel = new JLabel(title, SwingConstants.CENTER);
            if (isSel) {
                textLabel.setFont(textLabel.getFont().deriveFont(Font.BOLD));
                textLabel.setForeground(UIManager.getColor("Label.foreground"));
            } else {
                Color disabledColor = UIManager.getColor("Label.disabledForeground");
                if (disabledColor == null) disabledColor = Color.GRAY;
                textLabel.setForeground(disabledColor);
            }
            btn.add(textLabel, BorderLayout.CENTER);

            JButton closeBtn = new JButton();
            closeBtn.setIcon(new FlatSVGIcon("icon/close-small.svg", 12, 12));
            closeBtn.putClientProperty("JButton.buttonType", "toolBarButton");
            closeBtn.setFocusable(false);
            closeBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            closeBtn.setPreferredSize(new Dimension(14, 14));
            closeBtn.setMargin(new Insets(0, 0, 0, 0));
            closeBtn.setContentAreaFilled(false);
            closeBtn.setBorderPainted(false);
            closeBtn.setVisible(isSel);
            closeBtn.addActionListener(e -> {
                model.closeFolder(folder);
                if (mainWindow != null && mainWindow.getTerminalAreaController() != null && mainWindow.getTerminalAreaController().getSessionManager() != null) {
                    mainWindow.getTerminalAreaController().getSessionManager().closeFolderTerminals(folder);
                }
                if (folder.equals(currentFolder)) {
                    String nextFolder = AppConstants.DEFAULT_FOLDER;
                    if (!model.getOpenedFolders().isEmpty()) {
                        nextFolder = model.getOpenedFolders().get(model.getOpenedFolders().size() - 1);
                    }
                    if (!model.getOpenedFolders().contains(nextFolder)) {
                        model.openFolder(nextFolder);
                    }
                    EventBusManager.post(new FolderSwitchedEvent(nextFolder));
                } else {
                    refreshProjectTabs();
                }
            });
            btn.add(closeBtn, BorderLayout.EAST);

            btn.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (mainWindow != null) {
                        mainWindow.switchFolder(folder);
                    }
                }
            });

            add(btn);
        }
        revalidate();
        repaint();
    }
}
