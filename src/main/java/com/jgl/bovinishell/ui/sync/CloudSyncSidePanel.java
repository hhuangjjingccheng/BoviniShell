package com.jgl.bovinishell.ui.sync;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.core.event.CloudSyncStateEvent;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.core.event.OpenLocalFileEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType;
import com.jgl.bovinishell.sync.CloudSyncService;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitChangeStatus;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitCommitRecord;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitFileChange;
import com.jgl.bovinishell.sync.model.SyncResult;
import com.jgl.bovinishell.sync.model.SyncResult.ActionType;
import com.jgl.bovinishell.sync.model.SyncStatus;
import com.jgl.bovinishell.sync.snapshot.SyncSnapshotAssembler;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.MainWindow;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.ui.dialog.GitDiffDialog;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.datatransfer.StringSelection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.beans.Beans;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * 1:1 复刻 IntelliJ IDEA {@code Commit} 工具窗口的左侧 Git 提交与云端同步工作区 (CloudSyncSidePanel)。
 * <p>
 * 核心交互与视觉结构：
 * <ul>
 *   <li>顶部工具栏：{@code Commit} 标题 + 刷新变更 ({@code git status})、回滚 ({@code Rollback})、查看双栏差异 ({@code Show Diff})、打开底部 {@code Git Log}、同步设置 ({@code Configure})；</li>
 *   <li>状态卡片：实时显示当前 Git 分支、仓库同步状态指示灯与版本信息；</li>
 *   <li>中部上区：{@code ☑ Changes N files} 勾选文件列表，按 IDEA VCS 标准配色高亮状态（Modified 蓝、Added 绿、Deleted 灰/红），双击任意文件直接弹出双栏行级 Diff 对比窗口；</li>
 *   <li>中部下区：{@code ☐ Amend} + {@code last commit ▾} 历史消息下拉 + 多行 {@code Commit Message} 编辑器（支持 {@code ⌘+Enter} 快捷提交）；</li>
 *   <li>底部操作区：严格对称排布的 {@code Commit} / {@code Commit and Push…} 双按钮与 {@code Pull / 智能同步} 主按钮。</li>
 * </ul>
 */
public class CloudSyncSidePanel extends RoundedCardPanel {
    private static final int SIDE_PADDING = 10;
    private static final int INNER_CARD_ARC = 8;
    private static final int PRIMARY_BTN_HEIGHT = 30;
    private static final int SECONDARY_BTN_HEIGHT = 28;
    private static final int CHANGE_ROW_HEIGHT = 28;
    private static final int CHILD_ROW_INDENT = 40; // 对齐 IDEA VCS 树形缩进规范：子项复选框对齐父级 Changes 标题文本起始列
    private static final int STATUS_DOT_SIZE = 8;
    private static final Logger log = LoggerFactory.getLogger(CloudSyncSidePanel.class);

    private final MainWindow mainWindow;
    private final GitEnvironmentService fallbackGitService = new GitEnvironmentService();

    // 顶部栏
    private JLabel titleLabel;
    private JButton refreshBtn;
    private JButton configureBtn = new JButton();

    // 中部 Changes 列表区
    private JSplitPane centerSplit;
    private JPanel changesPane;
    private JPanel headerRow;
    private JButton collapseToggleBtn;
    private JCheckBox masterChangesCheckBox;
    private JLabel changesTitleLabel;
    private JLabel changesCountLabel;
    private ViewportWidthListPanel changesListPanel;
    private JScrollPane changesScrollPane;
    private boolean changesCollapsed = false;

    // 中部 Commit Message 编辑区
    private JCheckBox amendCheckBox;
    private JButton lastCommitBtn;
    private JTextArea commitMessageArea;

    // 底部对称操作按钮区（保留原有 getter 契约并 100% 满足像素级对称边距断言）
    private JPanel subBtnRow;
    private JButton pullBtn; // 对应 IDEA 左按钮 "Commit"
    private JButton pushBtn; // 对应 IDEA 右按钮 "Commit and Push..."
    private JButton smartSyncBtn; // 对应全宽 "Pull / 智能同步"

    // 内部状态
    private final List<GitFileChange> currentChanges = new ArrayList<>();
    private final Set<String> checkedPaths = new LinkedHashSet<>();
    private String selectedHighlightPath = null;
    private boolean updatingMasterCheck = false;

    /**
     * 设计时无参构造函数（专供可视化设计器与独立测试使用）。
     */
    public CloudSyncSidePanel() {
        this(null);
    }

    /**
     * 构造绑定主窗口上下文的左侧 Git Commit 抽屉面板。
     *
     * @param mainWindow 所属主窗口（可为空）
     */
    public CloudSyncSidePanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        initComponents();
        if (!Beans.isDesignTime()) {
            initEvents();
            refreshPanelState();
            DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.EXPLORER);
            AreaWallpaperRenderer.forArea(AreaType.EXPLORER).addChangeListener(() -> {
                DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.EXPLORER);
                repaint();
            });
        }
    }

    private void initComponents() {
        setLayout(new BorderLayout());

        // ==================== 1. 顶部标题与动作工具栏 ====================
        JPanel topHeader = new JPanel(new BorderLayout(4, 0));
        topHeader.setOpaque(false);
        topHeader.setPreferredSize(new Dimension(0, ThemeUtils.getHeaderHeight()));
        topHeader.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ThemeUtils.getHeaderSeparatorColor()),
                BorderFactory.createEmptyBorder(0, SIDE_PADDING, 0, SIDE_PADDING)
        ));

        JPanel leftHeader = new JPanel(new GridBagLayout());
        leftHeader.setOpaque(false);
        GridBagConstraints gbcLeft = new GridBagConstraints();
        gbcLeft.gridx = 0;
        gbcLeft.gridy = 0;
        gbcLeft.anchor = GridBagConstraints.CENTER;

        titleLabel = new JLabel("Commit");
        titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        leftHeader.add(titleLabel, gbcLeft);
        topHeader.add(leftHeader, BorderLayout.WEST);

        JPanel rightHeader = new JPanel(new GridBagLayout());
        rightHeader.setOpaque(false);

        refreshBtn = createHeaderIconButton(AppIcons.REFRESH, "Refresh (⌘R)");
        refreshBtn.addActionListener(e -> syncWorkingTreeAndReloadChangesAsync());
        GridBagConstraints gbcRight = new GridBagConstraints();
        gbcRight.gridx = 0;
        gbcRight.gridy = 0;
        gbcRight.anchor = GridBagConstraints.CENTER;
        rightHeader.add(refreshBtn, gbcRight);
        topHeader.add(rightHeader, BorderLayout.EAST);
        add(topHeader, BorderLayout.NORTH);

        // ==================== 2. 中部上下分栏（Changes 树 + Commit Message 编辑器） ====================
        JPanel changesPane = buildChangesSectionPanel();
        JPanel commitMsgPane = buildCommitMessageSectionPanel();

        JSplitPane centerSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, changesPane, commitMsgPane);
        this.centerSplit = centerSplit;
        centerSplit.setOpaque(false);
        centerSplit.setBorder(BorderFactory.createEmptyBorder());
        centerSplit.setDividerSize(5);
        centerSplit.setContinuousLayout(true);
        centerSplit.setResizeWeight(0.62);
        centerSplit.putClientProperty("JSplitPane.style", "plain");
        centerSplit.putClientProperty("JSplitPane.gripDotCount", 0);
        centerSplit.setUI(new BasicSplitPaneUI() {
            @Override
            public BasicSplitPaneDivider createDefaultDivider() {
                BasicSplitPaneDivider divider = new BasicSplitPaneDivider(this) {
                    @Override
                    public void paint(Graphics g) {
                        g.setColor(ThemeUtils.getHeaderSeparatorColor());
                        int y = getHeight() / 2;
                        g.drawLine(0, y, getWidth(), y);
                    }
                };
                divider.setBorder(BorderFactory.createEmptyBorder());
                return divider;
            }
        });
        add(centerSplit, BorderLayout.CENTER);

        // ==================== 4. 底部对称操作按钮区 ====================
        JPanel bottomControlSection = new JPanel(new GridBagLayout());
        bottomControlSection.setOpaque(false);
        bottomControlSection.setBorder(new EmptyBorder(6, SIDE_PADDING, 10, SIDE_PADDING));

        // 4.1 双列等宽 IDEA 提交按钮行：Commit | Commit and Push...
        subBtnRow = new JPanel(new GridLayout(1, 2, 8, 0));
        subBtnRow.setOpaque(false);

        pullBtn = new JButton("Commit");
        pullBtn.putClientProperty("JButton.buttonType", "default");
        pullBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6; focusWidth: 0; innerFocusWidth: 0;");
        pullBtn.setBackground(ThemeUtils.getInfoColor());
        pullBtn.setForeground(Color.WHITE);
        pullBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        pullBtn.setFocusable(false);
        pullBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        pullBtn.setToolTipText("Commit Checked Changes Locally (⌘+Enter)");
        pullBtn.setPreferredSize(new Dimension(0, SECONDARY_BTN_HEIGHT));
        pullBtn.setMinimumSize(new Dimension(0, SECONDARY_BTN_HEIGHT));

        pushBtn = new JButton("Commit and Push…");
        pushBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6; focusWidth: 0; innerFocusWidth: 0;");
        pushBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        pushBtn.setFocusable(false);
        pushBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        pushBtn.setToolTipText("Commit Checked Changes and Push to Remote");
        pushBtn.setPreferredSize(new Dimension(0, SECONDARY_BTN_HEIGHT));
        pushBtn.setMinimumSize(new Dimension(0, SECONDARY_BTN_HEIGHT));

        subBtnRow.add(pullBtn);
        subBtnRow.add(pushBtn);

        GridBagConstraints gbcSub = createFullWidthGbc(0, new Insets(0, 0, 6, 0));
        bottomControlSection.add(subBtnRow, gbcSub);

        // 4.2 全宽 Pull / 智能同步按钮
        Color fg = UIManager.getColor("Button.foreground");
        smartSyncBtn = new JButton(
                "Pull / " + I18nUtils.getString(I18nKeys.CLOUD_SYNC_BTN_SMART_SYNC),
                AppIcons.REFRESH.get(AppIcons.SIZE_SMALL, fg)
        );
        smartSyncBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,8,2,8; focusWidth: 0; innerFocusWidth: 0;");
        smartSyncBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        smartSyncBtn.setFocusable(false);
        smartSyncBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        smartSyncBtn.setPreferredSize(new Dimension(0, PRIMARY_BTN_HEIGHT));
        smartSyncBtn.setMinimumSize(new Dimension(0, PRIMARY_BTN_HEIGHT));

        GridBagConstraints gbcPrimary = createFullWidthGbc(1, new Insets(0, 0, 0, 0));
        bottomControlSection.add(smartSyncBtn, gbcPrimary);

        add(bottomControlSection, BorderLayout.SOUTH);
    }

    private JPanel buildChangesSectionPanel() {
        changesPane = new JPanel(new BorderLayout(0, 2));
        changesPane.setOpaque(false);
        changesPane.setMinimumSize(new Dimension(0, 110));

        // IDEA 风格 "∨ ☑ Changes  N files" 标题栏（可点击折叠/展开）
        headerRow = new JPanel(new BorderLayout(6, 0)) {
            @Override
            protected void paintComponent(Graphics g) {
                boolean isSelected = "CHANGES_HEADER".equals(selectedHighlightPath);
                boolean isHovered = Boolean.TRUE.equals(getClientProperty("headerHovered"));
                if (isSelected || isHovered) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        if (isSelected) {
                            g2.setColor(ThemeUtils.isDark() ? new Color(45, 90, 150, 95) : new Color(53, 116, 240, 45));
                        } else {
                            g2.setColor(ThemeUtils.isDark() ? new Color(255, 255, 255, 14) : new Color(0, 0, 0, 12));
                        }
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                    } finally {
                        g2.dispose();
                    }
                }
                super.paintComponent(g);
            }
        };
        headerRow.setOpaque(false);
        headerRow.setPreferredSize(new Dimension(0, CHANGE_ROW_HEIGHT));
        headerRow.setBorder(new EmptyBorder(0, 0, 0, 4));
        headerRow.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JPanel leftCheckGroup = new JPanel(new GridBagLayout());
        leftCheckGroup.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.CENTER;

        collapseToggleBtn = new JButton(AppIcons.ARROW.getRotated(90, 14));
        collapseToggleBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        collapseToggleBtn.setContentAreaFilled(false);
        collapseToggleBtn.setBorderPainted(false);
        collapseToggleBtn.setFocusPainted(false);
        collapseToggleBtn.setOpaque(false);
        collapseToggleBtn.setFocusable(false);
        collapseToggleBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        collapseToggleBtn.setMargin(new Insets(0, 0, 0, 0));
        collapseToggleBtn.setBorder(BorderFactory.createEmptyBorder());
        collapseToggleBtn.setPreferredSize(new Dimension(14, 14));
        collapseToggleBtn.setToolTipText("折叠/展开变更列表");
        collapseToggleBtn.addActionListener(e -> {
            toggleChangesCollapsed();
            if (headerRow != null) {
                headerRow.putClientProperty("headerHovered", Boolean.FALSE);
                headerRow.repaint();
            }
        });
        gbc.insets = new Insets(0, 0, 0, 0);
        leftCheckGroup.add(collapseToggleBtn, gbc);

        masterChangesCheckBox = new JCheckBox("", true);
        masterChangesCheckBox.setOpaque(false);
        masterChangesCheckBox.setFocusable(false);
        masterChangesCheckBox.setMargin(new Insets(0, 0, 0, 0));
        masterChangesCheckBox.setBorder(new EmptyBorder(0, 5, 0, 5));
        masterChangesCheckBox.setToolTipText("全部暂存 / 取消暂存");
        gbc.insets = new Insets(0, 0, 0, 0);
        leftCheckGroup.add(masterChangesCheckBox, gbc);

        changesTitleLabel = new JLabel("Changes");
        changesTitleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        gbc.insets = new Insets(0, 0, 0, 0);
        leftCheckGroup.add(changesTitleLabel, gbc);

        changesCountLabel = new JLabel("0 files");
        changesCountLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        changesCountLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        changesCountLabel.setBorder(new EmptyBorder(0, 5, 0, 0));
        gbc.insets = new Insets(0, 0, 0, 0);
        leftCheckGroup.add(changesCountLabel, gbc);

        headerRow.add(leftCheckGroup, BorderLayout.WEST);

        MouseAdapter headerToggleListener = new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                headerRow.putClientProperty("headerHovered", Boolean.TRUE);
                headerRow.repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), headerRow);
                if (p.x < 0 || p.x >= headerRow.getWidth() || p.y < 0 || p.y >= headerRow.getHeight()) {
                    headerRow.putClientProperty("headerHovered", Boolean.FALSE);
                    headerRow.repaint();
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    selectedHighlightPath = "CHANGES_HEADER";
                    toggleChangesCollapsed();
                    if (changesListPanel != null) {
                        changesListPanel.repaint();
                    }
                    headerRow.repaint();
                } else if (SwingUtilities.isRightMouseButton(e)) {
                    selectedHighlightPath = "CHANGES_HEADER";
                    if (changesListPanel != null) {
                        changesListPanel.repaint();
                    }
                    headerRow.repaint();
                    showChangeRowContextMenu(headerRow, e.getX(), e.getY(), null);
                }
            }
        };
        headerRow.addMouseListener(headerToggleListener);
        leftCheckGroup.addMouseListener(headerToggleListener);
        changesTitleLabel.addMouseListener(headerToggleListener);
        changesCountLabel.addMouseListener(headerToggleListener);

        JPanel headerWrapper = new JPanel(new BorderLayout());
        headerWrapper.setOpaque(false);
        headerWrapper.setBorder(new EmptyBorder(2, SIDE_PADDING, 2, SIDE_PADDING));
        headerWrapper.add(headerRow, BorderLayout.CENTER);

        changesPane.add(headerWrapper, BorderLayout.NORTH);

        changesListPanel = new ViewportWidthListPanel();
        changesListPanel.setBorder(new EmptyBorder(2, SIDE_PADDING, 4, SIDE_PADDING));
        changesListPanel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isRightMouseButton(e)) {
                    showChangeRowContextMenu(changesListPanel, e.getX(), e.getY(), null);
                }
            }
        });

        changesScrollPane = new JScrollPane(changesListPanel);
        changesScrollPane.setBorder(BorderFactory.createEmptyBorder());
        changesScrollPane.setOpaque(false);
        changesScrollPane.getViewport().setOpaque(false);
        changesScrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        ScrollBarUtils.applyIdeaScrollBar(changesScrollPane);
        changesPane.add(changesScrollPane, BorderLayout.CENTER);

        return changesPane;
    }

    private JPanel buildCommitMessageSectionPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        panel.setOpaque(false);
        panel.setMinimumSize(new Dimension(0, 95));
        panel.setBorder(new EmptyBorder(2, 0, 2, 0));

        // 顶部选项行：☐ Amend   last commit ▾
        JPanel optionsRow = new JPanel(new BorderLayout(6, 0));
        optionsRow.setOpaque(false);
        optionsRow.setBorder(new EmptyBorder(2, SIDE_PADDING, 0, SIDE_PADDING));

        JPanel leftOpts = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        leftOpts.setOpaque(false);

        amendCheckBox = new JCheckBox("Amend");
        amendCheckBox.setOpaque(false);
        amendCheckBox.setFocusable(false);
        amendCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        leftOpts.add(amendCheckBox);

        lastCommitBtn = new JButton("last commit ▾");
        lastCommitBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        lastCommitBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 1,4,1,4;");
        lastCommitBtn.setFocusable(false);
        lastCommitBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        lastCommitBtn.setForeground(ThemeUtils.getInfoColor());
        lastCommitBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        leftOpts.add(lastCommitBtn);

        optionsRow.add(leftOpts, BorderLayout.WEST);
        panel.add(optionsRow, BorderLayout.NORTH);

        commitMessageArea = new JTextArea(3, 20);
        commitMessageArea.setOpaque(false);
        commitMessageArea.setBackground(new Color(0, 0, 0, 0));
        commitMessageArea.setForeground(UIManager.getColor("Label.foreground"));
        commitMessageArea.setCaretColor(UIManager.getColor("Label.foreground"));
        commitMessageArea.setBorder(new EmptyBorder(6, 8, 6, 8));
        commitMessageArea.setLineWrap(true);
        commitMessageArea.setWrapStyleWord(true);
        commitMessageArea.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        commitMessageArea.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Commit Message (⌘+Enter to Commit)");

        int menuMask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        commitMessageArea.getInputMap(JComponent.WHEN_FOCUSED).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, menuMask), "ideaCommitShortcut");
        commitMessageArea.getInputMap(JComponent.WHEN_FOCUSED).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK), "ideaCommitShortcut");
        commitMessageArea.getActionMap().put("ideaCommitShortcut", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                executeIdeaCommit(false);
            }
        });

        JScrollPane editorScroll = new JScrollPane(commitMessageArea);
        editorScroll.setBorder(BorderFactory.createEmptyBorder());
        editorScroll.setOpaque(false);
        editorScroll.getViewport().setOpaque(false);
        ScrollBarUtils.applyIdeaScrollBar(editorScroll);

        InnerGlassCardPanel commitEditorCard = new InnerGlassCardPanel(true);
        commitEditorCard.setLayout(new BorderLayout());
        commitEditorCard.add(editorScroll, BorderLayout.CENTER);
        commitMessageArea.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                commitEditorCard.setFocused(true);
                if (headerRow != null) {
                    headerRow.putClientProperty("headerHovered", Boolean.FALSE);
                    headerRow.repaint();
                }
            }

            @Override
            public void focusLost(FocusEvent e) {
                commitEditorCard.setFocused(false);
            }
        });

        JPanel editorWrapper = new JPanel(new BorderLayout());
        editorWrapper.setOpaque(false);
        editorWrapper.setBorder(new EmptyBorder(0, SIDE_PADDING, 2, SIDE_PADDING));
        editorWrapper.add(commitEditorCard, BorderLayout.CENTER);
        panel.add(editorWrapper, BorderLayout.CENTER);

        return panel;
    }

    private static JButton createHeaderIconButton(AppIcons icon, String tooltip) {
        JButton btn = new JButton(icon.get(AppIcons.SIZE_SMALL));
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 0,0,0,0;");
        btn.setPreferredSize(new Dimension(22, 22));
        btn.setMinimumSize(new Dimension(22, 22));
        btn.setMaximumSize(new Dimension(22, 22));
        btn.setMargin(new Insets(0, 0, 0, 0));
        btn.setFocusable(false);
        btn.setToolTipText(tooltip);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private static GridBagConstraints createFullWidthGbc(int gridY, Insets insets) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = gridY;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.CENTER;
        gbc.insets = insets;
        return gbc;
    }

    private void initEvents() {
        configureBtn.addActionListener(e -> openCloudSyncSettings());

        masterChangesCheckBox.addActionListener(e -> {
            if (updatingMasterCheck) {
                return;
            }
            if (masterChangesCheckBox.isSelected()) {
                for (GitFileChange ch : currentChanges) {
                    checkedPaths.add(ch.relativePath());
                }
            } else {
                checkedPaths.clear();
            }
            renderChangesRows();
        });

        amendCheckBox.addActionListener(e -> {
            if (amendCheckBox.isSelected() && commitMessageArea.getText().trim().isEmpty()) {
                populateLastCommitMessage();
            }
        });

        lastCommitBtn.addActionListener(e -> showCommitMessageHistoryPopup());

        pullBtn.addActionListener(e -> executeIdeaCommit(false));
        pushBtn.addActionListener(e -> executeIdeaCommit(true));
        smartSyncBtn.addActionListener(e -> triggerSmartSync());

        EventBusManager.subscribe(CloudSyncStateEvent.class, event -> {
            if (event != null) {
                updateStatusDisplay(event.getStatus(), event.getRevision(), event.getDetailMessage());
                syncWorkingTreeAndReloadChangesAsync();
            }
        });

        EventBusManager.subscribe(AppConfigChangedEvent.class, event -> refreshPanelState());
        EventBusManager.subscribe(LocalDataSavedEvent.class, event -> syncWorkingTreeAndReloadChangesAsync());
    }

    /**
     * 刷新面板状态卡片、存储后端摘要与 Git 工作区待提交变更列表。
     */
    public void refreshPanelState() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::refreshPanelState);
            return;
        }
        AppConfig appCfg = AppConfigManager.loadConfig();
        CloudSyncConfig syncCfg = appCfg != null ? appCfg.getCloudSync() : new CloudSyncConfig();
        String branch = syncCfg.getRepoBranch().isBlank() ? AppConstants.DEFAULT_CLOUD_SYNC_BRANCH : syncCfg.getRepoBranch();
        String providerLabel = syncCfg.getProviderTypeEnum().getDisplayName();
        String metaText = "Commit (" + branch + " · " + providerLabel + ")";
        titleLabel.setToolTipText(metaText);

        CloudSyncService service = getSyncServiceSafely();
        if (service != null) {
            updateStatusDisplay(service.getCurrentStatus(), syncCfg.getLastSyncedRevision(), service.getLastStatusMessage());
        } else {
            updateStatusDisplay(SyncStatus.IDLE, syncCfg.getLastSyncedRevision(), "Git Working Tree Ready");
        }
        syncWorkingTreeAndReloadChangesAsync();
    }

    private void updateStatusDisplay(SyncStatus status, long revision, String detailMessage) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> updateStatusDisplay(status, revision, detailMessage));
            return;
        }
        boolean busy = status == SyncStatus.SYNCING;
        smartSyncBtn.setEnabled(!busy);
        pushBtn.setEnabled(!busy);
        pullBtn.setEnabled(!busy);
    }

    /**
     * 异步将最新业务仓储数据同步到 Git 工作区目录并执行 {@code git status --porcelain} 刷新 {@code Changes} 列表。
     */
    public void syncWorkingTreeAndReloadChangesAsync() {
        CompletableFuture.supplyAsync(() -> {
            AppConfig appCfg = AppConfigManager.loadConfig();
            CloudSyncConfig syncCfg = appCfg != null ? appCfg.getCloudSync() : new CloudSyncConfig();
            GitEnvironmentService gitService = getGitServiceSafely();
            String gitPath = gitService.detectGitExecutable(syncCfg.getGitExecutablePath());
            if (gitPath.isEmpty()) {
                return List.<GitFileChange>of();
            }
            File repoDir = resolveLocalRepoDir(syncCfg);
            String branch = syncCfg.getRepoBranch().isBlank() ? AppConstants.DEFAULT_CLOUD_SYNC_BRANCH : syncCfg.getRepoBranch();
            gitService.ensureRepository(gitPath, repoDir, syncCfg.getGitRemoteUrl(), branch);

            SyncSnapshotAssembler assembler = getSnapshotAssemblerSafely();
            if (assembler != null) {
                assembler.syncWorkingTreeFromRepositories(repoDir, syncCfg);
            }
            return gitService.getWorkingTreeChanges(gitPath, repoDir);
        }, AppExecutors.virtualExecutor()).whenComplete((changes, ex) -> {
            if (ex == null && changes != null) {
                SwingUtilities.invokeLater(() -> updateChangesModel(changes));
            }
        });
    }

    private void updateChangesModel(List<GitFileChange> changes) {
        Set<String> prevAllPaths = new LinkedHashSet<>();
        for (GitFileChange c : currentChanges) {
            prevAllPaths.add(c.relativePath());
        }

        currentChanges.clear();
        currentChanges.addAll(changes);

        Set<String> nextChecked = new LinkedHashSet<>();
        for (GitFileChange c : currentChanges) {
            // 新出现的变更文件默认勾选，已存在的文件保留用户勾选状态
            if (!prevAllPaths.contains(c.relativePath()) || checkedPaths.contains(c.relativePath())) {
                nextChecked.add(c.relativePath());
            }
        }
        checkedPaths.clear();
        checkedPaths.addAll(nextChecked);

        renderChangesRows();
    }

    private void renderChangesRows() {
        changesListPanel.removeAll();
        int total = currentChanges.size();
        changesCountLabel.setText(total == 1 ? "1 file" : total + " files");

        updatingMasterCheck = true;
        masterChangesCheckBox.setSelected(total > 0 && checkedPaths.size() == total);
        updatingMasterCheck = false;

        if (changesCollapsed) {
            GridBagConstraints glue = new GridBagConstraints();
            glue.gridx = 0;
            glue.gridy = 0;
            glue.weightx = 1.0;
            glue.weighty = 1.0;
            glue.fill = GridBagConstraints.BOTH;
            JPanel spacer = new JPanel();
            spacer.setOpaque(false);
            changesListPanel.add(spacer, glue);
        } else if (currentChanges.isEmpty()) {
            JPanel emptyBox = new InnerGlassCardPanel();
            emptyBox.setLayout(new GridBagLayout());
            emptyBox.setBorder(new EmptyBorder(16, 10, 16, 10));

            GridBagConstraints egbc = new GridBagConstraints();
            egbc.gridx = 0;
            egbc.gridy = 0;
            egbc.anchor = GridBagConstraints.CENTER;
            Color muted = UIManager.getColor("Label.disabledForeground");
            JLabel emptyLabel = new JLabel("No changes (Working tree clean)", SwingConstants.CENTER);
            emptyLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
            emptyLabel.setForeground(muted);
            emptyBox.add(emptyLabel, egbc);

            changesListPanel.add(emptyBox, createFullWidthGbc(0, new Insets(2, 0, 0, 0)));

            GridBagConstraints glue = new GridBagConstraints();
            glue.gridx = 0;
            glue.gridy = 1;
            glue.weightx = 1.0;
            glue.weighty = 1.0;
            glue.fill = GridBagConstraints.BOTH;
            JPanel spacer = new JPanel();
            spacer.setOpaque(false);
            changesListPanel.add(spacer, glue);
        } else {
            int rowIdx = 0;
            for (GitFileChange change : currentChanges) {
                GridBagConstraints gbcRow = createFullWidthGbc(rowIdx++, new Insets(0, 0, 3, 0));
                changesListPanel.add(createChangeFileRow(change), gbcRow);
            }
            GridBagConstraints glue = new GridBagConstraints();
            glue.gridx = 0;
            glue.gridy = rowIdx;
            glue.weightx = 1.0;
            glue.weighty = 1.0;
            glue.fill = GridBagConstraints.BOTH;
            JPanel spacer = new JPanel();
            spacer.setOpaque(false);
            changesListPanel.add(spacer, glue);
        }

        DialogWallpaperSupport.syncAreaGlassStyle(changesListPanel, AreaType.EXPLORER);
        changesListPanel.revalidate();
        changesListPanel.repaint();
    }

    private JPanel createChangeFileRow(GitFileChange change) {
        JPanel row = new JPanel(new BorderLayout(4, 0)) {
            @Override
            protected void paintComponent(Graphics g) {
                boolean isSelectedRow = change.relativePath().equals(selectedHighlightPath);
                boolean isHovered = Boolean.TRUE.equals(getClientProperty("rowHovered"));
                if (isSelectedRow || isHovered) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        if (isSelectedRow) {
                            g2.setColor(ThemeUtils.isDark() ? new Color(45, 90, 150, 95) : new Color(53, 116, 240, 45));
                        } else {
                            g2.setColor(ThemeUtils.isDark() ? new Color(255, 255, 255, 14) : new Color(0, 0, 0, 12));
                        }
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                    } finally {
                        g2.dispose();
                    }
                }
                super.paintComponent(g);
            }
        };
        row.setOpaque(false);
        row.setPreferredSize(new Dimension(0, CHANGE_ROW_HEIGHT));
        // 对齐 IDEA 树形缩进规范：左侧留出 CHILD_ROW_INDENT 缩进，使子项复选框精准垂直对齐父级 Changes 标题文本起始列
        row.setBorder(new EmptyBorder(0, CHILD_ROW_INDENT, 0, 6));
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JCheckBox cb = new JCheckBox();
        cb.setOpaque(false);
        cb.setFocusable(false);
        cb.setMargin(new Insets(0, 0, 0, 0));
        cb.setSelected(checkedPaths.contains(change.relativePath()));
        cb.addActionListener(e -> {
            if (cb.isSelected()) {
                checkedPaths.add(change.relativePath());
            } else {
                checkedPaths.remove(change.relativePath());
            }
            updatingMasterCheck = true;
            masterChangesCheckBox.setSelected(!currentChanges.isEmpty() && checkedPaths.size() == currentChanges.size());
            updatingMasterCheck = false;
        });
        row.add(cb, BorderLayout.WEST);

        JLabel nameLabel = new JLabel(change.getFileName(), AppIcons.FILE.get(13, resolveStatusColor(change.status())), SwingConstants.LEFT);
        nameLabel.setIconTextGap(5);
        nameLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        nameLabel.setForeground(resolveStatusColor(change.status()));

        String moduleDesc = describeSyncFile(change.getFileName());
        String statText = buildLineStatBadge(change, moduleDesc);
        StringBuilder tooltip = new StringBuilder(change.relativePath());
        tooltip.append(" [").append(change.status().getDisplayName()).append("]");
        if (!statText.isEmpty()) {
            tooltip.append(" (").append(statText).append(")");
        }
        tooltip.append(" · Double-click to Show Diff");
        nameLabel.setToolTipText(tooltip.toString());

        row.add(nameLabel, BorderLayout.CENTER);

        MouseAdapter rowMouseListener = new MouseAdapter() {
            private boolean popupTriggered = false;

            @Override
            public void mouseEntered(MouseEvent e) {
                row.putClientProperty("rowHovered", Boolean.TRUE);
                row.repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), row);
                if (p.x < 0 || p.x >= row.getWidth() || p.y < 0 || p.y >= row.getHeight()) {
                    row.putClientProperty("rowHovered", Boolean.FALSE);
                    row.repaint();
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    popupTriggered = true;
                    triggerPopup(e);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    popupTriggered = true;
                    triggerPopup(e);
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isRightMouseButton(e)) {
                    if (!popupTriggered) {
                        triggerPopup(e);
                    }
                    popupTriggered = false;
                } else if (SwingUtilities.isLeftMouseButton(e)) {
                    popupTriggered = false;
                    selectedHighlightPath = change.relativePath();
                    changesListPanel.repaint();
                    if (headerRow != null) {
                        headerRow.repaint();
                    }
                    if (e.getClickCount() == 1) {
                        openFileInMainTerminalEditor(change);
                    } else if (e.getClickCount() == 2) {
                        openDiffForSelectedOrChecked(change.relativePath());
                    }
                }
            }

            private void triggerPopup(MouseEvent e) {
                selectedHighlightPath = change.relativePath();
                changesListPanel.repaint();
                if (headerRow != null) {
                    headerRow.repaint();
                }
                Component comp = (e.getComponent() != null && e.getComponent().isShowing()) ? e.getComponent() : row;
                showChangeRowContextMenu(comp, e.getX(), e.getY(), change);
            }
        };
        row.addMouseListener(rowMouseListener);
        nameLabel.addMouseListener(rowMouseListener);

        return row;
    }

    private void showChangeRowContextMenu(Component invoker, int x, int y, GitFileChange change) {
        Component target = (invoker != null && invoker.isShowing()) ? invoker : changesListPanel;
        if (target == null || !target.isShowing()) {
            return;
        }
        JPopupMenu menu = new JPopupMenu();

        if (change != null) {
            // 1. Commit Files...
            menu.add(createMenuItem("Commit Files...", AppIcons.GIT_COMMIT.get(AppIcons.SIZE_SMALL), () -> {
                checkedPaths.add(change.relativePath());
                masterChangesCheckBox.setSelected(!currentChanges.isEmpty() && checkedPaths.size() == currentChanges.size());
                changesListPanel.repaint();
                commitMessageArea.requestFocusInWindow();
            }));

            // 2. Rollback... (⌥⌘Z)
            menu.add(createMenuItem("Rollback...", AppIcons.SWITCH_LEFT.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_Z, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() | InputEvent.ALT_DOWN_MASK),
                    () -> rollbackSpecificFiles(List.of(change.relativePath()))));

            // 3. Move Files to Another Changelist... (⇧⌥M)
            menu.add(createMenuItem("Move Files to Another Changelist...", AppIcons.FOLDER.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_M, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() | InputEvent.SHIFT_DOWN_MASK | InputEvent.ALT_DOWN_MASK),
                    () -> ToastUtils.showToast(target, "Active changelist: Changes")));

            menu.addSeparator();

            // 4. Show Diff (⌘D)
            menu.add(createMenuItem("Show Diff", AppIcons.EYE.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_D, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()),
                    () -> openDiffForSelectedOrChecked(change.relativePath())));

            // 5. Show Diff in a New Tab
            menu.add(createMenuItem("Show Diff in a New Tab", AppIcons.EYE.get(AppIcons.SIZE_SMALL),
                    () -> openDiffForSelectedOrChecked(change.relativePath())));

            // 6. Jump to Source (⌘↓)
            menu.add(createMenuItem("Jump to Source", AppIcons.FILE.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()),
                    () -> openFileInMainTerminalEditor(change)));

            // 7. Copy Path/Reference... >
            JMenu copyMenu = new JMenu("Copy Path/Reference...");
            copyMenu.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
            copyMenu.setIcon(AppIcons.FILE.get(AppIcons.SIZE_SMALL));
            copyMenu.add(createMenuItem("Absolute Path", null, () -> {
                File repoDir = resolveLocalRepoDir(loadSyncConfig());
                File file = new File(repoDir, change.relativePath());
                copyToClipboard(file.getAbsolutePath(), "Copied absolute path: " + file.getAbsolutePath());
            }));
            copyMenu.add(createMenuItem("File Name", null, () -> {
                copyToClipboard(change.getFileName(), "Copied file name: " + change.getFileName());
            }));
            copyMenu.add(createMenuItem("Path From Repository Root", null, () -> {
                copyToClipboard(change.relativePath(), "Copied path: " + change.relativePath());
            }));
            menu.add(copyMenu);

            menu.addSeparator();

            // 8. Delete... (⌫)
            menu.add(createMenuItem("Delete...", AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, 0),
                    () -> promptDeleteFile(change)));

            // 9. Add to VCS (⌥⌘A)
            menu.add(createMenuItem("Add to VCS", AppIcons.ADD_ROUNDED.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_A, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() | InputEvent.ALT_DOWN_MASK),
                    () -> addFileToVcs(change)));

            menu.addSeparator();

            // 10. Create Patch from Local Changes...
            menu.add(createMenuItem("Create Patch from Local Changes...", AppIcons.FORMAT.get(AppIcons.SIZE_SMALL),
                    () -> createPatchForFile(change)));

            // 11. Copy as Patch to Clipboard
            menu.add(createMenuItem("Copy as Patch to Clipboard", AppIcons.FILE.get(AppIcons.SIZE_SMALL),
                    () -> copyPatchToClipboard(change)));

            // 12. Shelve Changes...
            menu.add(createMenuItem("Shelve Changes...", AppIcons.DOWNLOAD.get(AppIcons.SIZE_SMALL),
                    () -> stashFileChanges(change)));

            menu.addSeparator();

            // 13. Refresh
            menu.add(createMenuItem("Refresh", AppIcons.REFRESH.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_R, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()),
                    this::syncWorkingTreeAndReloadChangesAsync));

            // 14. Git > Submenu
            JMenu gitSubmenu = new JMenu("Git");
            gitSubmenu.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
            gitSubmenu.setIcon(AppIcons.GIT.get(AppIcons.SIZE_SMALL));

            gitSubmenu.add(createMenuItem("Open Git Log", AppIcons.GIT.get(AppIcons.SIZE_SMALL),
                    () -> EventBusManager.post(new ToggleToolWindowEvent("GitLog"))));
            gitSubmenu.add(createMenuItem("Revert File...", AppIcons.SWITCH_LEFT.get(AppIcons.SIZE_SMALL),
                    () -> rollbackSpecificFiles(List.of(change.relativePath()))));
            gitSubmenu.add(createMenuItem("Show History for File", AppIcons.FILE.get(AppIcons.SIZE_SMALL), () -> {
                EventBusManager.post(new ToggleToolWindowEvent("GitLog"));
            }));
            gitSubmenu.add(createMenuItem("Diff with HEAD", AppIcons.EYE.get(AppIcons.SIZE_SMALL),
                    () -> openDiffForSelectedOrChecked(change.relativePath())));

            menu.add(gitSubmenu);
        } else {
            // Context menu when clicked on Changes header or blank area
            menu.add(createMenuItem("Commit Checked Files...", AppIcons.GIT_COMMIT.get(AppIcons.SIZE_SMALL), () -> {
                commitMessageArea.requestFocusInWindow();
            }));
            menu.add(createMenuItem("Rollback Checked Files...", AppIcons.SWITCH_LEFT.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_Z, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() | InputEvent.ALT_DOWN_MASK),
                    this::rollbackCheckedFiles));
            menu.add(createMenuItem("Show Diff", AppIcons.EYE.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_D, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()),
                    () -> openDiffForSelectedOrChecked(selectedHighlightPath)));

            menu.addSeparator();

            menu.add(createMenuItem("Add All to VCS", AppIcons.ADD_ROUNDED.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_A, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() | InputEvent.ALT_DOWN_MASK),
                    this::addAllChangesToVcs));

            menu.add(createMenuItem("Copy All Patches to Clipboard", AppIcons.FILE.get(AppIcons.SIZE_SMALL),
                    this::copyAllPatchesToClipboard));

            menu.addSeparator();

            menu.add(createMenuItem("Refresh", AppIcons.REFRESH.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_R, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()),
                    this::syncWorkingTreeAndReloadChangesAsync));

            JMenu gitSubmenu = new JMenu("Git");
            gitSubmenu.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
            gitSubmenu.setIcon(AppIcons.GIT.get(AppIcons.SIZE_SMALL));
            gitSubmenu.add(createMenuItem("Open Git Log", AppIcons.GIT.get(AppIcons.SIZE_SMALL),
                    () -> EventBusManager.post(new ToggleToolWindowEvent("GitLog"))));
            gitSubmenu.add(createMenuItem("Fetch", AppIcons.DOWNLOAD.get(AppIcons.SIZE_SMALL), () -> {
                CompletableFuture.runAsync(() -> {
                    CloudSyncConfig cfg = loadSyncConfig();
                    GitEnvironmentService gitService = getGitServiceSafely();
                    String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
                    File repoDir = resolveLocalRepoDir(cfg);
                    GitEnvironmentService.GitExecResult res = gitService.fetch(gitPath, repoDir);
                    SwingUtilities.invokeLater(() -> {
                        if (res.isSuccess()) {
                            ToastUtils.showSuccess(target, "Git fetch completed");
                            syncWorkingTreeAndReloadChangesAsync();
                        } else {
                            ToastUtils.showError(target, "Fetch failed: " + res.stderr());
                        }
                    });
                }, AppExecutors.virtualExecutor());
            }));
            gitSubmenu.add(createMenuItem("Pull", AppIcons.ARROW_DOWN.get(AppIcons.SIZE_SMALL), this::triggerSmartSync));
            gitSubmenu.add(createMenuItem("Push...", AppIcons.UPLOAD.get(AppIcons.SIZE_SMALL), () -> executeIdeaCommit(true)));
            menu.add(gitSubmenu);
        }

        menu.show(target, x, y);
    }

    private static JMenuItem createMenuItem(String text, Icon icon, Runnable action) {
        JMenuItem item = new JMenuItem(text, icon);
        item.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        if (action != null) {
            item.addActionListener(e -> action.run());
        }
        return item;
    }

    private static JMenuItem createMenuItem(String text, Icon icon, KeyStroke accelerator, Runnable action) {
        JMenuItem item = createMenuItem(text, icon, action);
        if (accelerator != null) {
            item.setAccelerator(accelerator);
        }
        return item;
    }

    private CloudSyncConfig loadSyncConfig() {
        AppConfig appCfg = AppConfigManager.loadConfig();
        return appCfg != null ? appCfg.getCloudSync() : new CloudSyncConfig();
    }

    private void copyToClipboard(String text, String successMsg) {
        if (text == null) return;
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
            ToastUtils.showToast(this, successMsg);
        } catch (Exception ex) {
            log.warn("Failed to copy to clipboard", ex);
        }
    }

    private void promptDeleteFile(GitFileChange change) {
        if (change == null) return;
        int opt = JOptionPane.showConfirmDialog(
                this,
                "Are you sure you want to delete file '" + change.relativePath() + "' from disk?\nThis operation cannot be undone.",
                "Delete File",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (opt == JOptionPane.YES_OPTION) {
            File repoDir = resolveLocalRepoDir(loadSyncConfig());
            File targetFile = new File(repoDir, change.relativePath());
            if (targetFile.exists() && targetFile.delete()) {
                syncWorkingTreeAndReloadChangesAsync();
                ToastUtils.showToast(this, "Deleted file: " + change.relativePath());
            } else {
                ToastUtils.showError(this, "Failed to delete file from disk");
            }
        }
    }

    private void addFileToVcs(GitFileChange change) {
        if (change == null) return;
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitServiceSafely();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveLocalRepoDir(cfg);
            GitEnvironmentService.GitExecResult res = gitService.execGit(gitPath, repoDir, List.of("add", change.relativePath()), 10);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    syncWorkingTreeAndReloadChangesAsync();
                    ToastUtils.showSuccess(this, "Added " + change.relativePath() + " to VCS");
                } else {
                    ToastUtils.showError(this, "Add to VCS failed: " + res.stderr());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void addAllChangesToVcs() {
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitServiceSafely();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveLocalRepoDir(cfg);
            GitEnvironmentService.GitExecResult res = gitService.execGit(gitPath, repoDir, List.of("add", "-A"), 15);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    syncWorkingTreeAndReloadChangesAsync();
                    ToastUtils.showSuccess(this, "Added all changes to VCS");
                } else {
                    ToastUtils.showError(this, "Add all to VCS failed: " + res.stderr());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void copyPatchToClipboard(GitFileChange change) {
        if (change == null) return;
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitServiceSafely();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveLocalRepoDir(cfg);
            GitEnvironmentService.GitExecResult res = gitService.execGit(gitPath, repoDir, List.of("diff", change.relativePath()), 10);
            String patchText = res.stdout();
            if (patchText == null || patchText.isBlank()) {
                patchText = "# No diff changes detected for " + change.relativePath();
            }
            String finalPatch = patchText;
            SwingUtilities.invokeLater(() -> copyToClipboard(finalPatch, "Copied diff patch to clipboard"));
        }, AppExecutors.virtualExecutor());
    }

    private void copyAllPatchesToClipboard() {
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitServiceSafely();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveLocalRepoDir(cfg);
            GitEnvironmentService.GitExecResult res = gitService.execGit(gitPath, repoDir, List.of("diff"), 15);
            String patchText = res.stdout();
            if (patchText == null || patchText.isBlank()) {
                patchText = "# Working tree clean, no patch content";
            }
            String finalPatch = patchText;
            SwingUtilities.invokeLater(() -> copyToClipboard(finalPatch, "Copied all diff patches to clipboard"));
        }, AppExecutors.virtualExecutor());
    }

    private void createPatchForFile(GitFileChange change) {
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitServiceSafely();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveLocalRepoDir(cfg);
            List<String> args = change != null ? List.of("diff", change.relativePath()) : List.of("diff");
            GitEnvironmentService.GitExecResult res = gitService.execGit(gitPath, repoDir, args, 10);
            String patchText = res.stdout();
            SwingUtilities.invokeLater(() -> {
                if (patchText == null || patchText.isBlank()) {
                    ToastUtils.showToast(this, "No diff changes to create patch");
                    return;
                }
                JFileChooser chooser = new JFileChooser();
                chooser.setDialogTitle("Save Patch");
                chooser.setSelectedFile(new File(repoDir, (change != null ? change.getFileName() : "changes") + ".patch"));
                int ret = chooser.showSaveDialog(this);
                if (ret == JFileChooser.APPROVE_OPTION) {
                    try {
                        Files.writeString(chooser.getSelectedFile().toPath(), patchText, StandardCharsets.UTF_8);
                        ToastUtils.showSuccess(this, "Patch saved: " + chooser.getSelectedFile().getName());
                    } catch (Exception ex) {
                        log.error("Failed to save patch", ex);
                        ToastUtils.showError(this, "Failed to save patch file: " + ex.getMessage());
                    }
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    private void stashFileChanges(GitFileChange change) {
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitServiceSafely();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveLocalRepoDir(cfg);
            String msg = change != null ? ("Stash: " + change.relativePath()) : "Stash from Commit ToolWindow";
            List<String> args = change != null
                    ? List.of("stash", "push", "-m", msg, change.relativePath())
                    : List.of("stash", "push", "-m", msg);
            GitEnvironmentService.GitExecResult res = gitService.execGit(gitPath, repoDir, args, 10);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    syncWorkingTreeAndReloadChangesAsync();
                    ToastUtils.showToast(this, "Changes stashed successfully");
                } else {
                    ToastUtils.showError(this, "Stash failed: " + res.stderr());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    /**
     * 点击左侧 Commit 变更列表中的 JSON 配置文件时，在主体 Terminal 区域打开（或激活）编辑器标签页展示具体内容。
     *
     * @param change 选中的 Git 变更文件条目
     */
    public void openFileInMainTerminalEditor(GitFileChange change) {
        if (change == null || change.relativePath().isBlank()) {
            return;
        }
        AppConfig appCfg = AppConfigManager.loadConfig();
        CloudSyncConfig syncCfg = appCfg != null ? appCfg.getCloudSync() : new CloudSyncConfig();
        File repoDir = resolveLocalRepoDir(syncCfg);
        File workingTreeFile = new File(repoDir, change.relativePath());

        if (!workingTreeFile.exists()) {
            SyncSnapshotAssembler assembler = getSnapshotAssemblerSafely();
            if (assembler != null) {
                assembler.syncWorkingTreeFromRepositories(repoDir, syncCfg);
            }
        }
        File targetFile = workingTreeFile.exists()
                ? workingTreeFile
                : new File(AppConstants.APP_DATA_DIR, change.getFileName());

        EventBusManager.post(new OpenLocalFileEvent(targetFile, () -> {
            SyncSnapshotAssembler assembler = getSnapshotAssemblerSafely();
            if (assembler != null && targetFile.equals(workingTreeFile)) {
                assembler.applyWorkingTreeFilesToRepositories(repoDir, List.of(change.relativePath()));
            }
            if (mainWindow != null) {
                mainWindow.refreshData();
            }
            syncWorkingTreeAndReloadChangesAsync();
        }));
    }

    private static Color resolveStatusColor(GitChangeStatus status) {
        boolean dark = ThemeUtils.isDark();
        if (status == null) {
            return UIManager.getColor("Label.foreground");
        }
        return switch (status) {
            case MODIFIED -> dark ? new Color(104, 151, 187) : new Color(0, 51, 179);
            case ADDED, UNTRACKED -> dark ? new Color(98, 151, 85) : new Color(6, 125, 23);
            case DELETED -> dark ? new Color(140, 140, 140) : new Color(120, 120, 120);
            case RENAMED -> dark ? new Color(179, 137, 197) : new Color(115, 58, 138);
        };
    }

    private static String describeSyncFile(String fileName) {
        if (fileName == null) {
            return "";
        }
        return switch (fileName) {
            case "sessions.json" -> "会话配置";
            case "command_management.json" -> "命令库";
            case "key_management.json" -> "密钥凭据";
            case "project_management.json" -> "项目管理";
            case "history.json" -> "命令历史";
            case "playbooks.json" -> "运维剧本";
            case "app_config.json" -> "全局设置";
            default -> "";
        };
    }

    private static String buildLineStatBadge(GitFileChange change, String moduleDesc) {
        StringBuilder sb = new StringBuilder();
        if (moduleDesc != null && !moduleDesc.isEmpty()) {
            sb.append(moduleDesc);
        }
        if (change.addedLines() > 0 || change.deletedLines() > 0) {
            if (!sb.isEmpty()) {
                sb.append(" ");
            }
            sb.append("+").append(change.addedLines()).append(" -").append(change.deletedLines());
        }
        return sb.toString();
    }

    /**
     * 打开 IDEA 风格双栏 Side-by-Side Diff 对话框（对比 HEAD 与当前工作区文件）。
     */
    private void openDiffForSelectedOrChecked(String initialFilePath) {
        if (currentChanges.isEmpty()) {
            ToastUtils.showToast(resolveOwnerWindow(), "当前工作区没有未提交的变更文件");
            return;
        }
        AppConfig appCfg = AppConfigManager.loadConfig();
        CloudSyncConfig syncCfg = appCfg != null ? appCfg.getCloudSync() : new CloudSyncConfig();
        GitEnvironmentService gitService = getGitServiceSafely();
        String gitPath = gitService.detectGitExecutable(syncCfg.getGitExecutablePath());
        File repoDir = resolveLocalRepoDir(syncCfg);

        String targetPath = initialFilePath;
        if (targetPath == null || targetPath.isBlank()) {
            targetPath = !checkedPaths.isEmpty()
                    ? checkedPaths.iterator().next()
                    : currentChanges.get(0).relativePath();
        }

        List<GitDiffDialog.DiffFileItem> items = new ArrayList<>();
        int initIdx = 0;
        for (int i = 0; i < currentChanges.size(); i++) {
            GitFileChange ch = currentChanges.get(i);
            if (ch.relativePath().equals(targetPath)) {
                initIdx = i;
            }
            String leftContent = (ch.status() == GitChangeStatus.ADDED || ch.status() == GitChangeStatus.UNTRACKED)
                    ? ""
                    : gitService.getFileContentAtRevision(gitPath, repoDir, "HEAD", ch.relativePath());
            String rightContent = (ch.status() == GitChangeStatus.DELETED)
                    ? ""
                    : gitService.getWorkingTreeFileContent(repoDir, ch.relativePath());
            items.add(new GitDiffDialog.DiffFileItem(
                    ch.relativePath(),
                    "HEAD (" + ch.relativePath() + ")",
                    leftContent,
                    "Working Tree (" + ch.relativePath() + ")",
                    rightContent
            ));
        }
        GitDiffDialog.showDiff(resolveOwnerWindow(), items, initIdx);
    }

    private void rollbackCheckedFiles() {
        if (checkedPaths.isEmpty()) {
            ToastUtils.showToast(resolveOwnerWindow(), "请先勾选需要回滚的文件");
            return;
        }
        rollbackSpecificFiles(new ArrayList<>(checkedPaths));
    }

    private void rollbackSpecificFiles(List<String> relativePaths) {
        if (relativePaths == null || relativePaths.isEmpty()) {
            return;
        }
        AppConfig appCfg = AppConfigManager.loadConfig();
        CloudSyncConfig syncCfg = appCfg != null ? appCfg.getCloudSync() : new CloudSyncConfig();
        GitEnvironmentService gitService = getGitServiceSafely();
        String gitPath = gitService.detectGitExecutable(syncCfg.getGitExecutablePath());
        if (gitPath.isEmpty()) {
            return;
        }
        File repoDir = resolveLocalRepoDir(syncCfg);
        gitService.rollbackFiles(gitPath, repoDir, relativePaths);
        SyncSnapshotAssembler assembler = getSnapshotAssemblerSafely();
        if (assembler != null) {
            assembler.applyWorkingTreeFilesToRepositories(repoDir, relativePaths);
        }
        if (mainWindow != null) {
            mainWindow.refreshData();
        }
        ToastUtils.showSuccess(resolveOwnerWindow(), "已回滚 " + relativePaths.size() + " 个文件至 HEAD 版本");
        syncWorkingTreeAndReloadChangesAsync();
    }

    private void populateLastCommitMessage() {
        AppConfig appCfg = AppConfigManager.loadConfig();
        CloudSyncConfig syncCfg = appCfg != null ? appCfg.getCloudSync() : new CloudSyncConfig();
        GitEnvironmentService gitService = getGitServiceSafely();
        String gitPath = gitService.detectGitExecutable(syncCfg.getGitExecutablePath());
        if (gitPath.isEmpty()) {
            return;
        }
        File repoDir = resolveLocalRepoDir(syncCfg);
        String lastMsg = gitService.getLastCommitMessage(gitPath, repoDir);
        if (!lastMsg.isBlank()) {
            commitMessageArea.setText(lastMsg);
        }
    }

    private void showCommitMessageHistoryPopup() {
        JPopupMenu menu = new JPopupMenu();

        // 1. 自动根据勾选文件生成标准语义化 Commit Message
        String autoSummary = buildAutoCommitSummary();
        JMenuItem autoItem = new JMenuItem("✨ Auto: " + autoSummary);
        autoItem.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        autoItem.addActionListener(e -> commitMessageArea.setText(autoSummary));
        menu.add(autoItem);

        // 2. 读取最近 Git 提交历史消息
        AppConfig appCfg = AppConfigManager.loadConfig();
        CloudSyncConfig syncCfg = appCfg != null ? appCfg.getCloudSync() : new CloudSyncConfig();
        GitEnvironmentService gitService = getGitServiceSafely();
        String gitPath = gitService.detectGitExecutable(syncCfg.getGitExecutablePath());
        if (!gitPath.isEmpty()) {
            File repoDir = resolveLocalRepoDir(syncCfg);
            List<GitCommitRecord> records = gitService.getCommitLog(gitPath, repoDir, null, null, null, null, 8);
            if (!records.isEmpty()) {
                menu.addSeparator();
                for (GitCommitRecord rec : records) {
                    String subj = rec.subject();
                    if (subj != null && !subj.isBlank()) {
                        String label = rec.shortHash() + " · " + (subj.length() > 48 ? subj.substring(0, 48) + "…" : subj);
                        JMenuItem item = new JMenuItem(label);
                        item.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
                        item.addActionListener(e -> commitMessageArea.setText(subj));
                        menu.add(item);
                    }
                }
            }
        }

        if (lastCommitBtn != null && lastCommitBtn.isShowing()) {
            menu.show(lastCommitBtn, 0, lastCommitBtn.getHeight() + 2);
        }
    }

    private String buildAutoCommitSummary() {
        List<String> targets = !checkedPaths.isEmpty()
                ? new ArrayList<>(checkedPaths)
                : currentChanges.stream().map(GitFileChange::relativePath).toList();
        if (targets.isEmpty()) {
            return "chore(sync): update BoviniShell configuration";
        }
        return "chore(sync): update " + String.join(", ", targets);
    }

    /**
     * 执行 IDEA 1:1 本地精细化文件暂存提交（{@code Commit}）或提交并推送（{@code Commit and Push…}）。
     *
     * @param pushAfterCommit 是否在本地 Commit 成功后立即推送到远端仓库
     */
    private void executeIdeaCommit(boolean pushAfterCommit) {
        Window owner = resolveOwnerWindow();
        List<String> filesToCommit = new ArrayList<>(checkedPaths);
        boolean amend = amendCheckBox.isSelected();

        if (filesToCommit.isEmpty() && !amend) {
            ToastUtils.showWarning(owner, "请至少勾选一个需要提交的变更文件");
            return;
        }

        String rawMsg = commitMessageArea.getText().trim();
        String finalCommitMsg = rawMsg.isEmpty() ? buildAutoCommitSummary() : rawMsg;

        pullBtn.setEnabled(false);
        pushBtn.setEnabled(false);

        CompletableFuture.supplyAsync(() -> {
            AppConfig appCfg = AppConfigManager.loadConfig();
            CloudSyncConfig syncCfg = appCfg != null ? appCfg.getCloudSync() : new CloudSyncConfig();
            GitEnvironmentService gitService = getGitServiceSafely();
            String gitPath = gitService.detectGitExecutable(syncCfg.getGitExecutablePath());
            if (gitPath.isEmpty()) {
                throw new IllegalStateException(I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_GIT_NOT_FOUND));
            }

            File repoDir = resolveLocalRepoDir(syncCfg);
            String branch = syncCfg.getRepoBranch().isBlank() ? AppConstants.DEFAULT_CLOUD_SYNC_BRANCH : syncCfg.getRepoBranch();
            gitService.ensureRepository(gitPath, repoDir, syncCfg.getGitRemoteUrl(), branch);

            SyncSnapshotAssembler assembler = getSnapshotAssemblerSafely();
            if (assembler != null) {
                assembler.syncWorkingTreeFromRepositories(repoDir, syncCfg);
            }

            String authorName = syncCfg.getGitAuthorName();
            String authorEmail = syncCfg.getGitAuthorEmail();
            if (authorName.isBlank() || authorEmail.isBlank()) {
                GitEnvironmentService.GitTestResult testRes = gitService.testGit(gitPath);
                if (authorName.isBlank()) authorName = testRes.userName();
                if (authorEmail.isBlank()) authorEmail = testRes.userEmail();
            }

            String commitSha = gitService.commitSelectedFiles(
                    gitPath, repoDir, filesToCommit, finalCommitMsg, authorName, authorEmail, amend);

            if (pushAfterCommit) {
                if (!syncCfg.getGitRemoteUrl().isBlank()) {
                    GitEnvironmentService.GitExecResult pushRes = gitService.push(gitPath, repoDir, branch);
                    if (!pushRes.isSuccess() && pushRes.getMergedOutput().contains("non-fast-forward")) {
                        log.info("Push rejected due to remote updates, attempting automatic pull --rebase...");
                        GitEnvironmentService.GitExecResult pullRes = gitService.pullRebase(gitPath, repoDir, branch);
                        if (pullRes.isSuccess()) {
                            pushRes = gitService.push(gitPath, repoDir, branch);
                        }
                    }
                    if (!pushRes.isSuccess()) {
                        throw new IllegalStateException("Git Push 失败: " + pushRes.getMergedOutput());
                    }
                } else {
                    CloudSyncService syncService = getSyncServiceSafely();
                    if (syncService != null && syncCfg.isEnabled() && !syncCfg.getMasterPasswordPlain().isBlank()) {
                        return syncService.pushNow(false, finalCommitMsg);
                    }
                }
            }

            String shortSha = commitSha != null && commitSha.length() > 8 ? commitSha.substring(0, 8) : commitSha;
            String msg = pushAfterCommit
                    ? "Committed & Pushed (" + shortSha + ")"
                    : "Committed " + filesToCommit.size() + " files (" + shortSha + ")";
            return SyncResult.ok(ActionType.PUSHED, syncCfg.getLastSyncedRevision() + 1L, filesToCommit.size(), Map.of(), msg);
        }, AppExecutors.virtualExecutor()).whenComplete((res, ex) -> SwingUtilities.invokeLater(() -> {
            pullBtn.setEnabled(true);
            pushBtn.setEnabled(true);
            if (ex != null) {
                Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                ToastUtils.showError(owner, cause.getMessage());
                syncWorkingTreeAndReloadChangesAsync();
                return;
            }
            commitMessageArea.setText("");
            amendCheckBox.setSelected(false);
            handleSyncCompletion(owner, res, null);
            syncWorkingTreeAndReloadChangesAsync();
        }));
    }

    private void triggerSmartSync() {
        CloudSyncService service = getSyncServiceSafely();
        Window owner = resolveOwnerWindow();
        AppConfig appCfg = AppConfigManager.loadConfig();
        CloudSyncConfig syncCfg = appCfg != null ? appCfg.getCloudSync() : new CloudSyncConfig();

        if (service != null && syncCfg.isEnabled() && !syncCfg.getMasterPasswordPlain().isBlank()) {
            service.syncSmartAsync(info -> CloudSyncConflictDialog.showAndResolve(this, info))
                    .whenComplete((res, ex) -> SwingUtilities.invokeLater(() -> {
                        handleSyncCompletion(owner, res, ex);
                        syncWorkingTreeAndReloadChangesAsync();
                    }));
            return;
        }

        // 若未开启加密云端保险箱但配置了 Git 远程仓库，则直接执行 git pull --rebase 并刷新本地仓储
        if (!syncCfg.getGitRemoteUrl().isBlank()) {
            CompletableFuture.runAsync(() -> {
                GitEnvironmentService gitService = getGitServiceSafely();
                String gitPath = gitService.detectGitExecutable(syncCfg.getGitExecutablePath());
                if (!gitPath.isEmpty()) {
                    File repoDir = resolveLocalRepoDir(syncCfg);
                    String branch = syncCfg.getRepoBranch().isBlank() ? AppConstants.DEFAULT_CLOUD_SYNC_BRANCH : syncCfg.getRepoBranch();
                    GitEnvironmentService.GitExecResult pullRes = gitService.pullRebase(gitPath, repoDir, branch);
                    if (!pullRes.isSuccess()) {
                        throw new IllegalStateException("Git Pull 失败: " + pullRes.getMergedOutput());
                    }
                    SyncSnapshotAssembler assembler = getSnapshotAssemblerSafely();
                    if (assembler != null) {
                        List<String> allRelPaths = new ArrayList<>();
                        for (ConfigFileType t : ConfigFileType.values()) {
                            allRelPaths.add(t.getFileName());
                        }
                        allRelPaths.add(AppConstants.PLAYBOOKS_FILENAME);
                        allRelPaths.add("app_config.json");
                        assembler.applyWorkingTreeFilesToRepositories(repoDir, allRelPaths);
                    }
                }
            }, AppExecutors.virtualExecutor()).whenComplete((v, ex) -> SwingUtilities.invokeLater(() -> {
                if (ex != null) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    ToastUtils.showError(owner, cause.getMessage());
                } else {
                    ToastUtils.showSuccess(owner, "Git 同步已完成");
                    syncWorkingTreeAndReloadChangesAsync();
                }
            }));
            return;
        }

        openCloudSyncSettings();
    }

    private void handleSyncCompletion(Window owner, SyncResult res, Throwable ex) {
        if (ex != null) {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            ToastUtils.showError(owner, cause.getMessage());
            return;
        }
        if (res == null || res.actionType() == ActionType.CANCELLED) {
            return;
        }
        if (res.success()) {
            if (mainWindow != null && (res.actionType() == ActionType.PULLED || res.actionType() == ActionType.MERGED)) {
                mainWindow.refreshData();
            }
            if (res.message() != null && !res.message().isBlank()) {
                ToastUtils.showSuccess(owner, res.message());
            }
        } else if (res.errorMessage() != null && !res.errorMessage().isBlank()) {
            ToastUtils.showError(owner, res.errorMessage());
        }
    }

    private void openCloudSyncSettings() {
        SettingsDialog.showDialog(resolveOwnerWindow(), SettingsDialog.CARD_CLOUD_SYNC);
    }

    private Window resolveOwnerWindow() {
        return mainWindow != null ? mainWindow : SwingUtilities.getWindowAncestor(this);
    }

    private static File resolveLocalRepoDir(CloudSyncConfig config) {
        String path = (config != null && !config.getGitLocalRepoDir().isBlank())
                ? config.getGitLocalRepoDir()
                : AppConstants.DEFAULT_GIT_LOCAL_REPO_DIR;
        return new File(path);
    }

    private GitEnvironmentService getGitServiceSafely() {
        try {
            GitEnvironmentService s = AppContext.getService(GitEnvironmentService.class);
            return s != null ? s : fallbackGitService;
        } catch (Exception ignored) {
            return fallbackGitService;
        }
    }

    private static CloudSyncService getSyncServiceSafely() {
        try {
            return AppContext.getService(CloudSyncService.class);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static SyncSnapshotAssembler getSnapshotAssemblerSafely() {
        try {
            return AppContext.getService(SyncSnapshotAssembler.class);
        } catch (Exception ignored) {
            return null;
        }
    }

    public JButton getConfigureBtn() {
        return configureBtn;
    }

    public JButton getSmartSyncBtn() {
        return smartSyncBtn;
    }

    public JPanel getStatusCard() {
        return null;
    }

    public JPanel getSubBtnRow() {
        return subBtnRow;
    }

    public JButton getPushBtn() {
        return pushBtn;
    }

    public JButton getPullBtn() {
        return pullBtn;
    }

    public JCheckBox getMasterChangesCheckBox() {
        return masterChangesCheckBox;
    }

    public JLabel getChangesTitleLabel() {
        return changesTitleLabel;
    }

    public JCheckBox getAmendCheckBox() {
        return amendCheckBox;
    }

    public JTextArea getCommitMessageArea() {
        return commitMessageArea;
    }

    public void toggleChangesCollapsed() {
        setChangesCollapsed(!changesCollapsed);
    }

    public void setChangesCollapsed(boolean collapsed) {
        if (this.changesCollapsed == collapsed) {
            return;
        }
        this.changesCollapsed = collapsed;
        if (collapseToggleBtn != null) {
            collapseToggleBtn.setIcon(collapsed ? AppIcons.ARROW.getRotated(0, 14) : AppIcons.ARROW.getRotated(90, 14));
        }
        if (headerRow != null) {
            headerRow.putClientProperty("headerHovered", Boolean.FALSE);
            headerRow.repaint();
        }
        renderChangesRows();
    }

    public boolean isChangesCollapsed() {
        return changesCollapsed;
    }

    public JButton getCollapseToggleBtn() {
        return collapseToggleBtn;
    }

    public List<GitFileChange> getCurrentChanges() {
        return List.copyOf(currentChanges);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            boolean isDark = ThemeUtils.isDark();
            int w = getWidth();
            int h = getHeight();
            int arc = getArc();
            ThemeUtils.paintFloatingCard(g2, w, h, arc, isDark);
            AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.EXPLORER);
            if (renderer.hasWallpaper()) {
                renderer.paintWallpaper(g2, w, h, arc, isDark);
                if (isDark) {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(new Color(255, 255, 255, 12));
                    g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
                }
            }
        } finally {
            g2.dispose();
        }
    }

    /**
     * 内嵌微透圆角卡片容器，自适应深浅主题与区域毛玻璃壁纸（支持静态卡片与输入编辑器卡片两种微透视觉态）。
     */
    private static final class InnerGlassCardPanel extends JPanel {
        private final boolean inputStyle;
        private boolean focused;

        private InnerGlassCardPanel() {
            this(false);
        }

        private InnerGlassCardPanel(boolean inputStyle) {
            this.inputStyle = inputStyle;
            setOpaque(false);
        }

        private void setFocused(boolean focused) {
            if (this.focused != focused) {
                this.focused = focused;
                repaint();
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                boolean hasWallpaper = AreaWallpaperRenderer.forArea(AreaType.EXPLORER).hasWallpaper();
                Color fill;
                if (hasWallpaper) {
                    if (ThemeUtils.isDark()) {
                        fill = focused ? new Color(255, 255, 255, 30) : new Color(255, 255, 255, 22);
                    } else {
                        fill = inputStyle ? ThemeUtils.getGlassInputBackground() : ThemeUtils.getGlassCardBackground();
                    }
                } else {
                    fill = ThemeUtils.isDark() ? new Color(255, 255, 255, 14) : new Color(0, 0, 0, 9);
                }
                Color border;
                if (focused) {
                    border = ThemeUtils.getInfoColor();
                } else if (hasWallpaper) {
                    border = ThemeUtils.isDark() ? new Color(255, 255, 255, 46) : ThemeUtils.getGlassBorderColor();
                } else {
                    border = ThemeUtils.isDark() ? new Color(255, 255, 255, 26) : new Color(0, 0, 0, 20);
                }
                g2.setColor(fill);
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), INNER_CARD_ARC, INNER_CARD_ARC));
                g2.setColor(border);
                g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, INNER_CARD_ARC, INNER_CARD_ARC));
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }

    /**
     * 强制跟随 JScrollPane 视口宽度的列表面板，确保子卡片左右边距 100% 对称。
     */
    private static final class ViewportWidthListPanel extends JPanel implements Scrollable {
        private ViewportWidthListPanel() {
            super(new GridBagLayout());
            setOpaque(false);
        }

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
            return Math.max(32, visibleRect.height - 32);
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
