package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JViewport;
import javax.swing.ScrollPaneConstants;
import javax.swing.ScrollPaneLayout;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumnModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * BoviniShell MCP 服务使用说明与 AI 提问模板对话框 (McpUsageGuideDialog)。
 * <p>
 * 提供 AGENTS.md / CLAUDE.md 全局操作规范、万能结构化任务单模板、8 大高频实战场景模板（均支持一键复制）
 * 以及 BoviniShell 已注册 24 项 MCP Tools / 5 类 Resources / 4 套 Resource Templates / 2 个 Prompts 能力速查表。
 */
public class McpUsageGuideDialog extends JDialog {

    private static final int DIALOG_WIDTH = 800;
    private static final int DIALOG_HEIGHT = 640;
    private static final int MIN_WIDTH = 640;
    private static final int MIN_HEIGHT = 480;

    /**
     * 模板卡片数据模型。
     *
     * @param title       模板标题
     * @param description 适用说明（可为空）
     * @param template    可直接复制粘贴到 Codex 的模板正文
     */
    public record PromptTemplateItem(String title, String description, String template) {
    }

    /**
     * MCP 能力速查表行数据模型。
     *
     * @param category 能力类别
     * @param name     注册名称或 URI
     * @param purpose  核心用途描述
     */
    public record CapabilityRow(String category, String name, String purpose) {
    }

    private JTabbedPane tabbedPane;
    private final List<GuideTabChip> tabChips = new ArrayList<>();
    private JTable capabilitiesTable;
    private JScrollPane capabilitiesScrollPane;
    private JButton copyAllBtn;
    private JButton closeBtn;

    public McpUsageGuideDialog() {
        this(null);
    }

    public McpUsageGuideDialog(Window owner) {
        super(WindowUtils.resolveDialogOwner(owner),
                I18nUtils.getString(I18nKeys.MCP_GUIDE_DIALOG_TITLE),
                ModalityType.APPLICATION_MODAL);
        initComponents();
    }

    private void initComponents() {
        boolean english = I18nUtils.isEnglish();

        setSize(DIALOG_WIDTH, DIALOG_HEIGHT);
        setMinimumSize(new Dimension(MIN_WIDTH, MIN_HEIGHT));
        setResizable(true);
        setLocationRelativeTo(getOwner());
        WindowUtils.installEscapeCloseOperation(this);

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setLayout(new BorderLayout());
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        JPanel rootPanel = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.DIALOG);
                if (renderer.hasWallpaper()) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        renderer.paintWallpaper(g2, getWidth(), getHeight(), 0, ThemeUtils.isDark());
                    } finally {
                        g2.dispose();
                    }
                } else {
                    super.paintComponent(g);
                }
            }
        };
        rootPanel.setOpaque(true);
        rootPanel.setBackground(cardBg);

        // 主体内容区（左右与底部留白为 0，使分隔线与右侧滚动条直抵弹窗边缘，参考 SettingsDialog 布局）
        JPanel contentPanel = new JPanel(new BorderLayout(0, 10));
        contentPanel.setOpaque(false);
        contentPanel.setBorder(new EmptyBorder(12, 0, 0, 0));

        // 1. 顶部简短副标题说明（窗口标题栏已展示主标题，不再重复渲染主标题）
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setOpaque(false);
        headerPanel.setBorder(new EmptyBorder(0, 22, 0, 22));

        JLabel subLbl = new JLabel(I18nUtils.getString(I18nKeys.MCP_GUIDE_DIALOG_SUBTITLE));
        subLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        subLbl.setForeground(UIManager.getColor("Label.disabledForeground"));
        headerPanel.add(subLbl, BorderLayout.WEST);
        contentPanel.add(headerPanel, BorderLayout.NORTH);

        // 2. 中部多标签内容区（使用与主界面一致的 IDEA New UI 悬浮圆角胶囊标签，左侧严格对齐 22px 网格）
        tabbedPane = new JTabbedPane();
        tabbedPane.setOpaque(false);
        tabbedPane.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        tabbedPane.putClientProperty(FlatClientProperties.TABBED_PANE_TAB_HEIGHT, 38);
        tabbedPane.putClientProperty(FlatClientProperties.TABBED_PANE_TAB_INSETS, new Insets(0, 0, 8, 8));
        tabbedPane.putClientProperty(FlatClientProperties.TABBED_PANE_TAB_AREA_INSETS, new Insets(2, 22, 0, 22));

        addStyledGuideTab(I18nUtils.getString(I18nKeys.MCP_GUIDE_TAB_QUICKSTART), buildQuickStartTab(english));
        addStyledGuideTab(I18nUtils.getString(I18nKeys.MCP_GUIDE_TAB_SCENARIOS), buildScenariosTab(english));
        addStyledGuideTab(I18nUtils.getString(I18nKeys.MCP_GUIDE_TAB_CAPABILITIES), buildCapabilitiesTab(english));
        tabbedPane.addChangeListener(e -> refreshGuideTabChips());
        refreshGuideTabChips();

        contentPanel.add(tabbedPane, BorderLayout.CENTER);
        rootPanel.add(contentPanel, BorderLayout.CENTER);

        // 3. 底部操作栏（严格对齐 SettingsDialog 全宽顶部分割线与按钮样式规范）
        JPanel bottomBar = new JPanel(new BorderLayout());
        bottomBar.setOpaque(false);
        bottomBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(10, 16, 10, 16)
        ));

        copyAllBtn = createDialogActionButton(I18nUtils.getString(I18nKeys.MCP_GUIDE_BTN_COPY_ALL), false);
        copyAllBtn.addActionListener(e -> copyToClipboard(buildFullGuideMarkdown(english)));

        JPanel leftActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        leftActions.setOpaque(false);
        leftActions.add(copyAllBtn);
        bottomBar.add(leftActions, BorderLayout.WEST);

        closeBtn = createDialogActionButton(I18nUtils.getString(I18nKeys.COMMON_CLOSE), true);
        closeBtn.addActionListener(e -> dispose());

        JPanel rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        rightActions.setOpaque(false);
        rightActions.add(closeBtn);
        bottomBar.add(rightActions, BorderLayout.EAST);

        rootPanel.add(bottomBar, BorderLayout.SOUTH);
        getContentPane().add(rootPanel, BorderLayout.CENTER);
    }

    private void addStyledGuideTab(String title, JComponent content) {
        int index = tabbedPane.getTabCount();
        tabbedPane.addTab(title, content);
        GuideTabChip chip = new GuideTabChip(index, title);
        tabChips.add(chip);
        tabbedPane.setTabComponentAt(index, chip);
    }

    private void refreshGuideTabChips() {
        int selected = tabbedPane.getSelectedIndex();
        for (int i = 0; i < tabChips.size(); i++) {
            tabChips.get(i).setSelectedState(i == selected);
        }
    }

    /**
     * 构建与 {@link SettingsDialog} 底部操作栏完全一致的圆角按钮样式（非高亮蓝底，采用 1px 边框 + arc 8）。
     * 注意：不设置 {@code JButton.buttonType = "default"}，防止 FlatMacDarkLaf 或全局拦截器将其渲染为高饱和蓝色默认按钮。
     */
    private static JButton createDialogActionButton(String text, boolean isPrimary) {
        JButton btn = new JButton(text);
        btn.setFont(FontUtils.getUIFont(isPrimary ? Font.BOLD : Font.PLAIN, 12.5f));
        btn.putClientProperty(FlatClientProperties.STYLE, "borderWidth: 1; default.borderWidth: 1; arc: 8; margin: 2,14,2,14;");
        btn.setOpaque(false);
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    /**
     * 对齐主界面 IDEA New UI 规范的圆角胶囊选项卡组件：
     * 选中态呈现蓝色微亮胶囊与聚焦描边、粗体高对比文字；未选中态呈现低干扰灰字并在鼠标悬停时呈现半透明悬浮胶囊。
     */
    private final class GuideTabChip extends JPanel {
        private final int tabIndex;
        private final JLabel label;
        private boolean selected;
        private boolean hovered;

        GuideTabChip(int tabIndex, String title) {
            super(new BorderLayout());
            this.tabIndex = tabIndex;
            setOpaque(false);
            setBorder(new EmptyBorder(5, 14, 5, 14));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            this.label = new JLabel(title, SwingConstants.CENTER);
            add(label, BorderLayout.CENTER);

            MouseAdapter mouseHandler = new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hovered = true;
                    updateTextStyle();
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hovered = false;
                    updateTextStyle();
                    repaint();
                }

                @Override
                public void mousePressed(MouseEvent e) {
                    if (tabbedPane.getSelectedIndex() != GuideTabChip.this.tabIndex) {
                        tabbedPane.setSelectedIndex(GuideTabChip.this.tabIndex);
                    }
                }
            };
            addMouseListener(mouseHandler);
            label.addMouseListener(mouseHandler);
            updateTextStyle();
        }

        void setSelectedState(boolean selected) {
            this.selected = selected;
            updateTextStyle();
            repaint();
        }

        private void updateTextStyle() {
            boolean dark = ThemeUtils.isDark();
            label.setFont(FontUtils.getUIFont(selected ? Font.BOLD : Font.PLAIN, 12.5f));
            if (selected) {
                label.setForeground(dark ? Color.WHITE : new Color(0x1E, 0x1F, 0x22));
            } else if (hovered) {
                label.setForeground(UIManager.getColor("Label.foreground"));
            } else {
                label.setForeground(dark ? new Color(0x9D, 0xA0, 0xA8) : new Color(0x6C, 0x70, 0x7E));
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                ThemeUtils.paintFloatingTab(g2, getWidth(), getHeight(),
                        ThemeUtils.getComponentArc(), ThemeUtils.isDark(), selected, hovered);
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }

    private JComponent buildQuickStartTab(boolean english) {
        ScrollableContentPanel content = createVerticalContentPanel();

        // 顶部提示卡片（4 个核心提效原则）
        content.add(buildTipBanner(buildOptimizationTips(english)));
        content.add(Box.createVerticalStrut(12));

        // 卡片 1: AGENTS.md / CLAUDE.md 全局操作规范
        content.add(buildTemplateCard(new PromptTemplateItem(
                english ? "1. Codex / Claude Code AGENTS.md Global Rules (Configure Once)"
                        : "一、全局下沉规范到 AGENTS.md / CLAUDE.md（一次配置，永久省字）",
                english ? "Place in ~/.codex/AGENTS.md, CLAUDE.md, or your workspace root so AI clients always use native BoviniShell MCP tools safely."
                        : "添加到项目根目录或全局 ~/.codex/AGENTS.md / CLAUDE.md，之后提问无需每次重复写约束条件。",
                buildAgentsMdRule(english)
        )));
        content.add(Box.createVerticalStrut(12));

        // 卡片 2: 万能标准提问模板
        content.add(buildTemplateCard(new PromptTemplateItem(
                english ? "2. Universal Structured Prompt Template"
                        : "二、万能标准提问模板（日常直接套用）",
                english ? "Specify session target, execution mode, safety boundary, and verification criteria in a single turn."
                        : "单次提问一次性明确会话目标、执行模式、约束边界与验收标准，减少往返并聚合为单条审计记录。",
                buildUniversalTemplate(english)
        )));
        content.add(Box.createVerticalGlue());

        return wrapInScrollPane(content);
    }

    private JComponent buildScenariosTab(boolean english) {
        ScrollableContentPanel content = createVerticalContentPanel();
        List<PromptTemplateItem> items = getScenarioTemplates(english);
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                content.add(Box.createVerticalStrut(12));
            }
            content.add(buildTemplateCard(items.get(i)));
        }
        content.add(Box.createVerticalGlue());
        return wrapInScrollPane(content);
    }

    private JComponent buildCapabilitiesTab(boolean english) {
        JPanel wrapper = new JPanel(new BorderLayout(0, 12));
        wrapper.setOpaque(false);
        wrapper.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(12, 22, 12, 22)
        ));

        List<CapabilityRow> rows = getCapabilityRows(english);
        String[] columns = new String[]{
                I18nUtils.getString(I18nKeys.MCP_GUIDE_TABLE_CATEGORY),
                I18nUtils.getString(I18nKeys.MCP_GUIDE_TABLE_NAME),
                I18nUtils.getString(I18nKeys.MCP_GUIDE_TABLE_PURPOSE)
        };
        DefaultTableModel model = new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        for (CapabilityRow row : rows) {
            model.addRow(new Object[]{row.category(), row.name(), row.purpose()});
        }

        JTable table = new JTable(model) {
            @Override
            public Color getGridColor() {
                return ThemeUtils.getTableHeaderSeparatorColor();
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int[] selRows = getSelectedRows();
                    int w = getWidth() - 4;
                    if (w > 0 && selRows != null) {
                        g2.setColor(ThemeUtils.getSelectionBackground());
                        for (int r : selRows) {
                            if (r >= 0 && r < getRowCount()) {
                                Rectangle sr = getCellRect(r, 0, true);
                                g2.fillRoundRect(2, sr.y + 1, w, Math.max(1, sr.height - 3), 6, 6);
                            }
                        }
                    }
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        table.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        table.setRowHeight(36);
        table.setOpaque(false);
        table.setShowGrid(true);
        table.setShowHorizontalLines(true);
        table.setShowVerticalLines(true);
        table.setIntercellSpacing(new Dimension(1, 1));
        table.setGridColor(ThemeUtils.getTableHeaderSeparatorColor());
        table.setSelectionBackground(ThemeUtils.getSelectionBackground());
        table.setSelectionForeground(ThemeUtils.getSelectionForeground());
        table.putClientProperty(FlatClientProperties.STYLE, "showTrailingVerticalLine: false;");
        table.setFocusable(false);
        table.setRowSelectionAllowed(true);

        JTableHeader tableHeader = table.getTableHeader();
        int headerHeight = Math.max(28, tableHeader.getPreferredSize().height);
        tableHeader.setOpaque(false);
        tableHeader.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        tableHeader.setReorderingAllowed(false);
        tableHeader.setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int col) {
                JLabel label = (JLabel) super.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, col);
                boolean hasWallpaper = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                label.setHorizontalAlignment(SwingConstants.CENTER);
                label.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
                Color fg = UIManager.getColor("TableHeader.foreground");
                label.setForeground(fg != null ? fg : UIManager.getColor("Label.foreground"));
                Color bg = UIManager.getColor("TableHeader.background");
                if (!hasWallpaper && bg != null) {
                    label.setOpaque(true);
                    label.setBackground(bg);
                } else {
                    label.setOpaque(false);
                }
                boolean isLast = col >= t.getColumnCount() - 1;
                Color sepColor = ThemeUtils.getTableHeaderSeparatorColor();
                label.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, isLast ? 0 : 1, sepColor),
                        new EmptyBorder(4, 8, 4, 8)
                ));
                label.setPreferredSize(new Dimension(label.getPreferredSize().width, headerHeight));
                return label;
            }
        });

        TableColumnModel colModel = table.getColumnModel();
        colModel.getColumn(0).setPreferredWidth(96);
        colModel.getColumn(0).setMaxWidth(124);
        colModel.getColumn(1).setPreferredWidth(252);
        colModel.getColumn(2).setPreferredWidth(388);

        WrappingCellRenderer wrapRenderer = new WrappingCellRenderer();
        colModel.getColumn(0).setCellRenderer(wrapRenderer);
        colModel.getColumn(1).setCellRenderer(wrapRenderer);
        colModel.getColumn(2).setCellRenderer(wrapRenderer);
        adjustTableRowHeights(table);
        table.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                adjustTableRowHeights(table);
            }
        });
        this.capabilitiesTable = table;

        JScrollPane tableScroll = new JScrollPane(table) {
            @Override
            public void setColumnHeaderView(Component view) {
                super.setColumnHeaderView(view);
                if (getColumnHeader() != null) {
                    getColumnHeader().setOpaque(false);
                }
            }

            @Override
            protected void paintComponent(Graphics g) {
                if (AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper()) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        int arc = ThemeUtils.getCardArc();
                        g2.setColor(ThemeUtils.isDark() ? new Color(18, 20, 24, 140) : new Color(255, 255, 255, 140));
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
                    } finally {
                        g2.dispose();
                    }
                }
                super.paintComponent(g);
            }

            @Override
            protected void paintChildren(Graphics g) {
                int w = getWidth();
                int h = getHeight();
                if (w > 2 && h > 2) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        int innerArc = Math.max(0, ThemeUtils.getCardArc() - 2);
                        g2.clip(new RoundRectangle2D.Float(1, 1, w - 2, h - 2, innerArc, innerArc));
                        super.paintChildren(g2);
                    } finally {
                        g2.dispose();
                    }
                } else {
                    super.paintChildren(g);
                }
            }
        };
        tableScroll.setOpaque(false);
        tableScroll.getViewport().setOpaque(false);
        tableScroll.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        tableScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        tableScroll.setColumnHeaderView(tableHeader);
        if (tableScroll.getColumnHeader() != null) {
            tableScroll.getColumnHeader().setOpaque(false);
        }
        ScrollBarUtils.applyIdeaScrollBar(tableScroll);
        tableScroll.setBorder(ThemeUtils.createDynamicRoundedBorder(
                1,
                ThemeUtils.getCardArc(),
                () -> AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper()
                        ? ThemeUtils.getGlassBorderColor()
                        : ThemeUtils.getInputBorderColor()
        ));
        JPanel tableHeaderCorner = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    if (!AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper()) {
                        Color headerBg = UIManager.getColor("TableHeader.background");
                        if (headerBg != null) {
                            g2.setColor(headerBg);
                            g2.fillRect(0, 0, getWidth(), getHeight());
                        }
                    }
                    g2.setColor(ThemeUtils.getTableHeaderSeparatorColor());
                    // 使用 fillRect 与 MatteBorder 像素严格对齐，杜绝 Retina 2x 屏上 1px 折线错位
                    g2.fillRect(0, getHeight() - 1, getWidth(), 1);
                } finally {
                    g2.dispose();
                }
            }
        };
        tableHeaderCorner.setOpaque(false);
        tableScroll.setCorner(JScrollPane.UPPER_RIGHT_CORNER, tableHeaderCorner);
        this.capabilitiesScrollPane = tableScroll;
        wrapper.add(tableScroll, BorderLayout.CENTER);

        wrapper.add(buildTipBanner(buildTokenAndAuditTip(english)), BorderLayout.SOUTH);
        return wrapper;
    }

    private static void adjustTableRowHeights(JTable table) {
        int[] defaultWidths = {96, 252, 388};
        boolean laidOut = table.getWidth() > 0;
        for (int row = 0; row < table.getRowCount(); row++) {
            int maxHeight = 32;
            for (int col = 0; col < table.getColumnCount(); col++) {
                Component comp = table.prepareRenderer(table.getCellRenderer(row, col), row, col);
                int liveWidth = laidOut ? table.getColumnModel().getColumn(col).getWidth() : 0;
                int w = liveWidth > 20 ? liveWidth : (col < defaultWidths.length ? defaultWidths[col] : 220);
                comp.setSize(w, Integer.MAX_VALUE);
                maxHeight = Math.max(maxHeight, comp.getPreferredSize().height + 6);
            }
            int targetHeight = Math.clamp(maxHeight, 32, 128);
            if (table.getRowHeight(row) != targetHeight) {
                table.setRowHeight(row, targetHeight);
            }
        }
    }

    private static final class WrappingCellRenderer extends JTextArea implements TableCellRenderer {
        WrappingCellRenderer() {
            setLineWrap(true);
            setWrapStyleWord(true);
            setOpaque(false);
            setBorder(new EmptyBorder(7, 10, 7, 10));
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            String text = value != null ? value.toString() : "";
            setText(text);
            setToolTipText(text);
            setBorder(new EmptyBorder(7, 10, 7, 10));
            setFont(column == 1
                    ? FontUtils.getTerminalFont(Font.PLAIN, 11.5f)
                    : FontUtils.getUIFont(column == 0 ? Font.BOLD : Font.PLAIN, 12f));
            setForeground(isSelected ? ThemeUtils.getSelectionForeground() : UIManager.getColor("Label.foreground"));
            int colW = table.getColumnModel().getColumn(column).getWidth();
            if (colW > 0) {
                setSize(colW, Integer.MAX_VALUE);
            }
            return this;
        }
    }

    private JPanel buildTemplateCard(PromptTemplateItem item) {
        JPanel card = createRoundedSectionCard();
        card.setLayout(new BorderLayout(0, 8));
        card.setBorder(new EmptyBorder(12, 14, 12, 14));

        // 头部：标题 + 描述 + 右侧一键复制按钮
        JPanel topRow = new JPanel(new BorderLayout(8, 0));
        topRow.setOpaque(false);

        JPanel titleBox = new JPanel();
        titleBox.setLayout(new BoxLayout(titleBox, BoxLayout.Y_AXIS));
        titleBox.setOpaque(false);

        JLabel titleLbl = new JLabel(item.title());
        titleLbl.setFont(FontUtils.getUIFont(Font.BOLD, 13f));
        titleLbl.setForeground(UIManager.getColor("Label.foreground"));
        titleLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        titleBox.add(titleLbl);

        if (item.description() != null && !item.description().isBlank()) {
            JTextArea descArea = createReadOnlyProseArea(item.description(), 11.5f,
                    UIManager.getColor("Label.disabledForeground"));
            descArea.setAlignmentX(Component.LEFT_ALIGNMENT);
            titleBox.add(Box.createVerticalStrut(3));
            titleBox.add(descArea);
        }
        topRow.add(titleBox, BorderLayout.CENTER);

        JButton copyBtn = new JButton(I18nUtils.getString(I18nKeys.MCP_GUIDE_BTN_COPY));
        copyBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        copyBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 4; margin: 2,8,2,8;");
        copyBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        copyBtn.setForeground(ThemeUtils.getInfoColor());
        copyBtn.setFocusable(false);
        copyBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        copyBtn.addActionListener(e -> copyToClipboard(item.template()));

        JPanel btnHolder = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        btnHolder.setOpaque(false);
        btnHolder.add(copyBtn);
        topRow.add(btnHolder, BorderLayout.EAST);

        card.add(topRow, BorderLayout.NORTH);

        // 代码/模板内容区
        JTextArea codeArea = new JTextArea(item.template());
        codeArea.setEditable(false);
        codeArea.setLineWrap(true);
        codeArea.setWrapStyleWord(true);
        codeArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        codeArea.setForeground(UIManager.getColor("TextArea.foreground"));
        Color codeBg = ThemeUtils.isDark() ? new Color(0x1E, 0x20, 0x24) : new Color(0xF3, 0xF5, 0xF8);
        codeArea.setBackground(codeBg);
        codeArea.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getGlassBorderColor(), 1, true),
                new EmptyBorder(10, 12, 10, 12)
        ));
        card.add(codeArea, BorderLayout.CENTER);

        return card;
    }

    private JPanel buildTipBanner(String tipText) {
        JPanel banner = createRoundedSectionCard();
        banner.setLayout(new BorderLayout());
        banner.setBorder(new EmptyBorder(10, 14, 10, 14));

        Color tipFg = ThemeUtils.isDark() ? new Color(0xC5, 0xD2, 0xE8) : new Color(0x36, 0x45, 0x5A);
        JTextArea area = createReadOnlyProseArea(tipText, 12f, tipFg);
        banner.add(area, BorderLayout.CENTER);
        return banner;
    }

    private static JTextArea createReadOnlyProseArea(String text, float fontSize, Color fg) {
        JTextArea area = new JTextArea(text);
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(FontUtils.getUIFont(Font.PLAIN, fontSize));
        area.setForeground(fg);
        area.setMargin(new Insets(0, 0, 0, 0));
        area.setBorder(BorderFactory.createEmptyBorder());
        return area;
    }

    private static JPanel createRoundedSectionCard() {
        JPanel card = new JPanel() {
            @Override
            public Dimension getMaximumSize() {
                Dimension pref = getPreferredSize();
                return new Dimension(Integer.MAX_VALUE, pref.height);
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color bg = ThemeUtils.isDark()
                            ? new Color(255, 255, 255, 12)
                            : new Color(0, 0, 0, 8);
                    g2.setColor(bg);
                    g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 10, 10));
                    g2.setColor(ThemeUtils.getGlassBorderColor());
                    g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, 10, 10));
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        card.setOpaque(false);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        return card;
    }

    private static ScrollableContentPanel createVerticalContentPanel() {
        ScrollableContentPanel content = new ScrollableContentPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setOpaque(false);
        // 左右对称 22px 内边距：左侧与首张选项卡选中框精准齐平，右侧等距外扩并在右边缘为贴边悬浮滚动条留出舒适间距
        content.setBorder(new EmptyBorder(12, 22, 16, 22));
        return content;
    }

    private static JScrollPane wrapInScrollPane(JComponent content) {
        JScrollPane scrollPane = new JScrollPane(content) {
            @Override
            public boolean isOptimizedDrawingEnabled() {
                return false;
            }

            @Override
            public void setLayout(LayoutManager layout) {
                super.setLayout(new EdgeOverlayScrollPaneLayout());
            }
        };
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.setLayout(new EdgeOverlayScrollPaneLayout());
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);
        // 必须在 applyIdeaScrollBar 之后设置顶部分割线（applyIdeaScrollBar 内部会重置为空边框）
        scrollPane.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeUtils.getHeaderSeparatorColor()));
        return scrollPane;
    }

    /**
     * 靠右贴边悬浮滚动条布局：视口铺满整宽不挤压内容卡片，滚动条紧贴弹窗右边缘渲染（对齐设置页质感）。
     */
    private static final class EdgeOverlayScrollPaneLayout extends ScrollPaneLayout {
        @Override
        public void layoutContainer(Container parent) {
            super.layoutContainer(parent);
            Insets insets = parent.getInsets();
            int availW = parent.getWidth() - insets.left - insets.right;
            int availH = parent.getHeight() - insets.top - insets.bottom;
            if (viewport != null) {
                viewport.setBounds(insets.left, insets.top, availW, availH);
            }
            if (vsb != null && vsb.isVisible()) {
                int sbW = vsb.getPreferredSize().width;
                if (sbW <= 0) {
                    sbW = 8;
                }
                vsb.setBounds(parent.getWidth() - insets.right - sbW - 1, insets.top, sbW, availH);
                try {
                    if (parent.getComponentZOrder(vsb) != 0) {
                        parent.setComponentZOrder(vsb, 0);
                    }
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void copyToClipboard(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.MCP_GUIDE_COPIED_TOAST));
        } catch (Throwable ignored) {
        }
    }

    public JTabbedPane getTabbedPane() {
        return tabbedPane;
    }

    public JTable getCapabilitiesTable() {
        return capabilitiesTable;
    }

    public JScrollPane getCapabilitiesScrollPane() {
        return capabilitiesScrollPane;
    }

    public JButton getCopyAllBtn() {
        return copyAllBtn;
    }

    public JButton getCloseBtn() {
        return closeBtn;
    }

    // ==================== 静态内容工厂（中英双语 & 单元测试可直接校验） ====================

    public static String buildOptimizationTips(boolean english) {
        if (english) {
            return """
                    Key Prompting Tips for Codex / Claude Code / Cursor + BoviniShell MCP (Protocol 2025-06-18):
                    1. Use native MCP tools over pure Bearer auth — forbid raw local ssh/curl probing (URL ?token= is permanently deprecated).
                    2. Anchor the exact target session (or tabId when multiple tabs share a name/IP) and choose the right mode: read-only, SFTP patch, background job, or draft-only.
                    3. Never re-run commands just because output truncated — use `bovini_output_read` (paginate / tailLines / grep), and run long builds or `tail -f` via `bovini_job_start/poll/stop`.
                    4. State constraints & acceptance criteria in one turn: BoviniShell isolates sessions via `Mcp-Session-Id`, aggregates each turn into 1 audit card, and redacts secrets end-to-end.""";
        }
        return """
                使用 Codex / Claude Code / Cursor 操控 BoviniShell MCP（协议 2025-06-18）的 4 个核心提效原则：
                1. 走原生 MCP 工具通道与纯 Bearer 鉴权：禁止退化为手写 curl 或自行本机 ssh 探测（URL `?token=` 已彻底废弃）。
                2. 显式锚定目标会话与执行模式：同名/同 IP 多标签时请指定精确 `tabId`；明确「纯只读」「SFTP patch 精准改配置」「后台长作业」还是「草稿模式」。
                3. 善用截断输出分页与异步后台作业：输出超限时直接用 `bovini_output_read` 分页 / `tailLines` / `grep` 定位，构建与 `tail -f` 统一走 `bovini_job_start/poll/stop`。
                4. 单轮说清约束与验收标准：系统按 `Mcp-Session-Id` 独立聚合每轮审计卡片并全链路脱敏私钥/AK/密码，双击卡片直达当天全量日志。""";
    }

    public static String buildAgentsMdRule(boolean english) {
        if (english) {
            return """
                    ## BoviniShell MCP Operating Rules (24 Tools · 4-Tier Risk Gate)
                    - Always use the configured `bovinishell` MCP tools for remote operations. Never run local `ssh`/`scp` or manual `curl` against `127.0.0.1:1997`, and never put tokens in URL query strings (`Authorization: Bearer` header only).
                    - Session discovery & disambiguation: call `bovini_list_sessions` / `bovini_open_session` if needed; when multiple open tabs share the same name or IP, pass the exact `tabId`.
                    - Tool selection matrix:
                      - Short non-interactive checks: `bovini_ssh_exec` (returns structured `exitCode`/`stdout`/`stderr`) & `bovini_get_metrics`;
                      - Truncated outputs: whenever `outputId` is returned, inspect remaining content via `bovini_output_read` (`offset`/`limit`, `tailLines`, or server-side `grep`) instead of re-running commands;
                      - Long-running builds or streaming logs (`tail -f`, `docker logs -f`, `kubectl logs -f`): use `bovini_job_start` -> `bovini_job_poll` -> `bovini_job_stop`;
                      - Multi-host batch & Playbooks: use `bovini_ssh_exec_many` (single aggregated approval, up to 20 hosts) or `bovini_playbook_list` / `bovini_playbook_run` (preview with `dryRun=true` first);
                      - Remote files: prefer `bovini_sftp_operation` — use `patch` for surgical config edits (unique-match guard + auto `.bovini.bak` backup), plus `list`/`stat`/`read`/`write`/`mkdir`/`rename`/`delete`; call `bovini_open_remote_editor` for GUI visual review;
                      - Interactive PTY control: `bovini_terminal_read`, `bovini_terminal_send` (`pressEnter=false` for risky drafts), `bovini_terminal_send_keys` (`CTRL_C`/`TAB`/`ESC`/arrows), and `bovini_terminal_wait` (regex wait);
                      - Tunnels, LAN, Local RAG & Git: `bovini_tunnel_list`/`bovini_tunnel_manage`, `bovini_lan_ping_scan`, `bovini_rag_search`/`bovini_rag_save_runbook`, `bovini_git_status`/`bovini_git_diff`.
                    - Safety & change discipline: Read-only triage -> Backup -> Minimal `patch` -> Syntax check/reload -> End-to-end verification. Respect 4-tier security guardrails (`READ_ONLY`/`DRAFT_ONLY`/`GUARDED`/`AUTO_APPROVE`); production sessions and `HIGH`-risk actions (`sudo`, `rm`, SFTP `delete`, `REMOTE` tunnels) always require explicit manual approval.""";
        }
        return """
                ## BoviniShell MCP 操作规范（24 项内置工具 · 四级安全网关）
                - 凡涉及远程服务器操作，统一使用已配置的 `bovinishell` MCP 工具，严禁私自在本机执行 `ssh`/`scp` 或手写 `curl` 探测 `127.0.0.1:1997`（仅支持 `Authorization: Bearer` 鉴权头，URL `?token=` 已废弃）。
                - 会话定位与防歧义：若会话未打开，先调用 `bovini_list_sessions` / `bovini_open_session`；多标签同名/同 IP 时使用精确 `tabId`。
                - 工具选型矩阵：
                  - 短耗时非交互排查：优先 `bovini_ssh_exec`（返回结构化 `exitCode`/`stdout`/`stderr`）或 `bovini_get_metrics`；
                  - 长输出被截断时：若返回 `outputId`，直接调用 `bovini_output_read`（支持 `offset`/`limit` 分页、`tailLines` 看尾部、`grep` 服务端正则过滤），切勿反复重跑命令；
                  - 构建编译或流式追踪（`tail -f` / `docker logs -f` / `kubectl logs -f`）：统一走 `bovini_job_start` → `bovini_job_poll` → `bovini_job_stop`；
                  - 多机批量与自动化剧本：多机巡检/执行走 `bovini_ssh_exec_many`（单次聚合审批，上限 20 台）；标准 SOP 走 `bovini_playbook_list` / `bovini_playbook_run`（建议先 `dryRun=true` 预览）；
                  - 远端文件与配置编辑：优先 `bovini_sftp_operation` —— 改配置首选 `patch`（唯一匹配防误改 + Diff 审批 + 自动 `.bovini.bak` 备份），辅以 `list`/`stat`/`read`/`write`/`mkdir`/`rename`/`delete`；需人工复核时调用 `bovini_open_remote_editor`；
                  - 交互终端协同：`bovini_terminal_read`、`bovini_terminal_send`（高危加 `pressEnter=false` 仅填草稿）、`bovini_terminal_send_keys`（发送 `CTRL_C`/`TAB`/`ESC`/方向键）与 `bovini_terminal_wait`（正则等待提示符或完成标志）；
                  - 隧道、局域网、私有知识库与代码：`bovini_tunnel_list`/`bovini_tunnel_manage`、`bovini_lan_ping_scan`、`bovini_rag_search`/`bovini_rag_save_runbook`、`bovini_git_status`/`bovini_git_diff`。
                - 安全与变更铁律：遵循「只读排查 → 写前自动备份 → 精准 `patch` → 语法校验/重载 → 端到端验证」；生产会话与 `HIGH` 级高危操作（`sudo`、`rm`、SFTP `delete`、`REMOTE` 隧道）强制人工确认，尽量单轮闭环完成。""";
    }

    public static String buildUniversalTemplate(boolean english) {
        if (english) {
            return """
                    Use the bovinishell MCP server to complete the following task:
                    - Target session(s): <Session Name, IP, tabId, or '*' for multi-host batch>
                    - Goal: <One sentence describing the desired outcome>
                    - Execution mode: <Read-only / Allow SFTP patch & reload / Background job / Draft-only>
                    - Constraints: <Existing services, ports, or files that must not be affected>
                    - Tooling hints: <Use bovini_output_read if truncated; prefer SFTP patch over full overwrite>
                    - Acceptance criteria: <Exit codes, HTTP status codes, or log checks to verify completion>""";
        }
        return """
                使用 bovinishell MCP 操作以下任务：
                - 目标会话：<会话名称 / IP / 精确 tabId，或多机逗号列表>
                - 任务目标：<一句话说明要达成的结果>
                - 执行方式：<纯只读排查 / 允许 SFTP patch 与平滑重载 / 异步后台作业 / 仅填草稿不执行>
                - 约束边界：<不可影响哪些已有服务、端口、文件>
                - 工具偏好：<长输出截断时用 bovini_output_read 分页或 grep；改配置优先 SFTP patch>
                - 验收标准：<完成后需要验证的退出码、HTTP 状态码或日志关键字>""";
    }

    public static List<PromptTemplateItem> getScenarioTemplates(boolean english) {
        if (english) {
            return List.of(
                    new PromptTemplateItem(
                            "1. Connectivity Check & Quick Health Inspection",
                            "Fast read-only verification of Docker containers and host resource utilization.",
                            """
                                    Use bovinishell MCP targeting session `Demo` (203.0.113.10):
                                    1. Run `docker ps --format "table {{.Names}}\\t{{.Status}}\\t{{.Ports}}"` via `bovini_ssh_exec` to verify container status;
                                    2. Call `bovini_get_metrics` to collect CPU, memory, and disk usage;
                                    3. Read-only only — do not modify files or restart containers. Summarize results in a concise table."""
                    ),
                    new PromptTemplateItem(
                            "2. Production Incident Diagnosis (Read-Only + Output Grep)",
                            "Zero-risk root-cause triage combining private RAG runbooks and truncated-output grep.",
                            """
                                    Use bovinishell MCP to diagnose an issue on session `Demo` (203.0.113.10):
                                    - Symptom: <e.g., https://www.example.com/api returns HTTP 502>
                                    - Rules:
                                      1. Search local history first via `bovini_rag_search`;
                                      2. Strictly read-only (`bovini_ssh_exec` + `bovini_sftp_operation` stat/read); do NOT edit files or restart services;
                                      3. If logs are truncated and return `outputId`, use `bovini_output_read` (`grep="ERROR|502|timeout"` or `tailLines=80`) instead of re-running commands;
                                      4. Report root cause + minimal fix plan + blast radius, and wait for my approval."""
                    ),
                    new PromptTemplateItem(
                            "3. Surgical Config Edit & Safe Reload (SFTP Patch + Backup + Verify)",
                            "Prefer SFTP `patch` over full-file overwrite for crisp Unified Diff approval and automatic `.bovini.bak` backup.",
                            """
                                    Use bovinishell MCP on session `Demo` (203.0.113.10) to apply a config change:
                                    - Goal: Update Nginx so `https://www.example.com/app` proxies to `203.0.113.10:3000`.
                                    - Procedure:
                                      1. Inspect relevant `.conf` files via `bovini_sftp_operation(read)` to locate the exact HTTPS server block;
                                      2. Apply only the minimal diff using `bovini_sftp_operation(action="patch", oldText=..., newText=...)` (auto-backs up to `.bovini.bak.<ts>` before writing);
                                      3. Run `nginx -t` via `bovini_ssh_exec` and reload smoothly only after `exitCode=0`;
                                      4. Verify HTTP 200 on the target route while keeping all existing routes intact;
                                      5. Call `bovini_open_remote_editor` on the modified file so I can visually inspect it in BoviniShell."""
                    ),
                    new PromptTemplateItem(
                            "4. Production Draft Mode & Interactive PTY Control",
                            "Pair `pressEnter=false` drafts with structured `bovini_terminal_send_keys` and `bovini_terminal_wait`.",
                            """
                                    Use bovinishell MCP on production session `<prod-session>`:
                                    1. Read current terminal context via `bovini_terminal_read` and verify target directories/processes read-only;
                                    2. Do NOT execute cleanup or restart commands directly;
                                    3. Insert the reviewed command via `bovini_terminal_send` with `pressEnter=false`, and explain each part so I can press Enter;
                                    4. After I confirm execution, use `bovini_terminal_wait(pattern="DONE|\\$")` to wait for completion (or send `CTRL_C` via `bovini_terminal_send_keys` only if I ask to abort)."""
                    ),
                    new PromptTemplateItem(
                            "5. Local Git Changes + Remote Server Verification",
                            "Correlate local working-tree diffs with live remote deployment logs.",
                            """
                                    Combine bovinishell MCP for local-to-remote debugging:
                                    1. Inspect local workspace changes via `bovini_git_status` and `bovini_git_diff`;
                                    2. Check the deployed version and container logs on session `Demo` via `bovini_ssh_exec`;
                                    3. Compare local edits against remote runtime behavior and suggest next steps."""
                    ),
                    new PromptTemplateItem(
                            "6. Long-Running Builds & Live Streaming Logs (Background Jobs)",
                            "Avoid synchronous timeouts on builds, backups, or `tail -f` / `docker logs -f` using managed background jobs.",
                            """
                                    Use bovinishell MCP background jobs on session `Demo`:
                                    1. Call `bovini_job_start` with `docker logs -f --tail 50 api-server` (or a long `mvn package` build);
                                    2. Call `bovini_job_poll(jobId=..., waitSeconds=5)` iteratively to inspect incremental redacted output;
                                    3. Once the target error or completion marker appears, call `bovini_job_stop(jobId=...)` immediately to release the remote SSH channel."""
                    ),
                    new PromptTemplateItem(
                            "7. Multi-Host Batch Inspection & Playbook Automation",
                            "Fan out across up to 20 hosts with one aggregated approval, or run standardized Playbooks with dry-run preview.",
                            """
                                    Use bovinishell MCP for cluster operations:
                                    1. Run `df -h / && uptime` across `web-01,web-02,web-03` (or `*`) via `bovini_ssh_exec_many` and summarize anomalies in a table;
                                    2. Discover available SOPs via `bovini_playbook_list`;
                                    3. Preview a playbook first with `bovini_playbook_run(playbook="<name>", dryRun=true, variables={...})`, then execute after my confirmation."""
                    ),
                    new PromptTemplateItem(
                            "8. Temporary SSH Tunnel Debugging & Runbook Knowledge Capture",
                            "Open an ephemeral loopback `-L` tunnel for internal diagnostics, then persist the resolution into Local RAG.",
                            """
                                    Use bovinishell MCP to debug an internal service and capture the SOP:
                                    1. Check existing tunnels via `bovini_tunnel_list`; if needed, request a loopback tunnel via `bovini_tunnel_manage(action="start", type="LOCAL", bindHost="127.0.0.1", bindPort=0, targetHost="127.0.0.1", targetPort=6379)`;
                                    2. Close the temporary tunnel via `bovini_tunnel_manage(action="stop", ruleId=...)` once verification finishes;
                                    3. Save the verified root cause and fix steps via `bovini_rag_save_runbook` so future troubleshooting hits it automatically."""
                    )
            );
        }
        return List.of(
                new PromptTemplateItem(
                        "1. 连通性验证 / 快速巡检",
                        "替代零散试探提问，一次性完成容器与主机指标只读巡检。",
                        """
                                使用 bovinishell MCP 定向操作会话 `个人Demo`（203.0.113.10）：
                                1. 通过 `bovini_ssh_exec` 执行 `docker ps --format "table {{.Names}}\\t{{.Status}}\\t{{.Ports}}"`，确认容器运行状态；
                                2. 通过 `bovini_get_metrics` 获取当前 CPU、内存与磁盘使用率；
                                3. 仅做只读检查，不执行任何写入或重启操作，最后以精简表格汇总输出。"""
                ),
                new PromptTemplateItem(
                        "2. 线上故障排查（纯只读 + 知识库检索 + 长日志 Grep）",
                        "先检索私有 Runbook，全程只读排查，日志超限截断时直接用 bovini_output_read 精准过滤。",
                        """
                                使用 bovinishell MCP 排查会话 `个人Demo`（203.0.113.10）的线上异常：
                                - 现象：<如：访问 https://www.example.com/api 返回 502>
                                - 要求：
                                  1. 先调用 `bovini_rag_search` 检索本地私有知识库中是否有历史同类故障 SOP；
                                  2. 全程仅只读排查（`bovini_ssh_exec` + `bovini_sftp_operation` stat/read），严禁修改任何文件或重启容器；
                                  3. 若日志超限被截断并返回 `outputId`，请调用 `bovini_output_read`（`grep="ERROR|502|timeout"` 或 `tailLines=80`）定位关键报错，切勿重跑命令；
                                  4. 输出根因定位 + 最小修复方案 + 潜在影响面，等我确认后再执行修改。"""
                ),
                new PromptTemplateItem(
                        "3. 配置精准修改与平滑发布（SFTP Patch + 自动备份 + 回归）",
                        "改配置首选 SFTP `patch` 局部替换（防误改 + 精简 Diff 审批 + 自动 `.bovini.bak` 备份），并联动远程编辑器复核。",
                        """
                                使用 bovinishell MCP 在会话 `个人Demo`（203.0.113.10）完成以下配置变更：
                                - 目标：调整 Nginx 配置，使 `https://www.example.com/app` 转发到 `203.0.113.10:3000`。
                                - 执行规范：
                                  1. 先用 `bovini_sftp_operation(action="read")` 读取目标 `.conf`，定位实际 HTTPS server 块；
                                  2. 优先使用 `bovini_sftp_operation(action="patch", oldText=..., newText=...)` 做精准局部替换（自动保留 `.bovini.bak.<ts>` 备份并展示 Diff 审批）；
                                  3. 通过 `bovini_ssh_exec` 执行 `nginx -t`，确认 `exitCode=0` 后再平滑 `reload`；
                                  4. 验证目标路径返回 `200`，且原有其他路由与端口不受影响；
                                  5. 调用 `bovini_open_remote_editor` 在 BoviniShell 中打开变更后的配置文件方便我复核。"""
                ),
                new PromptTemplateItem(
                        "4. 生产 / 高危环境「人工兜底」草稿与交互终端控制",
                        "生产会话与 HIGH 级指令自动强制审批；配合 `pressEnter=false` 草稿、`send_keys` 控制键与 `terminal_wait` 正则等待。",
                        """
                                使用 bovinishell MCP 操作生产会话 `<生产会话名>`：
                                1. 先通过 `bovini_terminal_read` 读取当前终端屏幕上下文，并只读确认待清理的目录/进程；
                                2. 禁止直接执行清理或重启命令；
                                3. 请将最终确认无误的命令通过 `bovini_terminal_send`（`pressEnter=false`）写入当前终端草稿栏并逐段解释，由我人工审核后按回车；
                                4. 我执行后可使用 `bovini_terminal_wait(pattern="DONE|\\$")` 等待结束（仅在我明确要求中断时用 `bovini_terminal_send_keys` 发送 `CTRL_C`）。"""
                ),
                new PromptTemplateItem(
                        "5. 本地代码变更 + 远端联动排查",
                        "结合本地 Git Diff 与远端 SSH 日志快速定位环境差异。",
                        """
                                结合 bovinishell MCP 完成本地与远端联调：
                                1. 先调用 `bovini_git_status` / `bovini_git_diff` 查看当前本地工作区改动；
                                2. 再通过 `bovini_ssh_exec` 在会话 `个人Demo` 上核对远端部署版本与容器日志；
                                3. 对比本地变更与远端运行差异，给出部署或修复建议。"""
                ),
                new PromptTemplateItem(
                        "6. 长耗时构建与实时流式日志追踪（异步后台作业）",
                        "解决编译构建、备份或 `tail -f` / `docker logs -f` 无法在同步超时内完成的痛点，支持增量轮询与即刻强停。",
                        """
                                使用 bovinishell MCP 后台作业能力排查会话 `个人Demo`：
                                1. 调用 `bovini_job_start` 启动 `docker logs -f --tail 50 api-server`（或长耗时 `mvn package` 构建任务）；
                                2. 周期调用 `bovini_job_poll(jobId=..., waitSeconds=5)` 增量拉取脱敏后的实时输出；
                                3. 捕获到目标异常栈或构建完成后，立即调用 `bovini_job_stop(jobId=...)` 关闭远端 SSH 通道释放资源。"""
                ),
                new PromptTemplateItem(
                        "7. 多机集群批量巡检与自动化 Playbook 剧本编排",
                        "一次聚合弹窗同时并发巡检最多 20 台主机，或先 dryRun 预览再执行团队沉淀的标准化运维剧本。",
                        """
                                使用 bovinishell MCP 执行集群巡检与标准剧本：
                                1. 调用 `bovini_ssh_exec_many` 在 `web-01,web-02,web-03`（或 `*` 全部已连主机）并发执行 `df -h / && uptime`，以表格汇总磁盘与负载异常节点；
                                2. 调用 `bovini_playbook_list` 查看本地已保存的运维剧本；
                                3. 对目标剧本先执行 `bovini_playbook_run(playbook="<剧本名>", dryRun=true, variables={...})` 预览插值命令，经我确认后再正式运行。"""
                ),
                new PromptTemplateItem(
                        "8. 临时内网隧道排障与私有 Runbook 经验沉淀",
                        "受控建立仅绑定 127.0.0.1 的临时转发隧道排查内网服务，并在排障闭环后自动沉淀到本地 RAG 知识库。",
                        """
                                使用 bovinishell MCP 排查内网中间件并沉淀排障经验：
                                1. 先用 `bovini_tunnel_list` 查看已有隧道；如需映射内网端口，调用 `bovini_tunnel_manage(action="start", type="LOCAL", bindHost="127.0.0.1", bindPort=0, targetHost="127.0.0.1", targetPort=6379)`；
                                2. 验证完成后立即调用 `bovini_tunnel_manage(action="stop", ruleId=...)` 关闭临时隧道；
                                3. 最后调用 `bovini_rag_save_runbook` 将根因、现象与修复命令沉淀为私有 Runbook，供后续 AI 自动检索复用。"""
                )
        );
    }

    public static List<CapabilityRow> getCapabilityRows(boolean english) {
        if (english) {
            return List.of(
                    new CapabilityRow("Sessions", "bovini_list_sessions / bovini_open_session",
                            "List open tabs & saved profiles / open and connect a saved SSH or Local session (blocked in READ_ONLY)"),
                    new CapabilityRow("SSH & Batch", "bovini_ssh_exec / bovini_ssh_exec_many",
                            "Cancellable background exec with structured exitCode/stdout/stderr; concurrent multi-host batch (up to 20 hosts, single aggregated approval)"),
                    new CapabilityRow("Output Paging", "bovini_output_read",
                            "Paginate, inspect tailLines, or regex-grep full redacted outputs retained in McpOutputStore (4 MiB/entry, 10m TTL, session-isolated)"),
                    new CapabilityRow("Background Jobs", "bovini_job_start / bovini_job_poll / bovini_job_stop",
                            "Run long builds or streaming logs (tail -f / docker logs -f), short long-poll incremental output, and stop cleanly (auto-stopped on policy downgrade)"),
                    new CapabilityRow("Interactive PTY", "bovini_terminal_read / send / send_keys / wait",
                            "Read screen buffer; send commands (pressEnter=false draft); send control keys (CTRL_C/TAB/ESC/arrows); regex-wait for prompt/output"),
                    new CapabilityRow("SFTP & Editor", "bovini_sftp_operation / bovini_open_remote_editor",
                            "Full SFTP lifecycle: list, stat, read, write, patch (unique match + Diff + .bovini.bak), mkdir, rename, delete (HIGH risk); GUI remote editor"),
                    new CapabilityRow("Playbooks", "bovini_playbook_list / bovini_playbook_run",
                            "Discover saved SRE Playbooks and run them with dryRun preview, ${VAR} interpolation, regex assertions, and full security guardrails"),
                    new CapabilityRow("Tunnels & LAN", "bovini_tunnel_list / bovini_tunnel_manage / bovini_lan_ping_scan",
                            "Inspect/manage temporary SSH port-forwarding tunnels (REMOTE/0.0.0.0 requires HIGH approval); read-only LAN IPv4 ICMP/ARP/port scanner"),
                    new CapabilityRow("Metrics & Git", "bovini_get_metrics / bovini_git_status / bovini_git_diff",
                            "Collect real-time OS/CPU/Memory/Swap/Disk metrics; inspect local Git status and injection-hardened unified diffs"),
                    new CapabilityRow("Local RAG", "bovini_rag_search / bovini_rag_save_runbook",
                            "Hybrid BM25 + off-heap vector search over private SRE runbooks; save new Markdown runbooks with Diff approval & instant re-index"),
                    new CapabilityRow("Resources & Templates", "bovini://sessions/active, terminal/current, scripts, commands, rag/runbooks + templates: sessions/{tabId}/screen|metrics, runbooks/{name}, audit/recent",
                            "Redacted read-only access to active sessions, current/targeted terminal screens, metrics, scripts, commands, runbooks, and recent audit turns"),
                    new CapabilityRow("Prompts", "diagnose_active_server / explain_terminal_error",
                            "Built-in structured prompt templates for active server health diagnosis and terminal error root-cause analysis")
            );
        }
        return List.of(
                new CapabilityRow("会话管理", "bovini_list_sessions / bovini_open_session",
                        "列出活动标签与已保存会话 / 在 GUI 中打开并连接指定 SSH 或本地会话（READ_ONLY 下拦截建连）"),
                new CapabilityRow("命令与多机", "bovini_ssh_exec / bovini_ssh_exec_many",
                        "可取消后台 exec（返回真实 exitCode 与分离 stdout/stderr）；最多 20 台并发批量执行（单次聚合审批）"),
                new CapabilityRow("长输出分页", "bovini_output_read",
                        "对被截断保留在 McpOutputStore 的脱敏全文执行字符分页、tailLines 看尾部或服务端 regex grep（按会话严格隔离）"),
                new CapabilityRow("后台长作业", "bovini_job_start / bovini_job_poll / bovini_job_stop",
                        "异步运行构建编译或 tail -f / docker logs -f 流式追踪，支持 0~15s 短长轮询与即刻强停（策略降级自动终止）"),
                new CapabilityRow("交互终端", "bovini_terminal_read / send / send_keys / wait",
                        "读取终端屏幕与回滚；发送命令（pressEnter=false 仅填草稿）；发送 CTRL_C/TAB/ESC/方向键；正则等待输出/提示符"),
                new CapabilityRow("SFTP 与编辑", "bovini_sftp_operation / bovini_open_remote_editor",
                        "全生命周期 SFTP：list / stat / read / write / patch（局部替换+自动备份）/ mkdir / rename / delete（HIGH 级审批）；打开 GUI 编辑器"),
                new CapabilityRow("自动化剧本", "bovini_playbook_list / bovini_playbook_run",
                        "列举并运行已保存的 SRE Playbook，支持 dryRun 预览、${VAR} 变量插值、正则断言与全链路安全门禁"),
                new CapabilityRow("隧道与扫描", "bovini_tunnel_list / bovini_tunnel_manage / bovini_lan_ping_scan",
                        "查看或受控启停临时 SSH 端口转发隧道（REMOTE/0.0.0.0 强制 HIGH 级审批）；只读局域网快速 Ping/ARP/端口扫描"),
                new CapabilityRow("监控与 Git", "bovini_get_metrics / bovini_git_status / bovini_git_diff",
                        "实时采集主机 OS/CPU/内存/Swap/磁盘指标；查询本地 Git 状态与防参数注入的 Unified Diff 差异"),
                new CapabilityRow("本地 RAG", "bovini_rag_search / bovini_rag_save_runbook",
                        "本地混合 BM25 + 堆外量化向量检索私有运维 Runbook；沉淀新 SOP 文档并即时刷新知识库索引"),
                new CapabilityRow("资源与模板", "bovini://sessions/active、terminal/current、scripts、commands、rag/runbooks + 4 套模板：sessions/{tabId}/screen|metrics、runbooks/{name}、audit/recent",
                        "全链路强制脱敏读取活跃会话、指定终端屏幕/指标、脚本库、快捷命令、Runbook 原文及近期审计摘要"),
                new CapabilityRow("内置提示词", "diagnose_active_server / explain_terminal_error",
                        "一键触发活跃服务器健康巡检与终端报错根因分析结构化提示词")
        );
    }

    public static String buildTokenAndAuditTip(boolean english) {
        if (english) {
            return "Security & Protocol Tip: BoviniShell MCP supports Streamable HTTP (2025-06-18 / 2025-03-26 / 2024-11-05) over loopback 127.0.0.1 with strict Host/Origin protection and pure Authorization: Bearer auth (URL ?token= is permanently disabled). Keep your client Bearer token synced with Settings -> MCP Server; sessions isolate outputs, jobs, and audit turns automatically.";
        }
        return "安全与协议提示：BoviniShell MCP 仅监听本地回环 127.0.0.1，支持 Streamable HTTP（2025-06-18 / 2025-03-26 / 2024-11-05）、严格 Host/Origin 防护与纯 Authorization: Bearer 鉴权（URL `?token=` 已彻底废弃）。请确保外部客户端配置中的 Bearer Token 与「设置 -> MCP 服务」一致，系统会自动按 Mcp-Session-Id 隔离长输出、后台作业与审计轮次。";
    }

    /**
     * 生成完整 Markdown 格式的使用说明（供「复制全部说明」与单元测试校验）。
     */
    public static String buildFullGuideMarkdown(boolean english) {
        StringBuilder sb = new StringBuilder();
        sb.append(english ? "# BoviniShell MCP Usage Guide & Prompt Templates (24 Tools)\n\n"
                : "# BoviniShell MCP 使用说明与提问模板（24 项内置工具）\n\n");
        sb.append(buildOptimizationTips(english)).append("\n\n");

        sb.append(english ? "## 1. Codex / AI Client AGENTS.md Global Rules\n\n```markdown\n"
                : "## 一、全局规范（写入 AGENTS.md）\n\n```markdown\n");
        sb.append(buildAgentsMdRule(english)).append("\n```\n\n");

        sb.append(english ? "## 2. Universal Structured Prompt Template\n\n```markdown\n"
                : "## 二、万能标准提问模板\n\n```markdown\n");
        sb.append(buildUniversalTemplate(english)).append("\n```\n\n");

        sb.append(english ? "## 3. 8 Practical Scenario Templates\n\n"
                : "## 三、8 大高频实战场景模板\n\n");
        for (PromptTemplateItem item : getScenarioTemplates(english)) {
            sb.append("### ").append(item.title()).append("\n");
            if (item.description() != null && !item.description().isBlank()) {
                sb.append("> ").append(item.description()).append("\n\n");
            }
            sb.append("```markdown\n").append(item.template()).append("\n```\n\n");
        }

        sb.append(english ? "## 4. Registered MCP Capabilities (24 Tools · 5 Resources · 4 Templates · 2 Prompts)\n\n| Category | Name | Core Purpose |\n| :--- | :--- | :--- |\n"
                : "## 四、已注册 MCP 能力速查（24 工具 · 5 资源 · 4 模板 · 2 提示词）\n\n| 类别 | 名称 | 核心用途 |\n| :--- | :--- | :--- |\n");
        for (CapabilityRow row : getCapabilityRows(english)) {
            sb.append("| ").append(row.category())
                    .append(" | `").append(row.name()).append("` | ")
                    .append(row.purpose()).append(" |\n");
        }
        sb.append("\n> ").append(buildTokenAndAuditTip(english)).append("\n");
        return sb.toString();
    }

    private static final class ScrollableContentPanel extends JPanel implements Scrollable {
        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 64;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
