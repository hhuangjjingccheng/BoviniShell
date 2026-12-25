package com.jgl.bovinishell.ui.editor;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.CloudSyncStateEvent;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.mcp.logging.McpLogAnalyzer;
import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.ssh.SftpService;
import com.jgl.bovinishell.ssh.SftpServiceImpl;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.model.SyncStatus;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.ui.ShortcutManager;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.ui.dialog.GitDiffDialog;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.CaretEvent;
import javax.swing.event.CaretListener;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.Element;
import javax.swing.undo.UndoManager;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.io.File;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.awt.geom.Rectangle2D;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;

/**
 * 远程 SFTP 配置文件在线编辑器面板 (SftpFileEditorPanel)
 * <p>
 * 提供 IDEA 规范的代码编辑体验：
 * <ul>
 *   <li>专业行号边栏 (LineNumberGutter)</li>
 *   <li>高保真配置与脚本语法着色 (FallbackTextAreaUI)</li>
 *   <li>实时修改与脏数据状态追踪 (Dirty Tracker)</li>
 *   <li>快捷键保存 (Ctrl+S / ⌘+S) 与异步 SFTP 上传覆写</li>
 *   <li>内置快捷文本搜索工具栏 (Ctrl+F / ⌘+F)</li>
 *   <li>撤销/重做支持 (UndoManager: Ctrl+Z / ⌘+Z)</li>
 * </ul>
 */
public class SftpFileEditorPanel extends JPanel implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(SftpFileEditorPanel.class);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private volatile SshService sshService;
    private volatile SftpService sftpService;
    private final SessionConfig sessionConfig;
    private final String remotePath;
    private final String fileName;
    private final long fileSize;
    private final File localFile;
    private final Runnable onSavedCallback;

    private JTextArea textArea;
    private JScrollPane scrollPane;
    private LineNumberGutter gutter;
    private UndoManager undoManager;

    private JButton saveBtn;
    private JButton reloadBtn;
    private JButton findBtn;
    private JLabel dirtyBadgeLabel;
    private JLabel statusLabel;
    private JLabel lineColLabel;

    private JPanel searchBar;
    private JTextField searchField;
    private JCheckBox matchCaseCheck;

    private JPanel logInspectorBar;
    private JComboBox<McpLogAnalyzer.LogFilterMode> logFilterCombo;
    private JCheckBox wordWrapCheck;
    private JLabel logSummaryLabel;
    private String fullLogContent = "";
    private McpLogAnalyzer.LogFilterMode activeLogFilter = McpLogAnalyzer.LogFilterMode.ALL;

    private boolean dirty = false;
    private boolean isLoading = false;
    private volatile boolean disposed = false;
    private Consumer<Boolean> onDirtyStateChanged;
    private Runnable onRequestClose;
    private EventBusManager.Subscription cloudSyncSubscription;
    private EventBusManager.Subscription localDataSavedSubscription;

    private String baseContent = "";
    private boolean isGitTracked = false;
    private File gitRepoDir = null;
    private String gitRelativePath = null;
    private Timer diffDebounceTimer;
    private GutterDiffPopup currentDiffPopup;
    private Runnable wallpaperChangeListener;

    public SftpFileEditorPanel(SshService sshService, SessionConfig sessionConfig, String remotePath, String fileName, long fileSize) {
        this.sshService = sshService;
        this.sftpService = sshService != null ? new SftpServiceImpl(sshService) : null;
        this.sessionConfig = sessionConfig;
        this.remotePath = remotePath;
        this.fileName = fileName;
        this.fileSize = fileSize;
        this.localFile = null;
        this.onSavedCallback = null;

        setLayout(new BorderLayout());
        setBackground(ThemeUtils.getCardBackgroundColor());
        setOpaque(false);

        initComponents();
        setupShortcuts();
        DialogWallpaperSupport.syncAreaGlassStyle(searchBar, AreaType.TERMINAL);
        DialogWallpaperSupport.syncAreaGlassStyle(logInspectorBar, AreaType.TERMINAL);
        this.wallpaperChangeListener = () -> {
            DialogWallpaperSupport.syncAreaGlassStyle(searchBar, AreaType.TERMINAL);
            DialogWallpaperSupport.syncAreaGlassStyle(logInspectorBar, AreaType.TERMINAL);
            repaint();
        };
        AreaWallpaperRenderer.forArea(AreaType.TERMINAL).addWeakChangeListener(this, wallpaperChangeListener);
        loadFile();
    }

    /**
     * 构造本地文件（如 Git 工作区 JSON 配置文件、MCP 按天操作日志）在线查看与编辑器面板。
     *
     * @param localFile       本地文件
     * @param onSavedCallback 保存成功后的回调（可为空）
     */
    public SftpFileEditorPanel(File localFile, Runnable onSavedCallback) {
        this.sshService = null;
        this.sftpService = null;
        this.sessionConfig = null;
        this.localFile = localFile;
        this.onSavedCallback = onSavedCallback;
        this.remotePath = localFile != null ? localFile.getAbsolutePath() : "";
        this.fileName = localFile != null ? localFile.getName() : "";
        this.fileSize = (localFile != null && localFile.isFile()) ? localFile.length() : 0L;

        setLayout(new BorderLayout());
        setBackground(ThemeUtils.getCardBackgroundColor());
        setOpaque(false);

        initComponents();
        setupShortcuts();
        DialogWallpaperSupport.syncAreaGlassStyle(searchBar, AreaType.TERMINAL);
        DialogWallpaperSupport.syncAreaGlassStyle(logInspectorBar, AreaType.TERMINAL);
        this.wallpaperChangeListener = () -> {
            DialogWallpaperSupport.syncAreaGlassStyle(searchBar, AreaType.TERMINAL);
            DialogWallpaperSupport.syncAreaGlassStyle(logInspectorBar, AreaType.TERMINAL);
            repaint();
        };
        AreaWallpaperRenderer.forArea(AreaType.TERMINAL).addWeakChangeListener(this, wallpaperChangeListener);
        initLocalFileSyncSubscriptions();
        loadFile();
    }

    private void initLocalFileSyncSubscriptions() {
        if (localFile == null) {
            return;
        }
        try {
            this.cloudSyncSubscription = EventBusManager.subscribeWeak(
                    this, CloudSyncStateEvent.class, SftpFileEditorPanel::onCloudSyncStateChanged);
            this.localDataSavedSubscription = EventBusManager.subscribeWeak(
                    this, LocalDataSavedEvent.class, SftpFileEditorPanel::onLocalDataSaved);
        } catch (Exception ex) {
            log.trace("订阅本地文件同步事件失败: {}", ex.getMessage());
        }
    }

    private void onCloudSyncStateChanged(CloudSyncStateEvent event) {
        if (event != null && event.getStatus() != SyncStatus.SYNCING) {
            refreshLocalFileAndGitDiffAsync();
        }
    }

    private void onLocalDataSaved(LocalDataSavedEvent event) {
        refreshLocalFileAndGitDiffAsync();
    }

    private boolean isLogFile() {
        return fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".log");
    }

    private void initComponents() {
        // 1. 顶栏操作区
        JPanel headerPanel = new JPanel(new BorderLayout(8, 0));
        headerPanel.setBackground(ThemeUtils.getCardBackgroundColor());
        headerPanel.setOpaque(false);
        headerPanel.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        headerPanel.setBorder(ThemeUtils.createHeaderBorder());

        // 顶栏左侧：图标 + 文件名 + [未保存] 徽标 (固定宽度) + 路径 (弹性省略，避免与右侧图标重叠)
        JPanel leftHeader = new JPanel(new BorderLayout(6, 0));
        leftHeader.setOpaque(false);

        JPanel titleGroup = new JPanel(new GridBagLayout());
        titleGroup.setOpaque(false);

        JLabel fileIcon = new JLabel(AppIcons.FILE.get(AppIcons.SIZE_SMALL));
        fileIcon.setVerticalAlignment(SwingConstants.CENTER);

        JLabel nameLabel = new JLabel(fileName);
        nameLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        nameLabel.setForeground(UIManager.getColor("Label.foreground"));
        nameLabel.setVerticalAlignment(SwingConstants.CENTER);

        dirtyBadgeLabel = new JLabel(I18nUtils.getString(I18nKeys.EDITOR_UI_DIRTY_BADGE));
        dirtyBadgeLabel.setFont(FontUtils.getUIFont(Font.BOLD, 10.5f));
        dirtyBadgeLabel.setForeground(ThemeUtils.getDangerColor());
        dirtyBadgeLabel.setVisible(false);
        dirtyBadgeLabel.setVerticalAlignment(SwingConstants.CENTER);

        GridBagConstraints gbcLeft = new GridBagConstraints();
        gbcLeft.gridy = 0;
        gbcLeft.anchor = GridBagConstraints.CENTER;
        gbcLeft.insets = new Insets(0, 0, 0, 6);
        titleGroup.add(fileIcon, gbcLeft);
        titleGroup.add(nameLabel, gbcLeft);
        gbcLeft.insets = new Insets(0, 0, 0, 0);
        titleGroup.add(dirtyBadgeLabel, gbcLeft);

        JLabel pathLabel = new JLabel(remotePath);
        pathLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        pathLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        pathLabel.setToolTipText((localFile != null
                ? I18nUtils.getString(I18nKeys.EDITOR_UI_LOCAL_PATH_PREFIX)
                : I18nUtils.getString(I18nKeys.EDITOR_UI_REMOTE_PATH_PREFIX)) + remotePath);
        pathLabel.setVerticalAlignment(SwingConstants.CENTER);
        pathLabel.setMinimumSize(new Dimension(0, 16));

        leftHeader.add(titleGroup, BorderLayout.WEST);
        leftHeader.add(pathLabel, BorderLayout.CENTER);

        // 顶栏右侧操作按钮组：远端文件展示保存、刷新重载、快速查找；本地日志保留刷新重载与快速查找
        JPanel rightHeader = new JPanel(new GridBagLayout());
        rightHeader.setOpaque(false);

        saveBtn = createHeaderBtn(AppIcons.UPLOAD, "保存文件到服务器 (Ctrl+S / ⌘+S)");
        saveBtn.addActionListener(e -> saveFile());

        reloadBtn = createHeaderBtn(AppIcons.REFRESH,
                localFile != null ? "从磁盘重新载入最新日志内容" : "从远程服务器重新载入最新文件内容");
        reloadBtn.addActionListener(e -> reloadFile());

        findBtn = createHeaderBtn(AppIcons.SEARCH, "快速查找 (Ctrl+F / ⌘+F)");
        findBtn.addActionListener(e -> toggleSearchBar());

        GridBagConstraints gbcRight = new GridBagConstraints();
        gbcRight.gridy = 0;
        gbcRight.anchor = GridBagConstraints.CENTER;
        if (localFile != null) {
            saveBtn.setVisible(false);
            if (isLogFile()) {
                gbcRight.insets = new Insets(0, 0, 0, 4);
                rightHeader.add(reloadBtn, gbcRight);
            } else {
                reloadBtn.setVisible(false);
            }
        } else {
            gbcRight.insets = new Insets(0, 0, 0, 4);
            rightHeader.add(saveBtn, gbcRight);
            rightHeader.add(reloadBtn, gbcRight);
        }
        gbcRight.insets = new Insets(0, 0, 0, 0);
        rightHeader.add(findBtn, gbcRight);

        headerPanel.add(leftHeader, BorderLayout.CENTER);
        headerPanel.add(rightHeader, BorderLayout.EAST);
        add(headerPanel, BorderLayout.NORTH);

        // 2. 中央编辑区
        textArea = new JTextArea();
        if (isLogFile()) {
            FallbackTextAreaUI.applyLogSyntax(textArea);
            textArea.setLineWrap(true);
            textArea.setWrapStyleWord(true);
        } else {
            FallbackTextAreaUI.applyShellSyntax(textArea);
        }
        textArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 13f));
        textArea.setTabSize(4);
        textArea.setBackground(ThemeUtils.getCardBackgroundColor());
        textArea.setOpaque(false);
        textArea.setForeground(UIManager.getColor("Label.foreground"));
        textArea.setCaretColor(UIManager.getColor("Label.foreground"));
        textArea.setBorder(new EmptyBorder(4, 6, 4, 6));

        undoManager = new UndoManager();
        textArea.getDocument().addUndoableEditListener(e -> undoManager.addEdit(e.getEdit()));

        scrollPane = new JScrollPane(textArea);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.setBackground(ThemeUtils.getCardBackgroundColor());
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setBackground(ThemeUtils.getCardBackgroundColor());
        scrollPane.getViewport().setOpaque(false);
        scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);

        diffDebounceTimer = new Timer(150, e -> doRecomputeDiff());
        diffDebounceTimer.setRepeats(false);

        gutter = new LineNumberGutter(textArea);
        gutter.setOnChunkClicked(this::showGutterDiffPopup);
        gutter.setOnChunkDoubleClicked(this::openFullDiffDialog);
        scrollPane.setRowHeaderView(gutter);
        if (scrollPane.getRowHeader() != null) {
            scrollPane.getRowHeader().setOpaque(false);
        }

        // SRE 日志巡检条 + 搜索工具条
        initLogInspectorBar();
        initSearchBar();

        JPanel northBars = new JPanel();
        northBars.setLayout(new BoxLayout(northBars, BoxLayout.Y_AXIS));
        northBars.setOpaque(false);
        northBars.add(logInspectorBar);
        northBars.add(searchBar);

        JPanel centerPanel = new JPanel(new BorderLayout());
        centerPanel.setOpaque(false);
        centerPanel.add(northBars, BorderLayout.NORTH);
        centerPanel.add(scrollPane, BorderLayout.CENTER);
        add(centerPanel, BorderLayout.CENTER);

        // 3. 底栏状态区
        JPanel bottomBar = new JPanel(new BorderLayout(8, 0));
        bottomBar.setBackground(ThemeUtils.getCardBackgroundColor());
        bottomBar.setOpaque(false);
        bottomBar.setPreferredSize(new Dimension(-1, 24));
        bottomBar.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createDynamicMatteBorder(1, 0, 0, 0, ThemeUtils::getHeaderSeparatorColor),
                new EmptyBorder(0, 10, 0, 10)
        ));

        statusLabel = new JLabel(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_READY));
        statusLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        statusLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        lineColLabel = new JLabel(I18nUtils.getString(I18nKeys.EDITOR_UI_LINE_COL, 1, 1, formatSize(fileSize)));
        lineColLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        lineColLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        bottomBar.add(statusLabel, BorderLayout.WEST);
        bottomBar.add(lineColLabel, BorderLayout.EAST);
        add(bottomBar, BorderLayout.SOUTH);

        // 监听输入以更新光标行列与脏状态
        textArea.addCaretListener(new CaretListener() {
            @Override
            public void caretUpdate(CaretEvent e) {
                updateCaretPosition();
            }
        });

        textArea.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                onTextChanged();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                onTextChanged();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                onTextChanged();
            }
        });
    }

    @Override
    public void refreshTheme() {
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        Color fg = UIManager.getColor("Label.foreground");
        Color muted = UIManager.getColor("Label.disabledForeground");
        if (textArea != null) {
            textArea.setBackground(cardBg);
            if (fg != null) {
                textArea.setForeground(fg);
                textArea.setCaretColor(fg);
            }
        }
        if (scrollPane != null) {
            scrollPane.setBackground(cardBg);
            scrollPane.getViewport().setBackground(cardBg);
        }
        if (searchBar != null) {
            searchBar.setBackground(cardBg);
        }
        if (logInspectorBar != null) {
            logInspectorBar.setBackground(cardBg);
        }
        if (logSummaryLabel != null && muted != null) {
            logSummaryLabel.setForeground(muted);
        }
        if (dirtyBadgeLabel != null) {
            dirtyBadgeLabel.setForeground(ThemeUtils.getDangerColor());
        }
        if (statusLabel != null && muted != null) {
            statusLabel.setForeground(muted);
        }
        if (lineColLabel != null && muted != null) {
            lineColLabel.setForeground(muted);
        }
        if (gutter != null) {
            gutter.repaint();
        }
        repaint();
    }

    private void initLogInspectorBar() {
        logInspectorBar = new JPanel(new BorderLayout(12, 0));
        logInspectorBar.setBackground(ThemeUtils.getCardBackgroundColor());
        logInspectorBar.setOpaque(false);
        logInspectorBar.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createDynamicMatteBorder(0, 0, 1, 0, ThemeUtils::getHeaderSeparatorColor),
                new EmptyBorder(3, 8, 3, 10)
        ));
        logInspectorBar.setVisible(isLogFile());

        JPanel leftControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        leftControls.setOpaque(false);

        JLabel filterLbl = new JLabel(I18nUtils.getString(I18nKeys.EDITOR_UI_LABEL_VIEW));
        filterLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        filterLbl.setForeground(UIManager.getColor("Label.disabledForeground"));

        logFilterCombo = new JComboBox<>(McpLogAnalyzer.LogFilterMode.values());
        logFilterCombo.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        logFilterCombo.setFocusable(false);
        logFilterCombo.addActionListener(e -> {
            McpLogAnalyzer.LogFilterMode selected = (McpLogAnalyzer.LogFilterMode) logFilterCombo.getSelectedItem();
            if (selected != null && selected != activeLogFilter) {
                setLogFilterMode(selected);
            }
        });

        JButton prevErrBtn = new JButton(I18nUtils.getString(I18nKeys.EDITOR_UI_BTN_PREV_ERR), AppIcons.ARROW_UP.get(AppIcons.SIZE_TINY));
        prevErrBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        prevErrBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        prevErrBtn.setFocusable(false);
        prevErrBtn.setToolTipText(I18nUtils.getString(I18nKeys.EDITOR_UI_TOOLTIP_PREV_ERR));
        prevErrBtn.addActionListener(e -> jumpToNextError(false));

        JButton nextErrBtn = new JButton(I18nUtils.getString(I18nKeys.EDITOR_UI_BTN_NEXT_ERR), AppIcons.ARROW_DOWN.get(AppIcons.SIZE_TINY));
        nextErrBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        nextErrBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        nextErrBtn.setFocusable(false);
        nextErrBtn.setToolTipText(I18nUtils.getString(I18nKeys.EDITOR_UI_TOOLTIP_NEXT_ERR));
        nextErrBtn.addActionListener(e -> jumpToNextError(true));

        JButton tailBtn = new JButton(I18nUtils.getString(I18nKeys.EDITOR_UI_BTN_TAIL_LATEST));
        tailBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        tailBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        tailBtn.setFocusable(false);
        tailBtn.setToolTipText(I18nUtils.getString(I18nKeys.EDITOR_UI_TOOLTIP_TAIL_LATEST));
        tailBtn.addActionListener(e -> jumpToLogTail());

        wordWrapCheck = new JCheckBox(I18nUtils.getString(I18nKeys.EDITOR_UI_CHECK_WORD_WRAP), isLogFile());
        wordWrapCheck.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        wordWrapCheck.setOpaque(false);
        wordWrapCheck.setFocusable(false);
        wordWrapCheck.addActionListener(e -> {
            boolean wrap = wordWrapCheck.isSelected();
            textArea.setLineWrap(wrap);
            textArea.setWrapStyleWord(wrap);
            if (gutter != null) {
                SwingUtilities.invokeLater(gutter::syncSize);
            }
        });

        leftControls.add(filterLbl);
        leftControls.add(logFilterCombo);
        leftControls.add(prevErrBtn);
        leftControls.add(nextErrBtn);
        leftControls.add(tailBtn);
        leftControls.add(wordWrapCheck);

        logSummaryLabel = new JLabel("");
        logSummaryLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        logSummaryLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        logSummaryLabel.setHorizontalAlignment(SwingConstants.RIGHT);
        logSummaryLabel.setMinimumSize(new Dimension(0, 16));
        logSummaryLabel.setBorder(new EmptyBorder(0, 8, 0, 0));

        logInspectorBar.add(leftControls, BorderLayout.WEST);
        logInspectorBar.add(logSummaryLabel, BorderLayout.CENTER);
    }

    /**
     * 切换日志查看器的过滤视图（不会修改磁盘原文件；非全量视图下自动锁定只读以防误改写）。
     */
    public void setLogFilterMode(McpLogAnalyzer.LogFilterMode mode) {
        McpLogAnalyzer.LogFilterMode effective = mode != null ? mode : McpLogAnalyzer.LogFilterMode.ALL;
        this.activeLogFilter = effective;
        if (logFilterCombo != null && logFilterCombo.getSelectedItem() != effective) {
            logFilterCombo.setSelectedItem(effective);
        }
        if (!isLogFile()) {
            return;
        }
        String display = (effective == McpLogAnalyzer.LogFilterMode.ALL)
                ? fullLogContent
                : McpLogAnalyzer.filterContent(fullLogContent, effective);
        boolean prevLoading = isLoading;
        isLoading = true;
        try {
            textArea.setEditable(effective == McpLogAnalyzer.LogFilterMode.ALL);
            textArea.setText(display);
            textArea.setCaretPosition(0);
            updateCaretPosition();
            if (gutter != null) {
                SwingUtilities.invokeLater(gutter::syncSize);
            }
            if (effective == McpLogAnalyzer.LogFilterMode.ALL) {
                statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_FULL_LOG_RESTORED));
            } else {
                statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_FILTERED_VIEW, effective.getDisplayName()));
            }
        } finally {
            isLoading = prevLoading;
        }
    }

    public McpLogAnalyzer.LogFilterMode getLogFilterMode() {
        return activeLogFilter;
    }

    public boolean isLogInspectorBarVisible() {
        return logInspectorBar != null && logInspectorBar.isVisible();
    }

    /**
     * 在当前显示的日志中跳转到上一条或下一条异常 / 告警 / 拦截条目，并高亮整个条目块。
     */
    public boolean jumpToNextError(boolean forward) {
        if (textArea == null) {
            return false;
        }
        String text = textArea.getText();
        if (text == null || text.isEmpty()) {
            return false;
        }
        int currentLine = 0;
        try {
            currentLine = textArea.getLineOfOffset(textArea.getCaretPosition());
        } catch (Exception ignored) {
        }
        int targetLine = McpLogAnalyzer.findNextErrorOrWarnLine(text, currentLine, forward);
        if (targetLine < 0) {
            statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_NO_ISSUES));
            return false;
        }
        try {
            String[] lines = text.replace("\r\n", "\n").split("\n", -1);
            int endLine = Math.clamp(McpOperationFileLogger.findBlockEndLine(lines, targetLine), targetLine, Math.max(0, textArea.getLineCount() - 1));
            int selStart = textArea.getLineStartOffset(targetLine);
            int selEnd = textArea.getLineEndOffset(endLine);
            if (selEnd > selStart && selEnd <= text.length() && text.charAt(selEnd - 1) == '\n') {
                selEnd--;
            }
            if (selEnd > selStart) {
                textArea.setCaretPosition(selEnd);
                textArea.moveCaretPosition(selStart);
            } else {
                textArea.setCaretPosition(selStart);
            }
            updateCaretPosition();
            statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_JUMPED_ISSUE, (targetLine + 1)));
            SwingUtilities.invokeLater(() -> scrollOffsetIntoView(selStart));
            return true;
        } catch (Exception e) {
            log.debug("跳转异常日志失败: {}", e.getMessage());
            return false;
        }
    }

    private void jumpToLogTail() {
        if (textArea == null) {
            return;
        }
        int len = textArea.getDocument().getLength();
        textArea.setCaretPosition(len);
        updateCaretPosition();
        SwingUtilities.invokeLater(() -> scrollOffsetIntoView(len));
    }

    private void refreshLogSummary(String rawContent) {
        this.fullLogContent = rawContent != null ? rawContent : "";
        if (logSummaryLabel != null && isLogFile()) {
            McpLogAnalyzer.LogSummary summary = McpLogAnalyzer.summarize(this.fullLogContent);
            String badge = summary.formatBadgeText();
            logSummaryLabel.setText(badge);
            logSummaryLabel.setToolTipText(badge);
        }
    }

    private void initSearchBar() {
        searchBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        searchBar.setBackground(ThemeUtils.getCardBackgroundColor());
        searchBar.setOpaque(false);
        searchBar.setBorder(ThemeUtils.createDynamicMatteBorder(0, 0, 1, 0, ThemeUtils::getHeaderSeparatorColor));
        searchBar.setVisible(false);

        JLabel searchIcon = new JLabel(AppIcons.SEARCH.get(AppIcons.SIZE_TINY));
        searchField = new JTextField(18);
        searchField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        searchField.putClientProperty("JTextField.placeholderText", "查找关键字...");
        searchField.addActionListener(e -> findNext(true));

        JButton prevBtn = new JButton(I18nUtils.getString(I18nKeys.EDITOR_UI_BTN_PREV_MATCH));
        prevBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        prevBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        prevBtn.addActionListener(e -> findNext(false));

        JButton nextBtn = new JButton(I18nUtils.getString(I18nKeys.EDITOR_UI_BTN_NEXT_MATCH));
        nextBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        nextBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        nextBtn.addActionListener(e -> findNext(true));

        matchCaseCheck = new JCheckBox(I18nUtils.getString(I18nKeys.EDITOR_UI_CHECK_MATCH_CASE));
        matchCaseCheck.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        matchCaseCheck.setOpaque(false);

        JButton closeSearchBtn = new JButton(AppIcons.CLOSE_SMALL.get(AppIcons.SIZE_TINY));
        closeSearchBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        closeSearchBtn.addActionListener(e -> {
            searchBar.setVisible(false);
            textArea.requestFocusInWindow();
        });

        searchBar.add(searchIcon);
        searchBar.add(searchField);
        searchBar.add(prevBtn);
        searchBar.add(nextBtn);
        searchBar.add(matchCaseCheck);
        searchBar.add(closeSearchBtn);
    }

    private void setupShortcuts() {
        // 保存快捷键 (Ctrl+S / ⌘+S)
        int shortcutMask = ShortcutManager.getMenuShortcutMask();
        KeyStroke saveKey = KeyStroke.getKeyStroke(KeyEvent.VK_S, shortcutMask);
        KeyStroke saveCmdKey = KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.META_DOWN_MASK);
        KeyStroke saveCtrlKey = KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK);

        Action saveAction = new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                saveFile();
            }
        };

        // 绑定在整个面板及其所有祖先与全局窗口焦点中
        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(saveKey, "saveAction");
        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(saveCmdKey, "saveAction");
        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(saveCtrlKey, "saveAction");
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(saveKey, "saveAction");
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(saveCmdKey, "saveAction");
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(saveCtrlKey, "saveAction");
        getActionMap().put("saveAction", saveAction);

        // 直接绑定在文本编辑框上 (WHEN_FOCUSED)
        textArea.getInputMap(JComponent.WHEN_FOCUSED).put(saveKey, "saveAction");
        textArea.getInputMap(JComponent.WHEN_FOCUSED).put(saveCmdKey, "saveAction");
        textArea.getInputMap(JComponent.WHEN_FOCUSED).put(saveCtrlKey, "saveAction");
        textArea.getActionMap().put("saveAction", saveAction);

        // 查找快捷键 (Ctrl+F / ⌘+F)
        KeyStroke findKey = KeyStroke.getKeyStroke(KeyEvent.VK_F, shortcutMask);
        KeyStroke findCmdKey = KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.META_DOWN_MASK);
        KeyStroke findCtrlKey = KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK);

        Action findAction = new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                toggleSearchBar();
            }
        };

        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(findKey, "findAction");
        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(findCmdKey, "findAction");
        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(findCtrlKey, "findAction");
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(findKey, "findAction");
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(findCmdKey, "findAction");
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(findCtrlKey, "findAction");
        getActionMap().put("findAction", findAction);

        textArea.getInputMap(JComponent.WHEN_FOCUSED).put(findKey, "findAction");
        textArea.getInputMap(JComponent.WHEN_FOCUSED).put(findCmdKey, "findAction");
        textArea.getInputMap(JComponent.WHEN_FOCUSED).put(findCtrlKey, "findAction");
        textArea.getActionMap().put("findAction", findAction);

        // 底层 KeyListener 拦截，作为全局零死角保障（确保在 macOS 下 Command+S / Command+F 立即响应）
        textArea.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_S && (e.isMetaDown() || e.isControlDown())) {
                    e.consume();
                    saveFile();
                } else if (e.getKeyCode() == KeyEvent.VK_F && (e.isMetaDown() || e.isControlDown())) {
                    e.consume();
                    toggleSearchBar();
                }
            }
        });

        // 撤销 / 重做 (Ctrl+Z / Ctrl+Y / ⌘+Z / ⌘+Shift+Z)
        KeyStroke undoKey = KeyStroke.getKeyStroke(KeyEvent.VK_Z, shortcutMask);
        KeyStroke undoCmdKey = KeyStroke.getKeyStroke(KeyEvent.VK_Z, InputEvent.META_DOWN_MASK);
        KeyStroke undoCtrlKey = KeyStroke.getKeyStroke(KeyEvent.VK_Z, InputEvent.CTRL_DOWN_MASK);
        Action undoAction = new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (undoManager.canUndo()) undoManager.undo();
            }
        };
        textArea.getInputMap(JComponent.WHEN_FOCUSED).put(undoKey, "undoAction");
        textArea.getInputMap(JComponent.WHEN_FOCUSED).put(undoCmdKey, "undoAction");
        textArea.getInputMap(JComponent.WHEN_FOCUSED).put(undoCtrlKey, "undoAction");
        textArea.getActionMap().put("undoAction", undoAction);

        KeyStroke redoKey = KeyStroke.getKeyStroke(KeyEvent.VK_Y, shortcutMask);
        KeyStroke redoCmdKey = KeyStroke.getKeyStroke(KeyEvent.VK_Y, InputEvent.META_DOWN_MASK);
        KeyStroke redoCtrlKey = KeyStroke.getKeyStroke(KeyEvent.VK_Y, InputEvent.CTRL_DOWN_MASK);
        KeyStroke redoShiftCmdKey = KeyStroke.getKeyStroke(KeyEvent.VK_Z, InputEvent.META_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK);
        KeyStroke redoShiftCtrlKey = KeyStroke.getKeyStroke(KeyEvent.VK_Z, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK);
        Action redoAction = new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (undoManager.canRedo()) undoManager.redo();
            }
        };
        textArea.getInputMap(JComponent.WHEN_FOCUSED).put(redoKey, "redoAction");
        textArea.getInputMap(JComponent.WHEN_FOCUSED).put(redoCmdKey, "redoAction");
        textArea.getInputMap(JComponent.WHEN_FOCUSED).put(redoCtrlKey, "redoAction");
        textArea.getInputMap(JComponent.WHEN_FOCUSED).put(redoShiftCmdKey, "redoAction");
        textArea.getInputMap(JComponent.WHEN_FOCUSED).put(redoShiftCtrlKey, "redoAction");
        textArea.getActionMap().put("redoAction", redoAction);

        // ESC 关闭搜索栏
        KeyStroke escKey = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);
        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(escKey, "closeSearch");
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(escKey, "closeSearch");
        getActionMap().put("closeSearch", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (searchBar.isVisible()) {
                    searchBar.setVisible(false);
                    textArea.requestFocusInWindow();
                }
            }
        });
    }

    /**
     * 宿主终端会话原地重连后，同步切换为最新的活跃 SSH/SFTP 服务句柄，避免继续引用已关闭的旧会话。
     */
    public void rebindSshService(SshService newSshService) {
        if (localFile != null || newSshService == null || newSshService == this.sshService) {
            return;
        }
        this.sshService = newSshService;
        this.sftpService = new SftpServiceImpl(newSshService);
    }

    public void loadFile() {
        if (isLoading) return;
        if (localFile != null) {
            isLoading = true;
            try {
                if (localFile.isFile() && localFile.length() > SftpServiceImpl.MAX_READ_TEXT_FILE_BYTES) {
                    statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_FILE_TOO_LARGE,
                            String.format("%.2f", localFile.length() / (1024.0 * 1024.0))));
                    return;
                }
                String content = localFile.isFile()
                        ? Files.readString(localFile.toPath(), StandardCharsets.UTF_8)
                        : "";
                refreshLogSummary(content);
                String displayContent = (isLogFile() && activeLogFilter != McpLogAnalyzer.LogFilterMode.ALL)
                        ? McpLogAnalyzer.filterContent(content, activeLogFilter)
                        : content;
                textArea.setEditable(!isLogFile() || activeLogFilter == McpLogAnalyzer.LogFilterMode.ALL);
                textArea.setText(displayContent);
                textArea.setCaretPosition(0);
                undoManager.discardAllEdits();
                setDirty(false);
                saveBtn.setEnabled(true);
                reloadBtn.setEnabled(true);
                statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_LOADED, LocalTime.now().format(TIME_FMT)));
                updateCaretPosition();
                findAndInitGitTracking(content);
                if (gutter != null) {
                    SwingUtilities.invokeLater(gutter::syncSize);
                }
            } catch (Exception ex) {
                statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_LOAD_FAILED, ex.getMessage()));
            } finally {
                isLoading = false;
            }
            return;
        }
        SshService activeSsh = this.sshService;
        SftpService activeSftp = this.sftpService;
        if (activeSsh == null || activeSftp == null || !activeSsh.isConnected()
                || activeSsh.getSession() == null || activeSsh.getSession().isClosed()) {
            statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_DISCONNECTED));
            return;
        }
        isLoading = true;
        statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_LOADING_REMOTE, fileName));
        saveBtn.setEnabled(false);
        reloadBtn.setEnabled(false);

        activeSftp.readTextFile(remotePath).thenAccept(content -> {
            SwingUtilities.invokeLater(() -> {
                isLoading = false;
                refreshLogSummary(content);
                String displayContent = (isLogFile() && activeLogFilter != McpLogAnalyzer.LogFilterMode.ALL)
                        ? McpLogAnalyzer.filterContent(content, activeLogFilter)
                        : content;
                textArea.setEditable(!isLogFile() || activeLogFilter == McpLogAnalyzer.LogFilterMode.ALL);
                textArea.setText(displayContent);
                textArea.setCaretPosition(0);
                undoManager.discardAllEdits();
                setDirty(false);
                saveBtn.setEnabled(true);
                reloadBtn.setEnabled(true);
                statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_LOADED, LocalTime.now().format(TIME_FMT)));
                updateCaretPosition();
                findAndInitGitTracking(content);
            });
        }).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            String causeMsg = cause.getMessage() != null ? cause.getMessage() : cause.toString();
            if (causeMsg.contains("SSH session is not active")) {
                log.warn("Failed to load remote file {} (SSH session is not active)", remotePath);
            } else {
                log.error("Failed to load remote file {}: {}", remotePath, causeMsg, cause);
            }
            SwingUtilities.invokeLater(() -> {
                isLoading = false;
                saveBtn.setEnabled(true);
                reloadBtn.setEnabled(true);
                statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_LOAD_FAILED, causeMsg));
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.EDITOR_UI_TOAST_READ_REMOTE_FAILED, causeMsg));
            });
            return null;
        });
    }

    /**
     * 当编辑器无未保存修改时，静默从磁盘重新加载最新内容。
     */
    public void reloadIfClean() {
        if (!dirty) {
            loadFile();
        }
    }

    public void saveFile() {
        if (isLoading) return;
        if (isLogFile() && activeLogFilter != McpLogAnalyzer.LogFilterMode.ALL) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.EDITOR_UI_TOAST_READONLY_FILTER));
            return;
        }
        if (localFile != null) {
            CompletableFuture.runAsync(() -> {
                try {
                    String content = textArea.getText();
                    Files.writeString(localFile.toPath(), content, StandardCharsets.UTF_8);
                    SwingUtilities.invokeLater(() -> {
                        setDirty(false);
                        String timeStr = LocalTime.now().format(TIME_FMT);
                        statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_SAVED_TIME, timeStr));
                        if (onSavedCallback != null) {
                            onSavedCallback.run();
                        }
                        if (!isGitTracked) {
                            this.baseContent = content;
                        }
                        triggerRecomputeDiff();
                        ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.EDITOR_UI_TOAST_SAVED_LOCAL, fileName));
                    });
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> {
                        statusLabel.setText("保存失败: " + ex.getMessage());
                        ToastUtils.showError(this, "保存文件失败: " + ex.getMessage());
                    });
                }
            }, AppExecutors.io());
            return;
        }
        SshService activeSsh = this.sshService;
        SftpService activeSftp = this.sftpService;
        if (activeSsh == null || activeSftp == null || !activeSsh.isConnected()
                || activeSsh.getSession() == null || activeSsh.getSession().isClosed()) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.EDITOR_UI_TOAST_DISCONNECTED_CANNOT_SAVE));
            return;
        }
        String content = textArea.getText();
        statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_SAVING_REMOTE));
        saveBtn.setEnabled(false);

        activeSftp.writeTextFile(remotePath, content).thenRun(() -> {
            SwingUtilities.invokeLater(() -> {
                setDirty(false);
                saveBtn.setEnabled(true);
                String timeStr = LocalTime.now().format(TIME_FMT);
                statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_SAVED_TIME, timeStr));
                if (!isGitTracked) {
                    this.baseContent = content;
                }
                triggerRecomputeDiff();
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.EDITOR_UI_TOAST_SAVED_REMOTE, fileName));
            });
        }).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            log.error("Failed to save remote file {}: {}", remotePath, cause.getMessage(), cause);
            SwingUtilities.invokeLater(() -> {
                saveBtn.setEnabled(true);
                statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_SAVE_FAILED, cause.getMessage()));
                JOptionPane.showMessageDialog(this,
                        "保存文件失败:\n" + cause.getMessage(),
                        "保存错误",
                        JOptionPane.ERROR_MESSAGE);
            });
            return null;
        });
    }

    public void reloadFile() {
        if (dirty) {
            int option = JOptionPane.showConfirmDialog(this,
                    "当前文件已被修改，重新加载将丢失所有未保存更改。\n是否继续？",
                    "确认重新加载",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE);
            if (option != JOptionPane.YES_OPTION) {
                return;
            }
        }
        loadFile();
    }

    /**
     * 释放编辑器持有的全局监听器与定时器资源，杜绝内存泄漏。
     */
    public void dispose() {
        disposed = true;
        if (cloudSyncSubscription != null) {
            cloudSyncSubscription.unsubscribe();
            cloudSyncSubscription = null;
        }
        if (localDataSavedSubscription != null) {
            localDataSavedSubscription.unsubscribe();
            localDataSavedSubscription = null;
        }
        if (wallpaperChangeListener != null) {
            AreaWallpaperRenderer.forArea(AreaType.TERMINAL).removeChangeListener(wallpaperChangeListener);
            wallpaperChangeListener = null;
        }
        if (diffDebounceTimer != null && diffDebounceTimer.isRunning()) {
            diffDebounceTimer.stop();
        }
        if (undoManager != null) {
            undoManager.discardAllEdits();
        }
        if (textArea != null) {
            textArea.setText("");
        }
    }

    /**
     * 校验关闭：若有未保存更改，弹出确认对话框
     *
     * @return true 允许关闭；false 取消关闭
     */
    public boolean confirmClose() {
        if (!dirty) {
            return true;
        }
        Object[] options = new Object[]{"保存", "不保存", "取消"};
        int option = JOptionPane.showOptionDialog(
                this,
                "文件 \"" + fileName + "\" 已被修改，是否在关闭前保存？",
                "未保存的更改",
                JOptionPane.YES_NO_CANCEL_OPTION,
                JOptionPane.WARNING_MESSAGE,
                null,
                options,
                options[0]
        );

        if (option == 0) { // 保存
            return saveFileSync();
        } else if (option == 1) { // 不保存
            return true;
        } else { // 取消
            return false;
        }
    }

    /**
     * 同步保存文件（用于关闭标签页前需要阻塞确认保存结果的场景）
     *
     * @return true 保存成功；false 保存失败
     */
    public boolean saveFileSync() {
        if (isLogFile() && activeLogFilter != McpLogAnalyzer.LogFilterMode.ALL) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.EDITOR_UI_TOAST_READONLY_FILTER));
            return false;
        }
        if (localFile != null) {
            try {
                String content = textArea.getText();
                Files.writeString(localFile.toPath(), content, StandardCharsets.UTF_8);
                setDirty(false);
                String timeStr = LocalTime.now().format(TIME_FMT);
                statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_SAVED_TIME, timeStr));
                if (onSavedCallback != null) {
                    onSavedCallback.run();
                }
                if (!isGitTracked) {
                    this.baseContent = content;
                }
                triggerRecomputeDiff();
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.EDITOR_UI_TOAST_SAVED_LOCAL, fileName));
                return true;
            } catch (Exception ex) {
                statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_SAVE_FAILED, ex.getMessage()));
                ToastUtils.showError(this, I18nUtils.getString(I18nKeys.EDITOR_UI_TOAST_SAVE_FAILED, ex.getMessage()));
                return false;
            }
        }
        if (sshService == null || !sshService.isConnected()) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.EDITOR_UI_TOAST_DISCONNECTED_CANNOT_SAVE));
            return false;
        }

        // [P0-UI-03] 远程文件保存：利用模态事件泵或异步任务等待，杜绝 EDT 纯阻塞卡死
        final boolean[] success = new boolean[]{false};
        final String[] errorMsg = new String[]{null};
        String content = textArea.getText();
        statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_SAVING_REMOTE));

        if (GraphicsEnvironment.isHeadless() || !SwingUtilities.isEventDispatchThread()) {
            try {
                sftpService.writeTextFile(remotePath, content).get(10, TimeUnit.SECONDS);
                success[0] = true;
            } catch (Exception ex) {
                Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                errorMsg[0] = cause.getMessage();
            }
        } else {
            Window owner = SwingUtilities.getWindowAncestor(this);
            JDialog progressDialog = new JDialog(owner, "正在保存", Dialog.ModalityType.APPLICATION_MODAL);
            progressDialog.setUndecorated(true);
            progressDialog.getRootPane().setBorder(BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1));
            JPanel box = new JPanel(new BorderLayout(10, 10));
            box.setBorder(new EmptyBorder(16, 20, 16, 20));
            JLabel info = new JLabel(I18nUtils.getString(I18nKeys.EDITOR_UI_LABEL_SAVING_REMOTE_FILE, fileName));
            info.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
            JProgressBar bar = new JProgressBar();
            bar.setIndeterminate(true);
            box.add(info, BorderLayout.NORTH);
            box.add(bar, BorderLayout.CENTER);
            progressDialog.setContentPane(box);
            progressDialog.pack();
            progressDialog.setLocationRelativeTo(owner);

            CompletableFuture<Void> future = sftpService.writeTextFile(remotePath, content);
            future.whenComplete((res, ex) -> {
                if (ex != null) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    errorMsg[0] = cause.getMessage();
                } else {
                    success[0] = true;
                }
                SwingUtilities.invokeLater(progressDialog::dispose);
            });

            // 10秒超时熔断保底
            AppExecutors.scheduler().schedule(() -> {
                if (progressDialog.isShowing()) {
                    future.cancel(true);
                    errorMsg[0] = "保存超时 (10秒)";
                    SwingUtilities.invokeLater(progressDialog::dispose);
                }
            }, 10, TimeUnit.SECONDS);

            progressDialog.setVisible(true);
        }

        if (success[0]) {
            setDirty(false);
            String timeStr = LocalTime.now().format(TIME_FMT);
            statusLabel.setText("保存成功 (" + timeStr + ")");
            if (!isGitTracked) {
                this.baseContent = content;
            }
            triggerRecomputeDiff();
            ToastUtils.showToast(this, "文件已保存至服务器: " + fileName);
            return true;
        } else {
            String err = errorMsg[0] != null ? errorMsg[0] : "未知错误";
            log.error("Failed to save remote file synchronously {}: {}", remotePath, err);
            statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_SAVE_FAILED, err));
            JOptionPane.showMessageDialog(this,
                    "保存文件失败:\n" + err,
                    "保存错误",
                    JOptionPane.ERROR_MESSAGE);
            return false;
        }
    }

    private void toggleSearchBar() {
        boolean visible = !searchBar.isVisible();
        searchBar.setVisible(visible);
        if (visible) {
            String sel = textArea.getSelectedText();
            if (sel != null && !sel.isEmpty()) {
                searchField.setText(sel);
            }
            searchField.requestFocusInWindow();
            searchField.selectAll();
        } else {
            textArea.requestFocusInWindow();
        }
        revalidate();
        repaint();
    }

    private void findNext(boolean forward) {
        String query = searchField.getText();
        if (query == null || query.isEmpty()) return;

        String text = textArea.getText();
        boolean matchCase = matchCaseCheck.isSelected();
        if (!matchCase) {
            query = query.toLowerCase();
            text = text.toLowerCase();
        }

        int caret = textArea.getCaretPosition();
        int idx = -1;
        if (forward) {
            idx = text.indexOf(query, caret);
            if (idx == -1) {
                idx = text.indexOf(query, 0); // 回绕
            }
        } else {
            int searchEnd = Math.max(0, caret - query.length() - 1);
            idx = text.lastIndexOf(query, searchEnd);
            if (idx == -1) {
                idx = text.lastIndexOf(query); // 回绕
            }
        }

        if (idx != -1) {
            textArea.setSelectionStart(idx);
            textArea.setSelectionEnd(idx + query.length());
            statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_MATCH_FOUND, query));
        } else {
            statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_MATCH_NOT_FOUND, query));
        }
    }

    private void onTextChanged() {
        if (isLoading) return;
        if (!dirty) {
            setDirty(true);
        }
        triggerRecomputeDiff();
    }

    public boolean isDirty() {
        return dirty;
    }

    public JTextArea getTextArea() {
        return textArea;
    }

    public boolean isSearchBarVisible() {
        return searchBar != null && searchBar.isVisible();
    }

    public void setDirty(boolean dirty) {
        this.dirty = dirty;
        dirtyBadgeLabel.setVisible(dirty);
        if (onDirtyStateChanged != null) {
            onDirtyStateChanged.accept(dirty);
        }
    }

    public void setOnDirtyStateChanged(Consumer<Boolean> onDirtyStateChanged) {
        this.onDirtyStateChanged = onDirtyStateChanged;
    }

    public void setOnRequestClose(Runnable onRequestClose) {
        this.onRequestClose = onRequestClose;
    }

    private void updateCaretPosition() {
        try {
            int pos = textArea.getCaretPosition();
            int line = textArea.getLineOfOffset(pos) + 1;
            int col = pos - textArea.getLineStartOffset(line - 1) + 1;
            lineColLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_LINE_COL, line, col, formatSize(textArea.getText().length())));
        } catch (Exception e) {
            log.trace("更新光标行列号异常: {}", e.getMessage());
        }
    }

    private String formatSize(long size) {
        if (size <= 0) return "0 B";
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) return String.format("%.1f KB", size / 1024.0);
        return String.format("%.1f MB", size / (1024.0 * 1024));
    }

    private JButton createHeaderBtn(AppIcons icon, String tooltip) {
        JButton btn = new JButton();
        btn.setIcon(icon.get(AppIcons.SIZE_SMALL));
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 0,0,0,0;");
        btn.setFocusable(false);
        btn.setToolTipText(tooltip);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setPreferredSize(new Dimension(24, 24));
        btn.setMinimumSize(new Dimension(24, 24));
        btn.setMaximumSize(new Dimension(24, 24));
        btn.setMargin(new Insets(0, 0, 0, 0));
        btn.setHorizontalAlignment(SwingConstants.CENTER);
        btn.setVerticalAlignment(SwingConstants.CENTER);
        return btn;
    }

    public String getRemotePath() {
        return remotePath;
    }

    public String getFileName() {
        return fileName;
    }

    public SessionConfig getSessionConfig() {
        return sessionConfig;
    }

    public SshService getSshService() {
        return sshService;
    }

    public void focusEditor() {
        if (textArea != null) {
            SwingUtilities.invokeLater(() -> textArea.requestFocusInWindow());
        }
    }

    /**
     * 跳转、滚动并高亮定位至指定行号或特征锚点文本（用于从 MCP 审计记录一键直达对应日志块）。
     *
     * @param oneBasedLine 1-based 目标行号（<= 0 表示仅依据 searchMarker 定位）
     * @param searchMarker 可选特征锚点（优先于行号精确匹配，兼容文件追加新日志后的重载场景）
     * @return 若成功定位到有效位置返回 true，否则返回 false
     */
    public boolean navigateToPosition(int oneBasedLine, String searchMarker) {
        return navigateToRange(oneBasedLine, oneBasedLine, searchMarker, searchMarker, 1);
    }

    /**
     * 跳转、滚动并高亮定位至指定行区间（支持多步聚合提问的整段执行日志区间高亮，同时光标停留在首条执行日志顶部）。
     *
     * @param startLine       1-based 起始行号
     * @param endLine         1-based 结束行号
     * @param startMarker     起始日志锚点（如首步 traceId 或 turnId）
     * @param endMarker       结束日志锚点（如末步 traceId 或 turnId，自动扩展至该日志块末尾）
     * @param stepCount       本次定位对应的执行步数
     * @return 若成功定位到有效区间返回 true，否则返回 false
     */
    public boolean navigateToRange(int startLine, int endLine, String startMarker, String endMarker, int stepCount) {
        if (textArea == null) {
            return false;
        }
        // 若用户处于日志过滤视图，跳转审计区间前自动恢复全量日志以保证行号与锚点 100% 精确
        if (isLogFile() && activeLogFilter != McpLogAnalyzer.LogFilterMode.ALL) {
            setLogFilterMode(McpLogAnalyzer.LogFilterMode.ALL);
        }
        String text = textArea.getText();
        if (text == null || text.isEmpty()) {
            return false;
        }
        try {
            int lineCount = Math.max(1, textArea.getLineCount());
            String[] lines = text.replace("\r\n", "\n").split("\n", -1);
            int resolvedStartLine = -1;
            if (startMarker != null && !startMarker.isBlank()) {
                int matchIdx = text.indexOf(startMarker);
                if (matchIdx >= 0) {
                    int matchedLine = textArea.getLineOfOffset(matchIdx);
                    resolvedStartLine = Math.clamp(
                            McpOperationFileLogger.findBlockStartLine(lines, matchedLine),
                            0,
                            lineCount - 1
                    );
                }
            }
            if (resolvedStartLine < 0 && startLine > 0) {
                resolvedStartLine = Math.clamp(startLine - 1, 0, lineCount - 1);
            }
            if (resolvedStartLine < 0) {
                return false;
            }

            int resolvedEndLine = -1;
            String effectiveEndMarker = (endMarker != null && !endMarker.isBlank()) ? endMarker : startMarker;
            if (effectiveEndMarker != null && !effectiveEndMarker.isBlank()) {
                int lastMatchIdx = text.lastIndexOf(effectiveEndMarker);
                if (lastMatchIdx >= 0) {
                    int lastHeaderLine = textArea.getLineOfOffset(lastMatchIdx);
                    resolvedEndLine = Math.clamp(
                            McpOperationFileLogger.findBlockEndLine(lines, lastHeaderLine),
                            resolvedStartLine,
                            lineCount - 1
                    );
                }
            }
            if (resolvedEndLine < 0) {
                if (endLine >= startLine && endLine > 0) {
                    resolvedEndLine = Math.clamp(endLine - 1, resolvedStartLine, lineCount - 1);
                } else {
                    resolvedEndLine = resolvedStartLine;
                }
            }

            int selStart = textArea.getLineStartOffset(resolvedStartLine);
            int selEnd = textArea.getLineEndOffset(resolvedEndLine);
            if (selEnd > selStart && selEnd <= text.length() && text.charAt(selEnd - 1) == '\n') {
                selEnd--;
            }
            if (selEnd > selStart && selEnd <= text.length() && text.charAt(selEnd - 1) == '\r') {
                selEnd--;
            }

            // 反向选中：完整高亮 [selStart, selEnd] 整段执行日志，同时将光标保留在首条日志顶部，便于自上而下阅读
            if (selEnd > selStart) {
                textArea.setCaretPosition(selEnd);
                textArea.moveCaretPosition(selStart);
            } else {
                textArea.setCaretPosition(selStart);
            }
            updateCaretPosition();

            int displayStart = resolvedStartLine + 1;
            int displayEnd = resolvedEndLine + 1;
            if (stepCount > 1) {
                statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_LOCATED_RANGE_STEPS, displayStart, displayEnd, stepCount));
            } else if (displayEnd > displayStart) {
                statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_LOCATED_RANGE, displayStart, displayEnd));
            } else {
                statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_LOCATED_LINE, displayStart));
            }

            final int finalStart = selStart;
            SwingUtilities.invokeLater(() -> scrollOffsetIntoView(finalStart));
            return true;
        } catch (Exception e) {
            log.debug("定位编辑器日志区间失败 (start={}, end={}, marker={}): {}",
                    startLine, endLine, startMarker, e.getMessage());
            return false;
        }
    }

    private void scrollOffsetIntoView(int offset) {
        if (textArea == null || scrollPane == null) {
            return;
        }
        try {
            Rectangle2D viewRect = textArea.modelToView2D(offset);
            if (viewRect == null) {
                return;
            }
            JViewport viewport = scrollPane.getViewport();
            if (viewport == null) {
                return;
            }
            int viewportHeight = viewport.getExtentSize().height;
            // 将目标日志头置于视口上方约 1/5 处，方便紧接着完整浏览下方 INPUT / OUTPUT 报文
            int targetY = Math.max(0, (int) viewRect.getY() - Math.max(24, viewportHeight / 5));
            int maxY = Math.max(0, textArea.getHeight() - viewportHeight);
            viewport.setViewPosition(new Point(0, Math.min(targetY, maxY)));
            textArea.requestFocusInWindow();
        } catch (Exception e) {
            log.trace("滚动至指定偏移失败: {}", e.getMessage());
        }
    }

    // ================= VCS & Diff Tracking =================

    public static File findGitRepo(File file) {
        if (file == null) return null;
        File cur = file.isDirectory() ? file : file.getParentFile();
        while (cur != null) {
            File gitDir = new File(cur, ".git");
            if (gitDir.exists()) {
                return cur;
            }
            cur = cur.getParentFile();
        }
        return null;
    }

    private GitEnvironmentService getGitServiceSafely() {
        try {
            GitEnvironmentService s = AppContext.getService(GitEnvironmentService.class);
            return s != null ? s : new GitEnvironmentService();
        } catch (Exception ignored) {
            return new GitEnvironmentService();
        }
    }

    private String resolveGitExecutablePath(GitEnvironmentService gitService) {
        String configuredPath = null;
        try {
            ConfigRepository configRepo = AppContext.getService(ConfigRepository.class);
            AppConfig appCfg = configRepo != null ? configRepo.loadConfig() : null;
            CloudSyncConfig syncCfg = appCfg != null ? appCfg.getCloudSync() : null;
            if (syncCfg != null) {
                configuredPath = syncCfg.getGitExecutablePath();
            }
        } catch (Exception ex) {
            log.trace("读取 ConfigRepository 失败: {}", ex.getMessage());
        }
        return gitService.detectGitExecutable(configuredPath);
    }

    private void findAndInitGitTracking(String loadedContent) {
        if (localFile != null) {
            File repo = findGitRepo(localFile);
            if (repo != null) {
                try {
                    GitEnvironmentService gitService = getGitServiceSafely();
                    String gitPath = resolveGitExecutablePath(gitService);
                    if (gitPath != null && !gitPath.isBlank()) {
                        String relPath = repo.toPath().relativize(localFile.toPath()).toString().replace('\\', '/');
                        String headContent = gitService.getFileContentAtRevision(gitPath, repo, "HEAD", relPath);
                        this.isGitTracked = true;
                        this.gitRepoDir = repo;
                        this.gitRelativePath = relPath;
                        this.baseContent = (headContent != null) ? headContent : "";
                        triggerRecomputeDiff();
                        return;
                    }
                } catch (Exception ex) {
                    log.debug("Git tracking init failed for {}: {}", localFile, ex.getMessage());
                }
            }
        }
        this.isGitTracked = false;
        this.gitRepoDir = null;
        this.gitRelativePath = null;
        this.baseContent = (loadedContent != null) ? loadedContent : "";
        triggerRecomputeDiff();
    }

    /**
     * 后台异步同步本地文件最新磁盘内容与 Git HEAD 基准版本：
     * <ul>
     *   <li>编辑器无未保存修改且磁盘内容发生变化时，保留光标与滚动位置热刷新正文；</li>
     *   <li>无论正文是否变化，只要 Git HEAD 基准版本更新（如 Commit / Commit and Push / Rollback / Pull），
     *       均立即更新 {@code baseContent}、重算左侧 Gutter Diff 标记并刷新状态栏时间。</li>
     * </ul>
     */
    public void refreshLocalFileAndGitDiffAsync() {
        if (disposed || localFile == null) {
            return;
        }
        AppExecutors.io().execute(() -> {
            if (disposed) {
                return;
            }
            try {
                if (localFile.isFile() && localFile.length() > SftpServiceImpl.MAX_READ_TEXT_FILE_BYTES) {
                    return;
                }
                String diskContent = localFile.isFile()
                        ? Files.readString(localFile.toPath(), StandardCharsets.UTF_8)
                        : "";

                File repo = findGitRepo(localFile);
                boolean tracked = false;
                String relPath = null;
                String headContent = diskContent;
                if (repo != null) {
                    GitEnvironmentService gitService = getGitServiceSafely();
                    String gitPath = resolveGitExecutablePath(gitService);
                    if (gitPath != null && !gitPath.isBlank()) {
                        relPath = repo.toPath().relativize(localFile.toPath()).toString().replace('\\', '/');
                        String fetchedHead = gitService.getFileContentAtRevision(gitPath, repo, "HEAD", relPath);
                        tracked = true;
                        headContent = (fetchedHead != null) ? fetchedHead : "";
                    }
                }

                final boolean resolvedTracked = tracked;
                final File resolvedRepo = repo;
                final String resolvedRelPath = relPath;
                final String resolvedHead = headContent;
                final String resolvedDisk = diskContent;

                SwingUtilities.invokeLater(() -> {
                    if (disposed || textArea == null) {
                        return;
                    }
                    boolean baseChanged = !resolvedHead.equals(this.baseContent) || (this.isGitTracked != resolvedTracked);
                    this.isGitTracked = resolvedTracked;
                    this.gitRepoDir = resolvedTracked ? resolvedRepo : null;
                    this.gitRelativePath = resolvedTracked ? resolvedRelPath : null;
                    this.baseContent = resolvedHead;

                    boolean contentUpdated = false;
                    if (!dirty && !isLoading) {
                        refreshLogSummary(resolvedDisk);
                        String displayContent = (isLogFile() && activeLogFilter != McpLogAnalyzer.LogFilterMode.ALL)
                                ? McpLogAnalyzer.filterContent(resolvedDisk, activeLogFilter)
                                : resolvedDisk;
                        if (!displayContent.equals(textArea.getText())) {
                            int prevCaret = textArea.getCaretPosition();
                            Point prevScrollPos = (scrollPane != null && scrollPane.getViewport() != null)
                                    ? scrollPane.getViewport().getViewPosition()
                                    : null;
                            isLoading = true;
                            try {
                                textArea.setEditable(!isLogFile() || activeLogFilter == McpLogAnalyzer.LogFilterMode.ALL);
                                textArea.setText(displayContent);
                                textArea.setCaretPosition(Math.clamp(prevCaret, 0, displayContent.length()));
                                undoManager.discardAllEdits();
                                setDirty(false);
                                if (prevScrollPos != null && scrollPane != null && scrollPane.getViewport() != null) {
                                    SwingUtilities.invokeLater(() -> scrollPane.getViewport().setViewPosition(prevScrollPos));
                                }
                            } finally {
                                isLoading = false;
                            }
                            contentUpdated = true;
                        }
                    }

                    if (contentUpdated || baseChanged) {
                        if (statusLabel != null && !dirty) {
                            statusLabel.setText(I18nUtils.getString(I18nKeys.EDITOR_UI_STATUS_LOADED, LocalTime.now().format(TIME_FMT)));
                        }
                        if (gutter != null) {
                            gutter.syncSize();
                        }
                        doRecomputeDiff();
                    }
                });
            } catch (Exception ex) {
                log.debug("异步刷新本地文件与 Git Diff 基准失败 [{}]: {}", localFile, ex.getMessage());
            }
        });
    }

    public void triggerRecomputeDiff() {
        if (diffDebounceTimer != null) {
            diffDebounceTimer.restart();
        } else {
            doRecomputeDiff();
        }
    }

    private void doRecomputeDiff() {
        String current = (textArea != null) ? textArea.getText() : "";
        String base = (this.baseContent != null) ? this.baseContent : "";
        AppExecutors.io().execute(() -> {
            List<GutterChangeChunk> chunks = GutterDiffComputer.computeChunks(base, current);
            SwingUtilities.invokeLater(() -> {
                if (gutter != null) {
                    gutter.setChangeChunks(chunks);
                }
            });
        });
    }

    private void showGutterDiffPopup(GutterChangeChunk chunk, Point point) {
        if (chunk == null) return;
        if (currentDiffPopup != null && currentDiffPopup.isVisible()) {
            currentDiffPopup.setVisible(false);
        }
        currentDiffPopup = new GutterDiffPopup(chunk, new GutterDiffPopup.PopupCallback() {
            @Override
            public void onShowDiff(GutterChangeChunk c) {
                openFullDiffDialog(c);
            }

            @Override
            public void onRollback(GutterChangeChunk c) {
                rollbackChunk(c);
            }

            @Override
            public void onNavigatePrev(GutterChangeChunk c) {
                navigateToChunk(c, -1);
            }

            @Override
            public void onNavigateNext(GutterChangeChunk c) {
                navigateToChunk(c, 1);
            }
        });

        int popupY = Math.max(0, point != null ? point.y : 0);
        currentDiffPopup.show(gutter, gutter.getWidth() + 2, popupY);
    }

    private void navigateToChunk(GutterChangeChunk current, int delta) {
        List<GutterChangeChunk> list = gutter.getChangeChunks();
        if (list.isEmpty()) return;
        int curIdx = list.indexOf(current);
        if (curIdx < 0) curIdx = 0;
        int nextIdx = (curIdx + delta + list.size()) % list.size();
        GutterChangeChunk target = list.get(nextIdx);

        scrollToLine(target.startLine());

        SwingUtilities.invokeLater(() -> {
            Rectangle bounds = gutter.getChunkBounds(target);
            int y = bounds != null ? bounds.y : 0;
            showGutterDiffPopup(target, new Point(0, y));
        });
    }

    public void scrollToLine(int line) {
        try {
            Element root = textArea.getDocument().getDefaultRootElement();
            int total = root.getElementCount();
            int lineIdx = Math.clamp(line - 1, 0, Math.max(0, total - 1));
            int offset = root.getElement(lineIdx).getStartOffset();
            textArea.setCaretPosition(offset);
            Rectangle r = textArea.modelToView2D(offset).getBounds();
            textArea.scrollRectToVisible(r);
        } catch (Exception e) {
            log.trace("滚动到指定行异常: {}", e.getMessage());
        }
    }

    public void openFullDiffDialog(GutterChangeChunk targetChunk) {
        List<GitDiffDialog.DiffFileItem> items = new ArrayList<>();
        int initIdx = 0;
        Window owner = SwingUtilities.getWindowAncestor(this);

        if (isGitTracked && gitRepoDir != null) {
            try {
                ConfigRepository configRepo = AppContext.getService(ConfigRepository.class);
                AppConfig appCfg = configRepo != null ? configRepo.loadConfig() : null;
                CloudSyncConfig syncCfg = appCfg != null ? appCfg.getCloudSync() : new CloudSyncConfig();
                GitEnvironmentService gitService = getGitServiceSafely();
                String gitPath = gitService.detectGitExecutable(syncCfg != null ? syncCfg.getGitExecutablePath() : null);

                List<GitEnvironmentService.GitFileChange> changes = gitService.getWorkingTreeChanges(gitPath, gitRepoDir);
                for (int i = 0; i < changes.size(); i++) {
                    GitEnvironmentService.GitFileChange ch = changes.get(i);
                    if (ch.relativePath().equals(gitRelativePath)) {
                        initIdx = i;
                    }
                    String left = (ch.status() == GitEnvironmentService.GitChangeStatus.ADDED || ch.status() == GitEnvironmentService.GitChangeStatus.UNTRACKED)
                            ? ""
                            : gitService.getFileContentAtRevision(gitPath, gitRepoDir, "HEAD", ch.relativePath());
                    String right = ch.relativePath().equals(gitRelativePath)
                            ? textArea.getText()
                            : gitService.getWorkingTreeFileContent(gitRepoDir, ch.relativePath());
                    items.add(new GitDiffDialog.DiffFileItem(
                            ch.relativePath(),
                            "HEAD (" + ch.relativePath() + ")",
                            left,
                            "Working Tree (" + ch.relativePath() + ")",
                            right
                    ));
                }
            } catch (Exception ex) {
                log.error("Failed to query working tree changes for diff dialog: {}", ex.getMessage(), ex);
            }
        }

        if (items.isEmpty()) {
            String baseTitle = isGitTracked ? "HEAD (" + fileName + ")" : "Original (" + fileName + ")";
            String curTitle = isGitTracked ? "Working Tree (" + fileName + ")" : "Edited (" + fileName + ")";
            items.add(new GitDiffDialog.DiffFileItem(
                    fileName,
                    baseTitle,
                    baseContent,
                    curTitle,
                    textArea.getText()
            ));
            initIdx = 0;
        }

        int targetLine = (targetChunk != null) ? targetChunk.startLine() : 1;
        GitDiffDialog.showDiff(owner, items, initIdx, targetLine);
    }

    public void rollbackChunk(GutterChangeChunk chunk) {
        if (chunk == null) return;
        try {
            Element root = textArea.getDocument().getDefaultRootElement();
            int totalLines = root.getElementCount();
            if (chunk.type() == GutterChangeType.INSERT) {
                int startIdx = Math.max(1, chunk.startLine()) - 1;
                int endIdx = Math.min(totalLines, chunk.endLine()) - 1;
                int startOffset = root.getElement(startIdx).getStartOffset();
                int endOffset = (endIdx + 1 < totalLines)
                        ? root.getElement(endIdx + 1).getStartOffset()
                        : root.getElement(endIdx).getEndOffset();
                textArea.getDocument().remove(startOffset, endOffset - startOffset);
            } else if (chunk.type() == GutterChangeType.MODIFY) {
                int startIdx = Math.max(1, chunk.startLine()) - 1;
                int endIdx = Math.min(totalLines, chunk.endLine()) - 1;
                int startOffset = root.getElement(startIdx).getStartOffset();
                int endOffset = (endIdx + 1 < totalLines)
                        ? root.getElement(endIdx + 1).getStartOffset()
                        : root.getElement(endIdx).getEndOffset();
                String replacement = String.join("\n", chunk.baseLines());
                if (endIdx + 1 < totalLines) {
                    replacement += "\n";
                }
                textArea.replaceRange(replacement, startOffset, endOffset);
            } else if (chunk.type() == GutterChangeType.DELETE) {
                int lineIdx = Math.clamp(chunk.startLine() - 1, 0, Math.max(0, totalLines - 1));
                int offset = root.getElement(lineIdx).getStartOffset();
                String insertion = String.join("\n", chunk.baseLines()) + "\n";
                textArea.getDocument().insertString(offset, insertion, null);
            }
            triggerRecomputeDiff();
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.EDITOR_UI_TOAST_ROLLED_BACK_LINE, chunk.startLine()));
        } catch (Exception ex) {
            log.error("Failed to rollback chunk: {}", ex.getMessage(), ex);
        }
    }

    public LineNumberGutter getGutter() {
        return gutter;
    }

    public String getBaseContent() {
        return baseContent;
    }

    public void setBaseContent(String baseContent) {
        this.baseContent = (baseContent != null) ? baseContent : "";
        triggerRecomputeDiff();
    }
}
