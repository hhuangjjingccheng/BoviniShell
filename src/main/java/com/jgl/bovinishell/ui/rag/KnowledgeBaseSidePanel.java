package com.jgl.bovinishell.ui.rag;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.core.event.OpenLocalFileEvent;
import com.jgl.bovinishell.mcp.core.McpSessionBridge;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.rag.index.HybridRagQueryEngine;
import com.jgl.bovinishell.rag.ingest.MarkdownRunbookChunker;
import com.jgl.bovinishell.rag.model.KnowledgeChunk;
import com.jgl.bovinishell.rag.model.RagSearchHit;
import com.jgl.bovinishell.rag.model.RagSourceType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.MainWindow;
import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JViewport;
import javax.swing.ScrollPaneConstants;
import javax.swing.ScrollPaneLayout;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.text.View;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.RoundRectangle2D;
import java.beans.Beans;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 本地轻量混合检索运维知识库侧边抽屉面板 (KnowledgeBaseSidePanel)。
 * <p>
 * 支持中英文自然语言与精确报错码混合语义检索，标题与摘要跟随视口宽度实时自动换行，
 * 具备动作的卡片在右下方始终常驻展示「填入终端草稿」与「定位原文」快捷按钮。
 */
public class KnowledgeBaseSidePanel extends RoundedCardPanel implements ThemeRefreshable {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBaseSidePanel.class);

    /**
     * 运维知识与剧本统一检索的来源筛选维度。
     */
    public enum FilterScope {
        ALL(null, I18nKeys.OPS_HUB_FILTER_ALL),
        RUNBOOK(EnumSet.of(RagSourceType.RUNBOOK, RagSourceType.INCIDENT_LOG), I18nKeys.OPS_HUB_FILTER_RUNBOOK),
        PLAYBOOK(EnumSet.of(RagSourceType.PLAYBOOK), I18nKeys.OPS_HUB_FILTER_PLAYBOOK),
        SCRIPT(EnumSet.of(RagSourceType.SAVED_SCRIPT, RagSourceType.SAVED_COMMAND), I18nKeys.OPS_HUB_FILTER_SCRIPT);

        private final Set<RagSourceType> allowedTypes;
        private final String labelKey;

        FilterScope(Set<RagSourceType> allowedTypes, String labelKey) {
            this.allowedTypes = allowedTypes;
            this.labelKey = labelKey;
        }

        public Set<RagSourceType> getAllowedTypes() {
            return allowedTypes;
        }

        public String getLabelKey() {
            return labelKey;
        }
    }

    private JPanel headerPanel;
    private JLabel headerTitleLabel;
    private JButton reindexBtn;
    private JButton newRunbookBtn;
    private JButton openFolderBtn;
    private JTextField searchField;
    private JButton searchBtn;
    private JPanel filterBar;
    private final Map<FilterScope, JButton> filterButtons = new EnumMap<>(FilterScope.class);
    private FilterScope activeFilterScope = FilterScope.ALL;
    private boolean opsHubMode = false;
    private BiConsumer<String, Boolean> onOpenPlaybook;
    private Consumer<KnowledgeChunk> onConvertToPlaybook;
    private ScrollableListPanel resultsListPanel;
    private JScrollPane scrollPane;
    private WrappingTextArea statusFooterArea;

    public KnowledgeBaseSidePanel() {
        super(new BorderLayout());
        initComponents();
        if (!Beans.isDesignTime()) {
            initData();
            initEvents();
        }
    }

    private static Color resolvePrimaryTextColor() {
        Color fg = UIManager.getColor("Label.foreground");
        if (fg != null) {
            return fg;
        }
        return ThemeUtils.isDark() ? new Color(230, 234, 240) : new Color(30, 33, 38);
    }

    private static Color resolveSecondaryTextColor() {
        return ThemeUtils.isDark() ? new Color(165, 172, 184) : new Color(92, 99, 110);
    }

    private void initComponents() {
        setLayout(new BorderLayout());
        setPreferredSize(new Dimension(AppConstants.DEFAULT_RIGHT_PANEL_WIDTH, 0));

        // 1. 顶部对称对齐 Header（严格对齐 NotificationPanel / McpMonitorPanel 标题条规范，无左侧标题图标，右侧操作按钮严格垂直居中）
        headerPanel = new JPanel(new BorderLayout(6, 0));
        headerPanel.setOpaque(false);
        headerPanel.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        headerPanel.setBorder(ThemeUtils.createHeaderBorder());

        headerTitleLabel = new JLabel(I18nUtils.getString(I18nKeys.RAG_PANEL_TITLE));
        headerTitleLabel.setForeground(resolvePrimaryTextColor());
        headerTitleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        headerPanel.add(headerTitleLabel, BorderLayout.WEST);

        JPanel headerActions = new JPanel();
        headerActions.setLayout(new BoxLayout(headerActions, BoxLayout.X_AXIS));
        headerActions.setOpaque(false);

        reindexBtn = createHeaderIconButton(AppIcons.REFRESH, I18nKeys.RAG_BTN_REINDEX);
        newRunbookBtn = createHeaderIconButton(AppIcons.ADD_ROUNDED, I18nKeys.RAG_BTN_NEW_RUNBOOK);
        openFolderBtn = createHeaderIconButton(AppIcons.FOLDER, I18nKeys.RAG_BTN_OPEN_FOLDER);

        headerActions.add(reindexBtn);
        headerActions.add(Box.createHorizontalStrut(2));
        headerActions.add(newRunbookBtn);
        headerActions.add(Box.createHorizontalStrut(2));
        headerActions.add(openFolderBtn);
        headerPanel.add(headerActions, BorderLayout.EAST);
        add(headerPanel, BorderLayout.NORTH);

        // 2. 搜索栏 + 视口等宽自适应命中卡片流（参考 NotificationPanel：滚动容器满宽贴边，卡片边距内收至列表，悬浮滚动条贴右边界留 1px）
        JPanel centerContainer = new JPanel(new BorderLayout(0, 0));
        centerContainer.setOpaque(false);

        JPanel searchBar = new JPanel(new BorderLayout(4, 0));
        searchBar.setOpaque(false);
        searchBar.setBorder(new EmptyBorder(8, 10, 6, 10));
        searchField = new JTextField();
        searchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                I18nUtils.getString(I18nKeys.RAG_SEARCH_PLACEHOLDER));
        searchField.putClientProperty(FlatClientProperties.STYLE, "arc: 8;");
        searchBtn = new JButton(AppIcons.SEARCH.get(AppIcons.SIZE_SMALL));
        searchBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        searchBtn.setToolTipText(I18nUtils.getString(I18nKeys.RAG_BTN_SEARCH));
        searchBtn.setFocusable(false);
        searchBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        searchBar.add(searchField, BorderLayout.CENTER);
        searchBar.add(searchBtn, BorderLayout.EAST);

        // 统一工作台模式下的轻量来源筛选胶囊条（全部 / 知识 / 剧本 / 脚本）
        filterBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        filterBar.setOpaque(false);
        filterBar.setBorder(new EmptyBorder(0, 10, 6, 10));
        for (FilterScope scope : FilterScope.values()) {
            JButton pill = createFilterPillButton(scope);
            filterButtons.put(scope, pill);
            filterBar.add(pill);
        }
        filterBar.setVisible(false);
        updateFilterPillStyles();

        JPanel searchHeaderBox = new JPanel();
        searchHeaderBox.setLayout(new BoxLayout(searchHeaderBox, BoxLayout.Y_AXIS));
        searchHeaderBox.setOpaque(false);
        searchHeaderBox.add(searchBar);
        searchHeaderBox.add(filterBar);
        centerContainer.add(searchHeaderBox, BorderLayout.NORTH);

        resultsListPanel = new ScrollableListPanel();
        resultsListPanel.setLayout(new BoxLayout(resultsListPanel, BoxLayout.Y_AXIS));
        resultsListPanel.setOpaque(false);
        resultsListPanel.setBorder(new EmptyBorder(2, 10, 10, 10));

        scrollPane = new JScrollPane(resultsListPanel) {
            @Override
            public boolean isOptimizedDrawingEnabled() {
                return false;
            }

            @Override
            public void setLayout(LayoutManager layout) {
                super.setLayout(new OverlayScrollPaneLayout());
            }
        };
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.setLayout(new OverlayScrollPaneLayout());
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);

        // 视口宽度拖拽变化时即时重排所有自动换行卡片
        scrollPane.getViewport().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                resultsListPanel.revalidate();
                resultsListPanel.repaint();
            }
        });
        centerContainer.add(scrollPane, BorderLayout.CENTER);
        add(centerContainer, BorderLayout.CENTER);

        // 3. 底部索引规模状态栏（同样支持窄侧栏自动折行）
        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.setBorder(new EmptyBorder(4, 12, 8, 12));
        statusFooterArea = new WrappingTextArea(I18nUtils.getString(I18nKeys.RAG_STATUS_INDEXING));
        statusFooterArea.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        statusFooterArea.setForeground(resolveSecondaryTextColor());
        footer.add(statusFooterArea, BorderLayout.CENTER);
        add(footer, BorderLayout.SOUTH);
    }

    private void initData() {
        AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO).addWeakChangeListener(this, this::repaint);
        AppExecutors.executeVirtual(() -> {
            HybridRagQueryEngine engine = AppContext.getService(HybridRagQueryEngine.class);
            if (engine != null) {
                engine.ensureInitialized();
                int chunks = engine.getIndexedChunkCount();
                int docs = engine.getIndexedDocCount();
                List<RagSearchHit> initialHits = engine.search("linux jvm k8s", 5);
                SwingUtilities.invokeLater(() -> {
                    updateFooterStatusText(I18nUtils.getMessage(I18nKeys.RAG_STATUS_READY, chunks, docs));
                    renderHits(initialHits);
                });
            }
        });
    }

    private void initEvents() {
        searchField.addActionListener(e -> triggerSearch());
        searchBtn.addActionListener(e -> triggerSearch());

        reindexBtn.addActionListener(e -> {
            reindexBtn.setEnabled(false);
            updateFooterStatusText(I18nUtils.getString(I18nKeys.RAG_STATUS_INDEXING));
            HybridRagQueryEngine engine = AppContext.getService(HybridRagQueryEngine.class);
            if (engine != null) {
                engine.rebuildIndexAsync().thenAccept(chunks -> SwingUtilities.invokeLater(() -> {
                    reindexBtn.setEnabled(true);
                    updateFooterStatusText(I18nUtils.getMessage(
                            I18nKeys.RAG_STATUS_READY, chunks, engine.getIndexedDocCount()));
                    Window w = SwingUtilities.getWindowAncestor(this);
                    ToastUtils.showToast(w != null ? w : this, I18nUtils.getMessage(I18nKeys.RAG_TOAST_REINDEXED, chunks));
                    triggerSearch();
                }));
            } else {
                reindexBtn.setEnabled(true);
            }
        });

        newRunbookBtn.addActionListener(e -> handleCreateNewRunbook());

        openFolderBtn.addActionListener(e -> {
            HybridRagQueryEngine engine = AppContext.getService(HybridRagQueryEngine.class);
            if (engine != null) {
                File dir = engine.getRunbooksDir().toFile();
                if (!dir.exists()) {
                    dir.mkdirs();
                }
                if (Desktop.isDesktopSupported()) {
                    AppExecutors.executeVirtual(() -> {
                        try {
                            Desktop.getDesktop().open(dir);
                        } catch (Exception ex) {
                            SwingUtilities.invokeLater(() -> ToastUtils.showToast(this, dir.getAbsolutePath()));
                        }
                    });
                }
            }
        });

        EventBusManager.subscribeWeak(this, LocalDataSavedEvent.class, event -> {
            HybridRagQueryEngine engine = AppContext.getService(HybridRagQueryEngine.class);
            if (engine != null) {
                engine.rebuildIndexAsync().thenAccept(chunks -> SwingUtilities.invokeLater(() -> {
                    updateFooterStatusText(I18nUtils.getMessage(
                            I18nKeys.RAG_STATUS_READY, chunks, engine.getIndexedDocCount()));
                    if (opsHubMode) {
                        triggerSearch();
                    }
                }));
            }
        });
    }

    /**
     * 控制内部标题栏显隐（嵌入统一 {@code OpsHubSidePanel} 时由外层统一标题栏接管）。
     */
    public void setHeaderVisible(boolean visible) {
        if (headerPanel != null) {
            headerPanel.setVisible(visible);
        }
    }

    /**
     * 启用「运维知识与剧本统一工作台」联动模式：展示来源筛选胶囊，并为剧本/文档卡片注入双向联动动作。
     *
     * @param onOpenPlaybook      打开或执行指定剧本回调 {@code (playbookId, autoRun)}
     * @param onConvertToPlaybook 将知识片段/文档一键转为自动化剧本草稿回调
     */
    public void configureOpsHubMode(BiConsumer<String, Boolean> onOpenPlaybook,
                                    Consumer<KnowledgeChunk> onConvertToPlaybook) {
        this.opsHubMode = true;
        this.onOpenPlaybook = onOpenPlaybook;
        this.onConvertToPlaybook = onConvertToPlaybook;
        if (filterBar != null) {
            filterBar.setVisible(true);
        }
        updateFilterPillStyles();
        triggerSearch();
    }

    public FilterScope getActiveFilterScope() {
        return activeFilterScope;
    }

    public void setActiveFilterScope(FilterScope scope) {
        FilterScope next = scope != null ? scope : FilterScope.ALL;
        this.activeFilterScope = next;
        updateFilterPillStyles();
        triggerSearch();
    }

    public void triggerReindex() {
        if (reindexBtn != null) {
            reindexBtn.doClick();
        }
    }

    public void triggerNewRunbook() {
        handleCreateNewRunbook();
    }

    public void triggerOpenFolder() {
        if (openFolderBtn != null) {
            openFolderBtn.doClick();
        }
    }

    public void refreshSearch() {
        triggerSearch();
    }

    private JButton createFilterPillButton(FilterScope scope) {
        JButton btn = new JButton(I18nUtils.getString(scope.getLabelKey()));
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.putClientProperty(FlatClientProperties.STYLE, "arc: 10; margin: 2,8,2,8;");
        btn.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.addActionListener(e -> setActiveFilterScope(scope));
        return btn;
    }

    private void updateFilterPillStyles() {
        boolean dark = ThemeUtils.isDark();
        Color accent = ThemeUtils.getInfoColor();
        for (Map.Entry<FilterScope, JButton> entry : filterButtons.entrySet()) {
            boolean selected = entry.getKey() == activeFilterScope;
            JButton btn = entry.getValue();
            btn.setFont(FontUtils.getUIFont(selected ? Font.BOLD : Font.PLAIN, 11f));
            btn.setForeground(selected ? accent : resolveSecondaryTextColor());
            if (selected) {
                String bgHex = dark ? "#3574F02E" : "#3574F022";
                btn.putClientProperty(FlatClientProperties.STYLE, "arc: 10; margin: 2,8,2,8; background: " + bgHex + ";");
            } else {
                btn.putClientProperty(FlatClientProperties.STYLE, "arc: 10; margin: 2,8,2,8;");
            }
            btn.repaint();
        }
    }

    private void updateFooterStatusText(String text) {
        statusFooterArea.setText(text);
        statusFooterArea.revalidate();
        revalidate();
        repaint();
    }

    private void triggerSearch() {
        String q = searchField.getText().strip();
        FilterScope scope = this.activeFilterScope;
        AppExecutors.executeVirtual(() -> {
            HybridRagQueryEngine engine = AppContext.getService(HybridRagQueryEngine.class);
            if (engine == null) {
                return;
            }
            List<RagSearchHit> hits;
            if (q.isEmpty()) {
                if (scope == FilterScope.ALL) {
                    hits = engine.search("linux jvm k8s switch playbook", Set.of(), null, 8);
                    if (hits.isEmpty()) {
                        hits = engine.listBySourceTypes(null, 8);
                    }
                } else {
                    hits = engine.listBySourceTypes(scope.getAllowedTypes(), 12);
                }
            } else {
                hits = engine.search(q, Set.of(), scope.getAllowedTypes(), 8);
            }
            final List<RagSearchHit> resolvedHits = hits;
            SwingUtilities.invokeLater(() -> renderHits(resolvedHits));
        });
    }

    public void renderHits(List<RagSearchHit> hits) {
        resultsListPanel.removeAll();
        if (hits == null || hits.isEmpty()) {
            WrappingTextArea emptyArea = new WrappingTextArea(I18nUtils.getString(I18nKeys.RAG_STATUS_EMPTY));
            emptyArea.setAlignmentX(Component.LEFT_ALIGNMENT);
            emptyArea.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
            emptyArea.setForeground(resolveSecondaryTextColor());
            emptyArea.setBorder(new EmptyBorder(16, 6, 16, 6));
            resultsListPanel.add(emptyArea);
            resultsListPanel.add(Box.createVerticalGlue());
        } else {
            for (int i = 0; i < hits.size(); i++) {
                if (i > 0) {
                    resultsListPanel.add(Box.createVerticalStrut(8));
                }
                resultsListPanel.add(buildHitCard(hits.get(i)));
            }
            // 底部弹性胶水确保所有卡片紧凑贴顶，绝不被 BoxLayout 垂直拉伸出空白黑框
            resultsListPanel.add(Box.createVerticalGlue());
        }
        resultsListPanel.revalidate();
        resultsListPanel.repaint();
    }

    private JPanel buildHitCard(RagSearchHit hit) {
        KnowledgeChunk chunk = hit.chunk();
        JPanel card = new JPanel(new BorderLayout(0, 6)) {
            private boolean hovered = false;

            {
                addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseEntered(MouseEvent e) {
                        hovered = true;
                        repaint();
                    }

                    @Override
                    public void mouseExited(MouseEvent e) {
                        if (!contains(e.getPoint())) {
                            hovered = false;
                            repaint();
                        }
                    }
                });
            }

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
                    boolean dark = ThemeUtils.isDark();
                    Color fill = hovered
                            ? (dark ? new Color(255, 255, 255, 22) : new Color(0, 0, 0, 14))
                            : (dark ? new Color(255, 255, 255, 14) : new Color(0, 0, 0, 8));
                    g2.setColor(fill);
                    g2.fill(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, 8f, 8f));
                    g2.setColor(ThemeUtils.getGlassBorderColor());
                    g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, 8f, 8f));
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setOpaque(false);
        card.setBorder(new EmptyBorder(8, 10, 8, 10));

        String rawHeading = chunk.headingPath().isEmpty() ? chunk.title() : chunk.headingPath();
        String headingText = opsHubMode ? ("[" + resolveSourceBadgeLabel(chunk.sourceType()) + "] " + rawHeading) : rawHeading;
        WrappingTextArea titleArea = new WrappingTextArea(headingText);
        titleArea.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        titleArea.setForeground(resolvePrimaryTextColor());
        forwardWheelToScrollPane(titleArea);
        card.add(titleArea, BorderLayout.NORTH);

        WrappingTextArea snippetArea = new WrappingTextArea(hit.snippet());
        snippetArea.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        snippetArea.setForeground(resolveSecondaryTextColor());
        forwardWheelToScrollPane(snippetArea);
        card.add(snippetArea, BorderLayout.CENTER);

        JPanel actionsRow = new JPanel(new RightAlignedWrapLayout(6, 4));
        actionsRow.setOpaque(false);

        boolean isPlaybookChunk = chunk.sourceType() == RagSourceType.PLAYBOOK;
        if (isPlaybookChunk && onOpenPlaybook != null && !chunk.sourcePath().isBlank()) {
            String playbookId = chunk.sourcePath();
            JButton runPbBtn = createCardActionButton(
                    I18nUtils.getString(I18nKeys.OPS_HUB_BTN_RUN_PLAYBOOK),
                    AppIcons.PLAY
            );
            runPbBtn.addActionListener(e -> onOpenPlaybook.accept(playbookId, true));
            actionsRow.add(runPbBtn);

            JButton editPbBtn = createCardActionButton(
                    I18nUtils.getString(I18nKeys.OPS_HUB_BTN_EDIT_PLAYBOOK),
                    AppIcons.EDIT
            );
            editPbBtn.addActionListener(e -> onOpenPlaybook.accept(playbookId, false));
            actionsRow.add(editPbBtn);

            MouseAdapter dblClick = new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2) {
                        onOpenPlaybook.accept(playbookId, false);
                    }
                }
            };
            card.addMouseListener(dblClick);
            titleArea.addMouseListener(dblClick);
            snippetArea.addMouseListener(dblClick);
        } else {
            if (!chunk.suggestedCommand().isEmpty()) {
                String rawCmd = chunk.suggestedCommand();
                boolean isMultiline = MarkdownRunbookChunker.isMultilineCommand(rawCmd);
                int lineCount = rawCmd.split("\r?\n", -1).length;
                JButton draftBtn = createCardActionButton(
                        I18nUtils.getString(isMultiline ? I18nKeys.RAG_BTN_LOAD_EDITOR : I18nKeys.RAG_BTN_DRAFT_CMD),
                        isMultiline ? AppIcons.EDIT : AppIcons.SHELL_SOLID
                );
                if (isMultiline) {
                    draftBtn.setToolTipText(I18nUtils.getString(I18nKeys.RAG_TOAST_LOADED_EDITOR, String.valueOf(lineCount)));
                }
                draftBtn.addActionListener(e -> {
                    Optional<String> resolvedOpt = CommandPlaceholderResolver.promptAndResolve(
                            this, rawHeading, rawCmd);
                    if (resolvedOpt.isEmpty()) {
                        return;
                    }
                    String resolvedCmd = resolvedOpt.get();
                    if (MarkdownRunbookChunker.isMultilineCommand(resolvedCmd)) {
                        boolean loaded = loadIntoCommandEditor(chunk.title(), resolvedCmd);
                        if (loaded) {
                            int resolvedLines = resolvedCmd.split("\r?\n", -1).length;
                            ToastUtils.showToast(this, I18nUtils.getString(
                                    I18nKeys.RAG_TOAST_LOADED_EDITOR, String.valueOf(resolvedLines)));
                        } else {
                            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.COMMON_NO_ACTIVE_SESSION));
                        }
                        return;
                    }
                    // 单行命令：仅填入焦点终端草稿区（pressEnter=false 不自动回车），确保人工核对安全执行
                    McpSessionBridge bridge = AppContext.getService(McpSessionBridge.class);
                    TerminalTab activeTab = bridge != null ? bridge.resolveTab(null) : null;
                    if (activeTab != null && bridge.sendCommandToTab(activeTab, resolvedCmd, false)) {
                        ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.RAG_TOAST_DRAFTED));
                    } else {
                        ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.COMMON_NO_ACTIVE_SESSION));
                    }
                });
                actionsRow.add(draftBtn);
            }

            boolean hasSourceFile = !chunk.sourcePath().isEmpty() && new File(chunk.sourcePath()).isFile();
            if (onConvertToPlaybook != null && (!chunk.suggestedCommand().isEmpty() || hasSourceFile)) {
                JButton toPlaybookBtn = createCardActionButton(
                        I18nUtils.getString(I18nKeys.OPS_HUB_BTN_CONVERT_TO_PLAYBOOK),
                        AppIcons.PLAYBOOK
                );
                toPlaybookBtn.addActionListener(e -> onConvertToPlaybook.accept(chunk));
                actionsRow.add(toPlaybookBtn);
            }

            if (hasSourceFile) {
                JButton openSrcBtn = createCardActionButton(
                        I18nUtils.getString(I18nKeys.RAG_BTN_OPEN_SOURCE),
                        AppIcons.FILE_OUTLINE
                );
                openSrcBtn.addActionListener(e -> openSourceInEditor(chunk));
                actionsRow.add(openSrcBtn);

                MouseAdapter dblClick = new MouseAdapter() {
                    @Override
                    public void mouseClicked(MouseEvent e) {
                        if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2) {
                            openSourceInEditor(chunk);
                        }
                    }
                };
                card.addMouseListener(dblClick);
                titleArea.addMouseListener(dblClick);
                snippetArea.addMouseListener(dblClick);
            }
        }

        if (actionsRow.getComponentCount() > 0) {
            // 有动作按钮时收紧卡片底部留白至 4px（原 8px 的 1/2），使按钮下移更贴近底边
            card.setBorder(new EmptyBorder(8, 10, 4, 10));
            card.add(actionsRow, BorderLayout.SOUTH);
        }
        return card;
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

    private static JButton createCardActionButton(String text, AppIcons icon) {
        JButton btn = new JButton(text, icon.get(AppIcons.SIZE_TINY));
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        btn.setFont(FontUtils.getUIFont(Font.PLAIN, 10.5f));
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private void forwardWheelToScrollPane(Component child) {
        child.addMouseWheelListener((MouseWheelEvent e) -> {
            if (scrollPane != null) {
                scrollPane.dispatchEvent(SwingUtilities.convertMouseEvent(child, e, scrollPane));
            }
        });
    }

    private boolean loadIntoCommandEditor(String scriptTitle, String scriptContent) {
        try {
            McpSessionBridge bridge = AppContext.getService(McpSessionBridge.class);
            if (bridge != null && bridge.openCommandEditorWithDraft(scriptTitle, scriptContent)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        Window owner = SwingUtilities.getWindowAncestor(this);
        if (owner instanceof MainWindow mw) {
            return mw.openCommandEditorWithDraft(scriptTitle, scriptContent);
        }
        return false;
    }

    private void handleCreateNewRunbook() {
        NewRunbookDialog.showDialog(this).ifPresent(draft -> {
            HybridRagQueryEngine engine = AppContext.getService(HybridRagQueryEngine.class);
            if (engine == null) {
                return;
            }
            newRunbookBtn.setEnabled(false);
            String activeQuery = searchField.getText().strip();
            updateFooterStatusText(I18nUtils.getString(I18nKeys.RAG_STATUS_INDEXING));
            AppExecutors.executeVirtual(() -> {
                try {
                    Path created = engine.createRunbook(
                            draft.title(), draft.markdownBody(), draft.tags());
                    int chunks = engine.getIndexedChunkCount();
                    int docs = engine.getIndexedDocCount();
                    List<RagSearchHit> hits = engine.search(
                            activeQuery.isEmpty() ? draft.title() : activeQuery, 8);
                    SwingUtilities.invokeLater(() -> {
                        newRunbookBtn.setEnabled(true);
                        updateFooterStatusText(I18nUtils.getMessage(I18nKeys.RAG_STATUS_READY, chunks, docs));
                        renderHits(hits);
                        Window w = SwingUtilities.getWindowAncestor(this);
                        ToastUtils.showToast(w != null ? w : this,
                                I18nUtils.getMessage(I18nKeys.RAG_TOAST_CREATED, created.getFileName().toString()));
                        EventBusManager.post(new OpenLocalFileEvent(created.toFile(), this::rebuildIndexAndRefreshUi));
                    });
                } catch (Exception ex) {
                    log.warn("Failed to create runbook [{}]: {}", draft.title(), ex.getMessage());
                    SwingUtilities.invokeLater(() -> {
                        newRunbookBtn.setEnabled(true);
                        int chunks = engine.getIndexedChunkCount();
                        int docs = engine.getIndexedDocCount();
                        updateFooterStatusText(I18nUtils.getMessage(I18nKeys.RAG_STATUS_READY, chunks, docs));
                        Window w = SwingUtilities.getWindowAncestor(this);
                        ToastUtils.showToast(w != null ? w : this,
                                I18nUtils.getMessage(I18nKeys.RAG_TOAST_CREATE_FAILED, ex.getMessage()));
                    });
                }
            });
        });
    }

    private void rebuildIndexAndRefreshUi() {
        HybridRagQueryEngine engine = AppContext.getService(HybridRagQueryEngine.class);
        if (engine == null) {
            return;
        }
        engine.rebuildIndexAsync().thenAccept(chunks -> SwingUtilities.invokeLater(() -> {
            updateFooterStatusText(I18nUtils.getMessage(
                    I18nKeys.RAG_STATUS_READY, chunks, engine.getIndexedDocCount()));
            triggerSearch();
        }));
    }

    private void openSourceInEditor(KnowledgeChunk chunk) {
        File file = new File(chunk.sourcePath());
        if (file.isFile()) {
            EventBusManager.post(new OpenLocalFileEvent(
                    file, this::rebuildIndexAndRefreshUi, chunk.startLine(), chunk.endLine(), null, null, 1));
        }
    }

    JScrollPane getScrollPaneForTest() {
        return scrollPane;
    }

    JPanel getResultsListPanelForTest() {
        return resultsListPanel;
    }

    private static String resolveSourceBadgeLabel(RagSourceType type) {
        if (type == RagSourceType.PLAYBOOK) {
            return I18nUtils.getString(I18nKeys.OPS_HUB_BADGE_PLAYBOOK);
        }
        if (type == RagSourceType.SAVED_SCRIPT || type == RagSourceType.SAVED_COMMAND) {
            return I18nUtils.getString(I18nKeys.OPS_HUB_BADGE_SCRIPT);
        }
        return I18nUtils.getString(I18nKeys.OPS_HUB_BADGE_RUNBOOK);
    }

    @Override
    protected void paintComponent(Graphics g) {
        if (!isCardChromeEnabled()) {
            return;
        }
        super.paintComponent(g);
        AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO)
                .paintWallpaper(g, getWidth(), getHeight(), getArc(), ThemeUtils.isDark());
    }

    @Override
    public void refreshTheme() {
        headerTitleLabel.setForeground(resolvePrimaryTextColor());
        headerTitleLabel.setIcon(null);
        reindexBtn.setIcon(AppIcons.REFRESH.get(AppIcons.SIZE_SMALL));
        newRunbookBtn.setIcon(AppIcons.ADD_ROUNDED.get(AppIcons.SIZE_SMALL));
        openFolderBtn.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
        searchBtn.setIcon(AppIcons.SEARCH.get(AppIcons.SIZE_SMALL));
        statusFooterArea.setForeground(resolveSecondaryTextColor());
        updateFilterPillStyles();
        triggerSearch();
        revalidate();
        repaint();
    }

    /**
     * 强制 100% 跟随 JScrollPane 视口宽度的卡片列表面板，彻底消除横向滚动条与右侧按钮裁切。
     */
    private static final class ScrollableListPanel extends JPanel implements Scrollable {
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

    /**
     * 自底向上累加容器内边距并锚定至 {@link JViewport} 或面板根容器实时宽度，
     * 确保首次渲染以及侧边栏由宽拖窄 / 由窄拖宽时，单遍布局即可算出零误差折行高度。
     */
    static int resolveContentWidthFromRoot(Component comp) {
        int deducted = 0;
        int fallbackWidth = -1;
        Container curr = comp.getParent();
        while (curr != null) {
            if (curr instanceof JViewport) {
                if (curr.getWidth() > 0) {
                    return Math.max(40, curr.getWidth() - deducted);
                }
                break;
            }
            Insets in = curr.getInsets();
            deducted += in.left + in.right;
            if (curr instanceof KnowledgeBaseSidePanel && curr.getWidth() > 0) {
                return Math.max(40, curr.getWidth() - deducted);
            }
            if (curr.getWidth() > 0) {
                fallbackWidth = Math.max(40, curr.getWidth() - deducted);
            }
            curr = curr.getParent();
        }
        if (fallbackWidth > 0) {
            return fallbackWidth;
        }
        if (comp.getWidth() > 0) {
            return comp.getWidth();
        }
        return AppConstants.DEFAULT_RIGHT_PANEL_WIDTH - 44;
    }

    /**
     * 视口宽度感知型动态折行文本域：不修改自身 bounds，直接通过底层 {@link View} 精确测算指定宽度下的真实折行高度。
     */
    static final class WrappingTextArea extends JTextArea {
        WrappingTextArea(String text) {
            super(text);
            setLineWrap(true);
            setWrapStyleWord(true);
            setEditable(false);
            setFocusable(false);
            setOpaque(false);
            setMargin(new Insets(0, 0, 0, 0));
            setBorder(BorderFactory.createEmptyBorder());
        }

        @Override
        public Dimension getPreferredSize() {
            int availW = resolveContentWidthFromRoot(this);
            if (availW > 20 && getUI() != null) {
                Insets in = getInsets();
                int textW = Math.max(20, availW - in.left - in.right);
                View rootView = getUI().getRootView(this);
                rootView.setSize(textW, Float.MAX_VALUE);
                int textH = (int) Math.ceil(rootView.getPreferredSpan(View.Y_AXIS));
                return new Dimension(availW, Math.max(16, textH + in.top + in.bottom));
            }
            return super.getPreferredSize();
        }

        @Override
        public Dimension getMaximumSize() {
            Dimension pref = getPreferredSize();
            return new Dimension(Integer.MAX_VALUE, pref.height);
        }
    }

    /**
     * 右下角对齐且支持极窄视口自动折行的操作按钮栏布局器，保证卡片右下角按钮在任意侧边栏宽度下始终可见且绝不溢出。
     */
    private static final class RightAlignedWrapLayout implements LayoutManager {
        private final int hgap;
        private final int vgap;

        RightAlignedWrapLayout(int hgap, int vgap) {
            this.hgap = hgap;
            this.vgap = vgap;
        }

        @Override
        public void addLayoutComponent(String name, Component comp) {
        }

        @Override
        public void removeLayoutComponent(Component comp) {
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            int availW = resolveContainerWidth(parent);
            List<List<Component>> rows = partitionRows(parent, availW);
            Insets in = parent.getInsets();
            int totalH = in.top + in.bottom;
            for (int r = 0; r < rows.size(); r++) {
                if (r > 0) {
                    totalH += vgap;
                }
                int rowH = 0;
                for (Component c : rows.get(r)) {
                    rowH = Math.max(rowH, c.getPreferredSize().height);
                }
                totalH += rowH;
            }
            return new Dimension(Math.max(40, availW), totalH);
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return preferredLayoutSize(parent);
        }

        @Override
        public void layoutContainer(Container parent) {
            Insets in = parent.getInsets();
            int availW = Math.max(1, parent.getWidth() - in.left - in.right);
            List<List<Component>> rows = partitionRows(parent, availW);
            int y = in.top;
            for (int r = 0; r < rows.size(); r++) {
                if (r > 0) {
                    y += vgap;
                }
                List<Component> row = rows.get(r);
                int rowW = 0;
                int rowH = 0;
                for (int i = 0; i < row.size(); i++) {
                    Dimension d = row.get(i).getPreferredSize();
                    if (i > 0) {
                        rowW += hgap;
                    }
                    rowW += d.width;
                    rowH = Math.max(rowH, d.height);
                }
                int x = Math.max(in.left, parent.getWidth() - in.right - rowW);
                for (int i = 0; i < row.size(); i++) {
                    Component c = row.get(i);
                    Dimension d = c.getPreferredSize();
                    c.setBounds(x, y + (rowH - d.height) / 2, d.width, d.height);
                    x += d.width + hgap;
                }
                y += rowH;
            }
        }

        private List<List<Component>> partitionRows(Container parent, int maxRowWidth) {
            List<List<Component>> rows = new ArrayList<>();
            List<Component> currentRow = new ArrayList<>();
            int currentW = 0;
            int count = parent.getComponentCount();
            for (int i = 0; i < count; i++) {
                Component c = parent.getComponent(i);
                if (!c.isVisible()) {
                    continue;
                }
                Dimension d = c.getPreferredSize();
                int nextW = currentRow.isEmpty() ? d.width : currentW + hgap + d.width;
                if (!currentRow.isEmpty() && nextW > maxRowWidth) {
                    rows.add(currentRow);
                    currentRow = new ArrayList<>();
                    currentRow.add(c);
                    currentW = d.width;
                } else {
                    currentRow.add(c);
                    currentW = nextW;
                }
            }
            if (!currentRow.isEmpty()) {
                rows.add(currentRow);
            }
            return rows;
        }

        private static int resolveContainerWidth(Container parent) {
            Insets ownIn = parent.getInsets();
            int baseW = resolveContentWidthFromRoot(parent);
            return Math.max(40, baseW - ownIn.left - ownIn.right);
        }
    }

    /**
     * 与 NotificationPanel 完全一致的悬浮贴边滚动条布局：
     * 视口保持完整宽度（不因滚动条显隐导致卡片宽度抖动），垂直滚动条悬浮贴合右侧边缘（留 1px）。
     */
    private static final class OverlayScrollPaneLayout extends ScrollPaneLayout {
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
                } catch (Exception ex) {
                    log.trace("调整知识库滚动条 Z-Order 异常: {}", ex.getMessage());
                }
            }
        }
    }
}
