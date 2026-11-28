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
import javax.swing.ScrollPaneConstants;
import javax.swing.ScrollPaneLayout;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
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
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * BoviniShell MCP 服务使用说明与 Codex 提问模板对话框 (McpUsageGuideDialog)。
 * <p>
 * 提供 AGENTS.md 全局操作规范、万能结构化任务单模板、5 大高频实战场景模板（均支持一键复制）
 * 以及 BoviniShell 已注册 MCP Tools / Resources / Prompts 能力速查表。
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

        // 顶部提示卡片（3 个关键实践）
        content.add(buildTipBanner(buildOptimizationTips(english)));
        content.add(Box.createVerticalStrut(12));

        // 卡片 1: AGENTS.md 全局操作规范
        content.add(buildTemplateCard(new PromptTemplateItem(
                english ? "1. Codex AGENTS.md Global Rules (Configure Once)"
                        : "一、全局下沉规范到 Codex 的 AGENTS.md（一次配置，永久省字）",
                english ? "Place in ~/.codex/AGENTS.md or your workspace AGENTS.md so Codex always uses native BoviniShell MCP tools safely."
                        : "添加到项目目录或全局 ~/.codex/AGENTS.md，之后提问无需每次重复写约束条件。",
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

        JTable table = new JTable(model);
        table.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        table.setRowHeight(28);
        table.setShowHorizontalLines(true);
        table.setShowVerticalLines(false);
        table.setFocusable(false);
        table.setRowSelectionAllowed(true);
        table.getTableHeader().setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        table.getTableHeader().setReorderingAllowed(false);

        TableColumnModel colModel = table.getColumnModel();
        colModel.getColumn(0).setPreferredWidth(90);
        colModel.getColumn(0).setMaxWidth(130);
        colModel.getColumn(1).setPreferredWidth(250);
        colModel.getColumn(2).setPreferredWidth(380);

        JScrollPane tableScroll = new JScrollPane(table);
        tableScroll.setBorder(BorderFactory.createLineBorder(ThemeUtils.getGlassBorderColor(), 1, true));
        ScrollBarUtils.applyIdeaScrollBar(tableScroll);
        wrapper.add(tableScroll, BorderLayout.CENTER);

        wrapper.add(buildTipBanner(buildTokenAndAuditTip(english)), BorderLayout.SOUTH);
        return wrapper;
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
                    Key Prompting Tips for Codex + BoviniShell MCP:
                    1. Bind the MCP tool channel explicitly — forbid Codex from falling back to raw local ssh/curl probing.
                    2. Anchor the target session (name or IP) and execution mode (read-only / guarded write / draft-only).
                    3. State boundaries & verification criteria in one prompt so BoviniShell aggregates the full turn into 1 clean audit card (double-click to jump to full logs).""";
        }
        return """
                使用 Codex 操控 BoviniShell MCP 的 3 个核心提效原则：
                1. 明确限定走原生 MCP 工具通道：禁止 Codex 退化为手写 curl 或自行本机 ssh 探测，杜绝 Token 失效反复试探耗时。
                2. 显式锚定目标会话与执行模式：指明目标会话名/IP，以及是「后台只读」「SFTP 精准修改」还是「草稿模式」。
                3. 单轮说清约束与验收标准：让 Codex 在单次回复内闭环执行，右侧 MCP 审计面板自动聚合为 1 条完整任务记录，双击即可定位全量日志。""";
    }

    public static String buildAgentsMdRule(boolean english) {
        if (english) {
            return """
                    ## BoviniShell MCP Operating Rules
                    - For all remote server operations, always use the configured `bovinishell` MCP tools. Never run local `ssh`/`scp` or manual `curl` against `127.0.0.1:1997`.
                    - Session discovery: if the target session is not open, call `bovini_list_sessions` / `bovini_open_session` first; otherwise target the session name or IP directly.
                    - Tool selection:
                      - Read status/logs or run non-interactive commands: prefer `bovini_ssh_exec` (or `bovini_get_metrics` for system metrics);
                      - Read/write remote config files: prefer `bovini_sftp_operation` (`read`/`write`) over error-prone `sed`/`echo`;
                      - Visual review in GUI: call `bovini_open_remote_editor` to open the remote file in BoviniShell;
                      - Interactive or risky commands requiring manual confirmation: use `bovini_terminal_send` with `pressEnter=false` (draft only).
                    - Change discipline: Read-only diagnosis -> Backup (`.bak`) -> Minimal edit -> Syntax check/reload -> End-to-end verification. Never disrupt existing services/ports; always report a plan before destructive or production changes.
                    - Single-turn audit clarity: complete inspection and verification cohesively in one turn.""";
        }
        return """
                ## BoviniShell MCP 操作规范
                - 凡涉及远程服务器操作，优先使用已配置的 `bovinishell` MCP 工具，禁止私自在本机执行 `ssh`/`scp` 或手写 `curl` 探测 `127.0.0.1:1997`。
                - 会话定位：若会话未打开，先调用 `bovini_list_sessions` / `bovini_open_session`；已打开则直接按会话名或 IP 定向操作。
                - 工具选型原则：
                  - 查状态/查日志/执行非交互命令：优先 `bovini_ssh_exec`（或 `bovini_get_metrics` 查系统负载）；
                  - 读写远端配置文件：优先 `bovini_sftp_operation`（`read`/`write`），避免用 `sed`/`echo` 误破坏格式；
                  - 需人工可视化复核文件：调用 `bovini_open_remote_editor` 在 BoviniShell 中打开；
                  - 需用户手动确认再执行的交互/高危命令：使用 `bovini_terminal_send` 并设置 `pressEnter=false`（仅填入草稿）。
                - 变更铁律：遵循「只读排查 → 修改前备份（`.bak`）→ 精准修改 → 语法校验/重载 → 端到端验证」；严禁影响既有正常服务与端口；任何高危删除或生产环境变更前先汇报方案。
                - 审计聚合：尽量在单次回复内完成完整排查与验证闭环，减少碎片化往返。""";
    }

    public static String buildUniversalTemplate(boolean english) {
        if (english) {
            return """
                    Use the bovinishell MCP server to complete the following task:
                    - Target session: <Session Name or IP, e.g., Demo / 47.116.42.175>
                    - Goal: <One sentence describing the desired outcome>
                    - Execution mode: <Read-only inspection / Allow edit & reload / Draft-only without executing>
                    - Constraints: <Existing services, ports, or files that must not be affected>
                    - Acceptance criteria: <Commands, HTTP status codes, or log checks to verify completion>""";
        }
        return """
                使用 bovinishell MCP 操作以下任务：
                - 目标会话：<会话名称 或 IP，如：个人Demo / 47.116.42.175>
                - 任务目标：<一句话说明要达成的结果>
                - 执行方式：<仅只读排查 / 允许修改并重载 / 仅生成草稿不执行>
                - 约束边界：<不可影响哪些已有服务、端口、文件>
                - 验收标准：<完成后需要验证的命令、HTTP 状态码或日志结果>""";
    }

    public static List<PromptTemplateItem> getScenarioTemplates(boolean english) {
        if (english) {
            return List.of(
                    new PromptTemplateItem(
                            "1. Connectivity Check & Quick Health Inspection",
                            "Fast read-only verification of Docker containers and host resource utilization.",
                            """
                                    Use bovinishell MCP targeting session `Demo` (47.116.42.175):
                                    1. Run `docker ps --format "table {{.Names}}\\t{{.Status}}\\t{{.Ports}}"` via `bovini_ssh_exec` to verify container status;
                                    2. Call `bovini_get_metrics` to collect CPU, memory, and disk usage;
                                    3. Read-only only — do not modify files or restart containers. Summarize results in a concise table."""
                    ),
                    new PromptTemplateItem(
                            "2. Production Incident Diagnosis (Strictly Read-Only)",
                            "Zero-risk root-cause triage before proposing any change.",
                            """
                                    Use bovinishell MCP to diagnose an issue on session `Demo` (47.116.42.175):
                                    - Symptom: <e.g., https://www.example.com/api returns HTTP 502>
                                    - Rules:
                                      1. Strictly read-only (`bovini_ssh_exec` + `bovini_sftp_operation` read); do NOT edit files or restart services;
                                      2. Check Nginx error logs, last 100 lines of upstream container logs, and listening ports;
                                      3. Report root cause + minimal fix plan + blast radius, and wait for my approval before making changes."""
                    ),
                    new PromptTemplateItem(
                            "3. Config Change & Safe Reload (Backup + Validate + Verify)",
                            "Closed-loop remote configuration change with backup and GUI review.",
                            """
                                    Use bovinishell MCP on session `Demo` (47.116.42.175) to apply a config change:
                                    - Goal: Update Nginx so `https://www.example.com/app` proxies to `47.116.42.175:3000`.
                                    - Procedure:
                                      1. Inspect relevant `.conf` files via `bovini_sftp_operation(read)` to locate the active HTTPS server block;
                                      2. Back up the original config file (timestamped `.bak`) before editing;
                                      3. Write the minimal change via `bovini_sftp_operation(write)`, keeping all existing routes and direct port access intact;
                                      4. Run `nginx -t` and reload smoothly only after validation passes;
                                      5. Verify HTTP 200 on the target route, static assets, and core API;
                                      6. Call `bovini_open_remote_editor` on the modified file so I can visually inspect it in BoviniShell."""
                    ),
                    new PromptTemplateItem(
                            "4. Production / High-Risk Draft Mode (pressEnter=false)",
                            "Sessions tagged prod/production/prd/online/生产/线上/核心 enforce manual approval; pair with draft mode for maximum safety.",
                            """
                                    Use bovinishell MCP on production session `<prod-session>`:
                                    1. Read current terminal context via `bovini_terminal_read` and verify target directories/processes read-only;
                                    2. Do NOT execute cleanup or restart commands directly;
                                    3. Insert the final command into the terminal input line using `bovini_terminal_send` with `pressEnter=false`, and explain each part so I can press Enter after review."""
                    ),
                    new PromptTemplateItem(
                            "5. Local Git Changes + Remote Server Verification",
                            "Correlate local working-tree diffs with live remote deployment logs.",
                            """
                                    Combine bovinishell MCP for local-to-remote debugging:
                                    1. Inspect local workspace changes via `bovini_git_status` and `bovini_git_diff`;
                                    2. Check the deployed version and container logs on session `Demo` via `bovini_ssh_exec`;
                                    3. Compare local edits against remote runtime behavior and suggest next steps."""
                    )
            );
        }
        return List.of(
                new PromptTemplateItem(
                        "1. 连通性验证 / 快速巡检",
                        "替代零散试探提问，一次性完成容器与主机指标只读巡检。",
                        """
                                使用 bovinishell MCP 定向操作会话 `个人Demo`（47.116.42.175）：
                                1. 通过 `bovini_ssh_exec` 执行 `docker ps --format "table {{.Names}}\\t{{.Status}}\\t{{.Ports}}"`，确认容器运行状态；
                                2. 通过 `bovini_get_metrics` 获取当前 CPU、内存与磁盘使用率；
                                3. 仅做只读检查，不执行任何写入或重启操作，最后以精简表格汇总输出。"""
                ),
                new PromptTemplateItem(
                        "2. 线上故障排查（纯只读，零变更风险）",
                        "锁定只读工具，先定位根因并输出修复方案，人工确认后再执行变更。",
                        """
                                使用 bovinishell MCP 排查会话 `个人Demo`（47.116.42.175）的线上异常：
                                - 现象：<如：访问 https://www.example.com/api 返回 502>
                                - 要求：
                                  1. 全程仅只读排查（`bovini_ssh_exec` + `bovini_sftp_operation` read），严禁修改任何文件或重启容器；
                                  2. 依次检查：Nginx 错误日志、上游容器 `eum-back` 最近 100 行日志、端口监听状态；
                                  3. 输出结论：根因定位 + 最小修复方案 + 潜在影响面，等我确认后再执行修改。"""
                ),
                new PromptTemplateItem(
                        "3. 配置修改与发布变更（备份 + 校验 + 回归闭环）",
                        "使用 SFTP 精准读写并联动远程编辑器复核，确保零破坏平滑生效。",
                        """
                                使用 bovinishell MCP 在会话 `个人Demo`（47.116.42.175）完成以下配置变更：
                                - 目标：调整 Nginx 配置，使 `https://www.jgongling.top/kidney-stones` 转发到 `47.116.42.175:3000`。
                                - 执行规范：
                                  1. 先用 `bovini_sftp_operation(read)` 读取相关 `.conf`，确认实际 HTTPS server 块位置；
                                  2. 修改前先备份原配置文件（带时间戳 `.bak`）；
                                  3. 用 `bovini_sftp_operation(write)` 精准写入，保持原有其他路由与 `47.116.42.175:3000` 直连不受影响；
                                  4. 执行 `nginx -t` 校验通过后再平滑 `reload`；
                                  5. 验证目标路径返回 `200`，且静态资源与核心接口正常；
                                  6. 若有修改，顺便调用 `bovini_open_remote_editor` 在 BoviniShell 中打开变更后的配置文件方便我复核。"""
                ),
                new PromptTemplateItem(
                        "4. 生产 / 高危环境「人工兜底」草稿模式",
                        "会话名含 prod/production/prd/online/生产/线上/核心 时自动强制审批；配合 pressEnter=false 仅填草稿更安全。",
                        """
                                使用 bovinishell MCP 操作生产会话 `<生产会话名>`：
                                1. 先通过 `bovini_terminal_read` 读取当前终端屏幕上下文，并只读确认待清理的目录/进程；
                                2. 禁止直接执行清理或重启命令；
                                3. 请将最终确认无误的执行命令通过 `bovini_terminal_send`（`pressEnter=false`）写入当前终端草稿栏，并向我说明每段命令的作用，由我人工审核后按回车执行。"""
                ),
                new PromptTemplateItem(
                        "5. 本地代码变更 + 远端联动排查",
                        "结合本地 Git Diff 与远端 SSH 日志快速定位环境差异。",
                        """
                                结合 bovinishell MCP 完成本地与远端联调：
                                1. 先调用 `bovini_git_status` / `bovini_git_diff` 查看当前本地工作区改动；
                                2. 再通过 `bovini_ssh_exec` 在会话 `个人Demo` 上核对远端部署版本与容器日志；
                                3. 对比本地变更与远端运行差异，给出部署或修复建议。"""
                )
        );
    }

    public static List<CapabilityRow> getCapabilityRows(boolean english) {
        if (english) {
            return List.of(
                    new CapabilityRow("Session", "bovini_list_sessions / bovini_open_session",
                            "List open tabs & saved sessions / open and connect a saved SSH or Local session"),
                    new CapabilityRow("SSH Exec", "bovini_ssh_exec",
                            "Execute a non-interactive shell command on an active SSH session and return stdout/stderr"),
                    new CapabilityRow("Terminal", "bovini_terminal_read / bovini_terminal_send",
                            "Read visible screen & scrollback / send commands to PTY (pressEnter=false inserts draft only)"),
                    new CapabilityRow("SFTP & Editor", "bovini_sftp_operation / bovini_open_remote_editor",
                            "SFTP list/read/write/mkdir operations; open a remote file directly in BoviniShell GUI editor"),
                    new CapabilityRow("Metrics & Git", "bovini_get_metrics / bovini_git_status / bovini_git_diff",
                            "Collect real-time host CPU/Memory/Disk metrics; inspect local Git status and diffs"),
                    new CapabilityRow("Resources", "bovini://sessions/active, terminal/current/screen, library/scripts, library/commands",
                            "Read-only access to active sessions, current terminal screen, script library, and command library"),
                    new CapabilityRow("Prompts", "diagnose_active_server / explain_terminal_error",
                            "Built-in prompt templates for active server health diagnosis and terminal error explanation")
            );
        }
        return List.of(
                new CapabilityRow("会话管理", "bovini_list_sessions / bovini_open_session",
                        "列出打开的标签页与保存的会话 / 自动打开并连接指定 SSH 或本地会话"),
                new CapabilityRow("命令执行", "bovini_ssh_exec",
                        "通过后台 exec 通道执行非交互命令并返回完整 stdout / stderr"),
                new CapabilityRow("交互终端", "bovini_terminal_read / bovini_terminal_send",
                        "读取可见终端屏幕与回滚缓冲区 / 向终端发指令（pressEnter=false 仅填草稿）"),
                new CapabilityRow("文件与编辑", "bovini_sftp_operation / bovini_open_remote_editor",
                        "执行 SFTP list/read/write/mkdir；直接在 BoviniShell GUI 中打开远程编辑器"),
                new CapabilityRow("监控与 Git", "bovini_get_metrics / bovini_git_status / bovini_git_diff",
                        "实时采集 CPU/内存/磁盘指标；查看本地 Git 工作区状态与 Diff 差异"),
                new CapabilityRow("只读资源", "bovini://sessions/active · terminal/current/screen · library/scripts · library/commands",
                        "直接读取活跃会话、当前终端屏幕、脚本库与常用命令库"),
                new CapabilityRow("内置提示词", "diagnose_active_server / explain_terminal_error",
                        "一键触发活跃服务器巡检与终端报错诊断")
        );
    }

    public static String buildTokenAndAuditTip(boolean english) {
        if (english) {
            return "Tip: Keep the Bearer Token in Codex's MCP config (~/.codex/config.toml) synchronized with Settings -> MCP Server. Once aligned, Codex invokes native MCP directly without retry delays, and each question aggregates cleanly into 1 audit card (double-click to jump to full daily logs).";
        }
        return "提示：请确保 Codex 的 MCP 配置（如 ~/.codex/config.toml）中的 Bearer Token 与「设置 -> MCP 服务」中最新 Token 一致；配好后 Codex 会直接走原生 MCP 协议，且单次提问会在右侧聚合为 1 条审计卡片，双击即可直达当天完整执行日志。";
    }

    /**
     * 生成完整 Markdown 格式的使用说明（供「复制全部说明」与单元测试校验）。
     */
    public static String buildFullGuideMarkdown(boolean english) {
        StringBuilder sb = new StringBuilder();
        sb.append(english ? "# BoviniShell MCP Usage Guide & Codex Prompt Templates\n\n"
                : "# BoviniShell MCP 使用说明与 Codex 提问模板\n\n");
        sb.append(buildOptimizationTips(english)).append("\n\n");

        sb.append(english ? "## 1. Codex AGENTS.md Global Rules\n\n```markdown\n"
                : "## 一、Codex 全局规范（写入 AGENTS.md）\n\n```markdown\n");
        sb.append(buildAgentsMdRule(english)).append("\n```\n\n");

        sb.append(english ? "## 2. Universal Structured Prompt Template\n\n```markdown\n"
                : "## 二、万能标准提问模板\n\n```markdown\n");
        sb.append(buildUniversalTemplate(english)).append("\n```\n\n");

        sb.append(english ? "## 3. Practical Scenario Templates\n\n"
                : "## 三、5 大高频实战场景模板\n\n");
        for (PromptTemplateItem item : getScenarioTemplates(english)) {
            sb.append("### ").append(item.title()).append("\n");
            if (item.description() != null && !item.description().isBlank()) {
                sb.append("> ").append(item.description()).append("\n\n");
            }
            sb.append("```markdown\n").append(item.template()).append("\n```\n\n");
        }

        sb.append(english ? "## 4. Registered MCP Capabilities\n\n| Category | Name | Core Purpose |\n| :--- | :--- | :--- |\n"
                : "## 四、已注册 MCP 能力速查\n\n| 类别 | 名称 | 核心用途 |\n| :--- | :--- | :--- |\n");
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
