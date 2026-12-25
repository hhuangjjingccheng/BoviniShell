package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.playbook.Playbook;
import com.jgl.bovinishell.playbook.RunbookPlaybookBridge;
import com.jgl.bovinishell.rag.model.KnowledgeChunk;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.ui.rag.KnowledgeBaseSidePanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonModel;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.geom.RoundRectangle2D;

/**
 * 运维知识与自动化剧本融合工作台 (OpsHubSidePanel)。
 * <p>
 * 将原先分散的两个右侧抽屉（{@link KnowledgeBaseSidePanel} 与 {@link PlaybookPanel}）合二为一：
 * <ul>
 *   <li>顶部 30px 统一对齐标题栏内置紧凑 Segmented 切换器（知识检索 | 剧本编排）与上下文快捷图标；</li>
 *   <li>统一检索视图支持同时搜索 Runbook 文档、自动化 Playbook 剧本与常用脚本，支持卡片级「执行剧本 / 编辑 / 转为剧本」；</li>
 *   <li>剧本编排视图支持一键「沉淀为知识文档」，形成「查知识 -> 跑剧本 -> 沉淀知识」完整 SRE 闭环。</li>
 * </ul>
 */
public class OpsHubSidePanel extends RoundedCardPanel implements ThemeRefreshable {

    public static final String TAB_KNOWLEDGE = "knowledge";
    public static final String TAB_PLAYBOOK = "playbook";

    private final PlaybookPanel playbookPanel;
    private final KnowledgeBaseSidePanel knowledgeBaseSidePanel;

    private OpsHubHeaderTabButton knowledgeTabBtn;
    private OpsHubHeaderTabButton playbookTabBtn;
    private JPanel knowledgeActionsBox;
    private JButton reindexBtn;
    private JButton newRunbookBtn;
    private JButton openFolderBtn;
    private CardLayout contentCardLayout;
    private JPanel contentDeck;
    private String activeTab = TAB_KNOWLEDGE;

    public OpsHubSidePanel() {
        this(null, new PlaybookPanel(), new KnowledgeBaseSidePanel());
    }

    public OpsHubSidePanel(MainWindow mainWindow,
                           PlaybookPanel playbookPanel,
                           KnowledgeBaseSidePanel knowledgeBaseSidePanel) {
        super(new BorderLayout());
        this.playbookPanel = playbookPanel != null ? playbookPanel : new PlaybookPanel(mainWindow, null, null);
        this.knowledgeBaseSidePanel = knowledgeBaseSidePanel != null ? knowledgeBaseSidePanel : new KnowledgeBaseSidePanel();
        initComponents();
        initInteractions();
    }

    private void initComponents() {
        setPreferredSize(new Dimension(AppConstants.DEFAULT_RIGHT_PANEL_WIDTH, 0));
        setMinimumSize(new Dimension(280, 0));

        // 嵌入组合模式：关闭子面板独立圆角底框与重复顶栏，由本外层卡片统一呈现
        knowledgeBaseSidePanel.setCardChromeEnabled(false);
        knowledgeBaseSidePanel.setHeaderVisible(false);
        playbookPanel.setCardChromeEnabled(false);
        playbookPanel.setHeaderVisible(false);

        // 1. 顶部 30px 统一标题栏（严格对齐 McpMonitorPanel「MCP 服务」12.5f 字号、左对齐基线与 28px 净内容区绝对垂直居中）
        JPanel headerPanel = new JPanel(new BorderLayout(6, 0));
        headerPanel.setOpaque(false);
        headerPanel.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        headerPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, ThemeUtils.getHeaderHeight()));
        headerPanel.setBorder(ThemeUtils.createHeaderBorder());

        JPanel tabStrip = new JPanel();
        tabStrip.setLayout(new BoxLayout(tabStrip, BoxLayout.X_AXIS));
        tabStrip.setOpaque(false);
        knowledgeTabBtn = new OpsHubHeaderTabButton(I18nUtils.getString(I18nKeys.OPS_HUB_TAB_KNOWLEDGE));
        playbookTabBtn = new OpsHubHeaderTabButton(I18nUtils.getString(I18nKeys.OPS_HUB_TAB_PLAYBOOK));
        tabStrip.add(knowledgeTabBtn);
        tabStrip.add(Box.createHorizontalStrut(12));
        tabStrip.add(playbookTabBtn);
        headerPanel.add(tabStrip, BorderLayout.WEST);

        knowledgeActionsBox = new JPanel();
        knowledgeActionsBox.setLayout(new BoxLayout(knowledgeActionsBox, BoxLayout.X_AXIS));
        knowledgeActionsBox.setOpaque(false);

        reindexBtn = createHeaderIconButton(AppIcons.REFRESH, I18nKeys.RAG_BTN_REINDEX);
        newRunbookBtn = createHeaderIconButton(AppIcons.ADD_ROUNDED, I18nKeys.RAG_BTN_NEW_RUNBOOK);
        openFolderBtn = createHeaderIconButton(AppIcons.FOLDER, I18nKeys.RAG_BTN_OPEN_FOLDER);
        knowledgeActionsBox.add(reindexBtn);
        knowledgeActionsBox.add(Box.createHorizontalStrut(2));
        knowledgeActionsBox.add(newRunbookBtn);
        knowledgeActionsBox.add(Box.createHorizontalStrut(2));
        knowledgeActionsBox.add(openFolderBtn);
        headerPanel.add(knowledgeActionsBox, BorderLayout.EAST);

        add(headerPanel, BorderLayout.NORTH);

        // 2. 中部卡片切换区
        contentCardLayout = new CardLayout();
        contentDeck = new JPanel(contentCardLayout);
        contentDeck.setOpaque(false);
        contentDeck.add(knowledgeBaseSidePanel, TAB_KNOWLEDGE);
        contentDeck.add(playbookPanel, TAB_PLAYBOOK);
        add(contentDeck, BorderLayout.CENTER);

        showKnowledgeTab();
    }

    private void initInteractions() {
        AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO).addWeakChangeListener(this, this::repaint);

        knowledgeTabBtn.addActionListener(e -> showKnowledgeTab());
        playbookTabBtn.addActionListener(e -> showPlaybookTab());

        reindexBtn.addActionListener(e -> knowledgeBaseSidePanel.triggerReindex());
        newRunbookBtn.addActionListener(e -> knowledgeBaseSidePanel.triggerNewRunbook());
        openFolderBtn.addActionListener(e -> knowledgeBaseSidePanel.triggerOpenFolder());

        // 双向联动绑定：检索卡片 -> 剧本执行/编辑/转化；剧本导出 -> 刷新检索视图
        knowledgeBaseSidePanel.configureOpsHubMode(this::openPlaybook, this::convertChunkToPlaybook);
        playbookPanel.setOnExportedRunbook(path -> knowledgeBaseSidePanel.refreshSearch());
    }

    public void showKnowledgeTab() {
        this.activeTab = TAB_KNOWLEDGE;
        contentCardLayout.show(contentDeck, TAB_KNOWLEDGE);
        if (knowledgeActionsBox != null) {
            knowledgeActionsBox.setVisible(true);
        }
        updateSegmentStyles();
        revalidate();
        repaint();
    }

    public void showPlaybookTab() {
        this.activeTab = TAB_PLAYBOOK;
        contentCardLayout.show(contentDeck, TAB_PLAYBOOK);
        if (knowledgeActionsBox != null) {
            knowledgeActionsBox.setVisible(false);
        }
        updateSegmentStyles();
        revalidate();
        repaint();
    }

    public String getActiveTab() {
        return activeTab;
    }

    public boolean isKnowledgeTabActive() {
        return TAB_KNOWLEDGE.equals(activeTab);
    }

    public boolean isPlaybookTabActive() {
        return TAB_PLAYBOOK.equals(activeTab);
    }

    /**
     * 从知识检索卡片直接跳转至指定剧本，并按需立即触发执行。
     */
    public void openPlaybook(String playbookId, boolean autoRun) {
        Runnable task = () -> {
            showPlaybookTab();
            if (autoRun) {
                playbookPanel.openAndRunPlaybookById(playbookId);
            } else {
                playbookPanel.selectPlaybookById(playbookId);
            }
        };
        if (SwingUtilities.isEventDispatchThread()) {
            task.run();
        } else {
            SwingUtilities.invokeLater(task);
        }
    }

    /**
     * 将知识手册片段一键转换为可执行自动化剧本草稿并切换至剧本编排视图。
     */
    public void convertChunkToPlaybook(KnowledgeChunk chunk) {
        if (chunk == null) {
            return;
        }
        AppExecutors.executeVirtual(() -> {
            Playbook draft = RunbookPlaybookBridge.fromKnowledgeChunk(chunk);
            SwingUtilities.invokeLater(() -> {
                if (draft.getSteps().isEmpty()) {
                    Window w = SwingUtilities.getWindowAncestor(this);
                    ToastUtils.showToast(w != null ? w : this, I18nUtils.getString(I18nKeys.OPS_HUB_TOAST_CONVERT_EMPTY));
                    return;
                }
                playbookPanel.importDraftPlaybook(draft);
                showPlaybookTab();
                Window w = SwingUtilities.getWindowAncestor(this);
                ToastUtils.showToast(w != null ? w : this, I18nUtils.getMessage(
                        I18nKeys.OPS_HUB_TOAST_CONVERTED_PLAYBOOK, draft.getName(), draft.getSteps().size()));
            });
        });
    }

    public PlaybookPanel getPlaybookPanel() {
        return playbookPanel;
    }

    public KnowledgeBaseSidePanel getKnowledgeBaseSidePanel() {
        return knowledgeBaseSidePanel;
    }

    public JButton getKnowledgeTabBtn() {
        return knowledgeTabBtn;
    }

    public JButton getPlaybookTabBtn() {
        return playbookTabBtn;
    }

    private static JButton createHeaderIconButton(AppIcons icon, String tooltipKey) {
        JButton btn = new JButton(icon.get(AppIcons.SIZE_SMALL));
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 0,0,0,0;");
        btn.setToolTipText(I18nUtils.getString(tooltipKey));
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setAlignmentY(Component.CENTER_ALIGNMENT);
        Dimension size = new Dimension(22, 22);
        btn.setPreferredSize(size);
        btn.setMinimumSize(size);
        btn.setMaximumSize(size);
        return btn;
    }

    private void updateSegmentStyles() {
        boolean dark = ThemeUtils.isDark();
        Color activeFg = UIManager.getColor("Label.foreground");
        if (activeFg == null) {
            activeFg = dark ? new Color(230, 234, 240) : new Color(30, 33, 38);
        }
        Color inactiveFg = dark ? new Color(150, 158, 170) : new Color(102, 110, 122);

        if (knowledgeTabBtn != null) {
            knowledgeTabBtn.setActiveState(isKnowledgeTabActive(), activeFg, inactiveFg);
        }
        if (playbookTabBtn != null) {
            playbookTabBtn.setActiveState(isPlaybookTabActive(), activeFg, inactiveFg);
        }
    }

    /**
     * 对标 IntelliJ IDEA New UI 工具窗口顶栏标签与 {@code McpMonitorPanel}「MCP 服务」标题规格：
     * 使用严格一致的 {@code 12.5f} 字号、零冗余左侧留白，并在 {@code 28px} 标题净高内像素级垂直居中；
     * 激活态在底边绘制 2px 圆角主题强调条，悬停时呈现轻量圆角微亮背景。
     */
    private static final class OpsHubHeaderTabButton extends JButton {
        private static final float HEADER_FONT_SIZE = 12.5f;
        private static final int HEADER_NET_HEIGHT = 28;
        private boolean active = false;

        OpsHubHeaderTabButton(String label) {
            super(label);
            setFont(FontUtils.getUIFont(Font.BOLD, HEADER_FONT_SIZE));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setOpaque(false);
            setFocusable(false);
            setMargin(new Insets(0, 0, 0, 0));
            setHorizontalAlignment(SwingConstants.CENTER);
            setVerticalAlignment(SwingConstants.CENTER);
            setVerticalTextPosition(SwingConstants.CENTER);
            setAlignmentY(Component.CENTER_ALIGNMENT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        void setActiveState(boolean active, Color activeFg, Color inactiveFg) {
            this.active = active;
            setFont(FontUtils.getUIFont(active ? Font.BOLD : Font.PLAIN, HEADER_FONT_SIZE));
            setForeground(active ? activeFg : inactiveFg);
            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            Font boldFont = FontUtils.getUIFont(Font.BOLD, HEADER_FONT_SIZE);
            FontMetrics fm = getFontMetrics(boldFont);
            String text = getText() != null ? getText() : "";
            int textW = fm.stringWidth(text);
            return new Dimension(textW + 6, HEADER_NET_HEIGHT);
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                ButtonModel m = getModel();
                boolean dark = ThemeUtils.isDark();
                if (m.isRollover() || (m.isArmed() && m.isPressed())) {
                    Color hoverBg = dark ? new Color(255, 255, 255, 18) : new Color(0, 0, 0, 12);
                    g2.setColor(hoverBg);
                    g2.fill(new RoundRectangle2D.Float(0f, 3f, w, Math.max(1f, h - 6f), 6f, 6f));
                }
                if (active) {
                    g2.setColor(ThemeUtils.getInfoColor());
                    g2.fill(new RoundRectangle2D.Float(3f, h - 2.5f, Math.max(1f, w - 6f), 2f, 2f, 2f));
                }
                String text = getText();
                if (text != null && !text.isEmpty()) {
                    g2.setFont(getFont());
                    g2.setColor(getForeground());
                    FontMetrics fm = g2.getFontMetrics();
                    int tx = (w - fm.stringWidth(text)) / 2;
                    int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                    g2.drawString(text, tx, ty);
                }
            } finally {
                g2.dispose();
            }
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO)
                .paintWallpaper(g, getWidth(), getHeight(), getArc(), ThemeUtils.isDark());
    }

    @Override
    public void refreshTheme() {
        updateSegmentStyles();
        if (reindexBtn != null) {
            reindexBtn.setIcon(AppIcons.REFRESH.get(AppIcons.SIZE_SMALL));
        }
        if (newRunbookBtn != null) {
            newRunbookBtn.setIcon(AppIcons.ADD_ROUNDED.get(AppIcons.SIZE_SMALL));
        }
        if (openFolderBtn != null) {
            openFolderBtn.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
        }
        knowledgeBaseSidePanel.refreshTheme();
        playbookPanel.refreshTheme();
        revalidate();
        repaint();
    }
}
