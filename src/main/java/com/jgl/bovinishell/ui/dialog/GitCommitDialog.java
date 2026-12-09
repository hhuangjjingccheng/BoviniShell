package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.sync.model.SyncPlainSnapshot;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.Window;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.Locale;
import java.util.Map;
import java.awt.event.ActionEvent;

/**
 * 现代 IDEA 风格 Git 提交与推送对话框 (GitCommitDialog)。
 * <p>
 * 深度参照 IntelliJ IDEA 的版本控制提交面板规范打造：
 * 1. 顶部提供变更实体概览（会话、项目、密钥、快捷命令、命令历史及版本增量递增说明）；
 * 2. 居中展示多行 Git Commit Message 输入框，预填智能提交模板并附带快速预设胶囊标签；
 * 3. 底部集成提交者 Author 身份（自动解析自本机 Git 全局配置并允许自定义）；
 * 4. 动作栏提供「提交并推送 (Commit and Push)」、「仅提交到本地 (Commit)」与「取消」动作。
 */
public class GitCommitDialog extends JDialog {

    private static final int DEFAULT_WIDTH = 540;
    private static final int DEFAULT_HEIGHT = 520;

    /**
     * 用户的提交动作决策。
     */
    public enum Action {
        COMMIT_AND_PUSH,
        COMMIT_ONLY,
        CANCEL
    }

    /**
     * 对话框关闭后的返回决策结果。
     */
    public record GitCommitDecision(Action action, String commitMessage, String authorName, String authorEmail) {
    }

    private final CloudSyncConfig config;
    private final SyncPlainSnapshot snapshot;
    private final long nextRevision;
    private final boolean allowCommitOnly;

    private JTextArea messageTextArea;
    private JTextField authorField;
    private JButton commitAndPushBtn;
    private JButton commitOnlyBtn;
    private JButton cancelBtn;

    private GitCommitDecision decision = new GitCommitDecision(Action.CANCEL, "", "", "");

    public GitCommitDialog(Window owner, CloudSyncConfig config, SyncPlainSnapshot snapshot,
                           long nextRevision, boolean allowCommitOnly) {
        super(WindowUtils.resolveDialogOwner(owner),
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_TITLE),
                ModalityType.APPLICATION_MODAL);
        this.config = config != null ? config : new CloudSyncConfig();
        this.snapshot = snapshot;
        this.nextRevision = nextRevision;
        this.allowCommitOnly = allowCommitOnly;

        initComponents();
        initShortcuts();
    }

    private void initComponents() {
        setSize(DEFAULT_WIDTH, DEFAULT_HEIGHT);
        setMinimumSize(new Dimension(480, 460));
        setLocationRelativeTo(getOwner());
        getContentPane().setLayout(new BorderLayout());

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        // macOS 原生透明标题栏与红绿灯融合
        MacWindowUtils.applyDialogTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT);

        // 1. 顶部标准标题栏
        DialogTitleBarPanel titleBarPanel = new DialogTitleBarPanel(
                this,
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_TITLE),
                AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_TAB, ThemeUtils.getInfoColor())
        );
        getContentPane().add(titleBarPanel, BorderLayout.NORTH);

        // 2. 主体内容卡片
        JPanel contentPanel = new JPanel();
        contentPanel.setLayout(new BoxLayout(contentPanel, BoxLayout.Y_AXIS));
        contentPanel.setOpaque(false);
        contentPanel.setBorder(new EmptyBorder(12, 16, 12, 16));

        // 2.1 变更统计与目标信息卡片
        contentPanel.add(createScopeSummaryCard());
        contentPanel.add(Box.createVerticalStrut(10));

        // 2.2 提交信息输入区域（方案 A 微透水晶玻璃卡片）
        contentPanel.add(createCommitMessagePanel());
        contentPanel.add(Box.createVerticalStrut(10));

        // 2.3 提交者 Author 身份区域
        contentPanel.add(createAuthorPanel());
        contentPanel.add(Box.createVerticalStrut(8));

        getContentPane().add(contentPanel, BorderLayout.CENTER);

        // 3. 底部动作按钮栏
        getContentPane().add(createBottomActionBar(), BorderLayout.SOUTH);

        // 4. 在所有子组件挂载完成后安装弹框壁纸与方案 A 微透水晶玻璃控件样式
        DialogWallpaperSupport.install(this);
    }

    private JPanel createScopeSummaryCard() {
        JPanel card = new JPanel(new BorderLayout(8, 6)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    Color fill = hasWp
                            ? ThemeUtils.getGlassCardBackground()
                            : (ThemeUtils.isDark() ? new Color(255, 255, 255, 14) : new Color(0, 0, 0, 9));
                    Color border = hasWp
                            ? ThemeUtils.getGlassBorderColor()
                            : ThemeUtils.getHeaderSeparatorColor();
                    int arc = 8;
                    g2.setColor(fill);
                    g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), arc, arc));
                    g2.setColor(border);
                    g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, arc, arc));
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        card.setOpaque(false);
        card.setBorder(new EmptyBorder(9, 12, 9, 12));

        // 顶部元数据行（目标分支与版本变更）
        JPanel topMeta = new JPanel(new BorderLayout());
        topMeta.setOpaque(false);

        String branchName = config.getRepoBranch().isBlank() ? AppConstants.DEFAULT_CLOUD_SYNC_BRANCH : config.getRepoBranch();
        JLabel branchLabel = new JLabel(I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_TARGET_BRANCH, branchName));
        branchLabel.setIcon(AppIcons.TAG_MINUS.get(AppIcons.SIZE_SMALL, ThemeUtils.getInfoColor()));
        branchLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        topMeta.add(branchLabel, BorderLayout.WEST);

        long curRev = config.getLastSyncedRevision();
        JLabel revLabel = new JLabel(I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_REV_BUMP, curRev, nextRevision));
        revLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        revLabel.setForeground(ThemeUtils.getInfoColor());
        topMeta.add(revLabel, BorderLayout.EAST);
        card.add(topMeta, BorderLayout.NORTH);

        // 中间网格：实体包含数量统计
        JPanel grid = new JPanel(new GridLayout(2, 3, 8, 4));
        grid.setOpaque(false);

        Map<String, Integer> counts = snapshot != null ? snapshot.summarize() : Map.of();
        int sCount = counts.getOrDefault("sessions", 0);
        int pCount = counts.getOrDefault("projects", 0);
        int kCount = counts.getOrDefault("keys", 0);
        int cCount = counts.getOrDefault("commands", 0);
        int hCount = counts.getOrDefault("history", 0);

        grid.add(createStatLabel(I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_SCOPE_SESSIONS, sCount), AppIcons.TERMINAL));
        grid.add(createStatLabel(I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_SCOPE_PROJECTS, pCount), AppIcons.FOLDER));
        grid.add(createStatLabel(I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_SCOPE_KEYS, kCount), AppIcons.KEY));
        grid.add(createStatLabel(I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_SCOPE_COMMANDS, cCount), AppIcons.FLASH));
        grid.add(createStatLabel(I18nUtils.getMessage(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_SCOPE_HISTORY, hCount), AppIcons.SEARCH));

        JLabel cipherBadge = new JLabel(config.isNationalSmCipherSuite() ? "SM4-GCM" : "AES-256-GCM");
        cipherBadge.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        cipherBadge.setForeground(UIManager.getColor("Label.disabledForeground"));
        cipherBadge.setHorizontalAlignment(SwingConstants.RIGHT);
        grid.add(cipherBadge);

        card.add(grid, BorderLayout.CENTER);
        return card;
    }

    private JPanel createCommitMessagePanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setOpaque(false);

        // 标题行与快速模板按钮
        JPanel headerRow = new JPanel(new BorderLayout());
        headerRow.setOpaque(false);

        JLabel label = new JLabel(I18nUtils.getString(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_SECTION_MESSAGE));
        label.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        headerRow.add(label, BorderLayout.WEST);

        JPanel presetsBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        presetsBox.setOpaque(false);

        presetsBox.add(createPresetPill(I18nUtils.getString(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_PRESET_SYNC),
                () -> applyPresetMessage("sync: sync configurations from " + config.getDeviceName())));
        presetsBox.add(createPresetPill(I18nUtils.getString(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_PRESET_BACKUP),
                () -> applyPresetMessage("backup: snapshot rev #" + nextRevision)));
        presetsBox.add(createPresetPill(I18nUtils.getString(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_PRESET_UPDATE),
                () -> applyPresetMessage("security: update sessions & keys rev #" + nextRevision)));

        headerRow.add(presetsBox, BorderLayout.EAST);
        panel.add(headerRow, BorderLayout.NORTH);

        messageTextArea = new JTextArea(4, 30);
        messageTextArea.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        messageTextArea.setLineWrap(true);
        messageTextArea.setWrapStyleWord(true);
        messageTextArea.setOpaque(false);
        messageTextArea.setBackground(new Color(0, 0, 0, 0));
        messageTextArea.setBorder(new EmptyBorder(8, 10, 8, 10));
        messageTextArea.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                "输入提交说明 (Commit Message)...");
        messageTextArea.setText(config.resolveCommitMessage(nextRevision));

        // 方案 A 微透水晶玻璃编辑器容器（彻底消除实心黑底，支持聚焦蓝光描边与底部快捷状态栏）
        JPanel glassEditorCard = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    boolean focused = messageTextArea != null && messageTextArea.isFocusOwner();
                    int arc = 8;
                    int w = getWidth();
                    int h = getHeight();

                    Color fill;
                    if (hasWp) {
                        fill = focused ? ThemeUtils.getGlassInputFocusedBackground() : ThemeUtils.getGlassInputBackground();
                    } else {
                        fill = ThemeUtils.getInputFieldBackground();
                    }
                    g2.setColor(fill);
                    g2.fill(new RoundRectangle2D.Float(0, 0, w, h, arc, arc));

                    Stroke oldStroke = g2.getStroke();
                    if (focused) {
                        g2.setColor(new Color(0x35, 0x74, 0xF0));
                        g2.setStroke(new BasicStroke(1.25f));
                    } else {
                        g2.setColor(hasWp ? ThemeUtils.getGlassBorderColor() : ThemeUtils.getHeaderSeparatorColor());
                        g2.setStroke(new BasicStroke(1f));
                    }
                    g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, arc, arc));
                    g2.setStroke(oldStroke);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        glassEditorCard.setOpaque(false);

        messageTextArea.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                glassEditorCard.repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                glassEditorCard.repaint();
            }
        });

        JScrollPane scrollPane = new JScrollPane(messageTextArea);
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.setBorder(null);
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);
        glassEditorCard.add(scrollPane, BorderLayout.CENTER);

        // 底部微透水晶玻璃辅助状态栏（左侧快捷键与加密提示，右侧实时字符/行数统计）
        JPanel editorFooter = new JPanel(new BorderLayout(8, 0)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    Color sep = hasWp ? ThemeUtils.getGlassBorderColor() : ThemeUtils.getHeaderSeparatorColor();
                    g2.setColor(sep);
                    g2.drawLine(1, 0, getWidth() - 2, 0);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        editorFooter.setOpaque(false);
        editorFooter.setBorder(new EmptyBorder(4, 10, 5, 10));

        boolean isEn = I18nUtils.getCurrentLocale() != null
                && "en".equalsIgnoreCase(I18nUtils.getCurrentLocale().getLanguage());
        String shortcutKey = MacWindowUtils.isMac() ? "⌘+Enter" : "Ctrl+Enter";
        JLabel shortcutHintLabel = new JLabel(isEn
                ? ("Press " + shortcutKey + " to Commit & Push")
                : ("按 " + shortcutKey + " 快速提交并推送"));
        shortcutHintLabel.setIcon(AppIcons.KEY.get(12, ThemeUtils.getInfoColor()));
        shortcutHintLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        shortcutHintLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        editorFooter.add(shortcutHintLabel, BorderLayout.WEST);

        JLabel charCountLabel = new JLabel();
        charCountLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        charCountLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        Runnable updateCharCount = () -> {
            String txt = messageTextArea.getText();
            int chars = txt != null ? txt.length() : 0;
            int lines = (txt == null || txt.isEmpty()) ? 1 : txt.split("\r\n|\r|\n", -1).length;
            charCountLabel.setText(String.format(Locale.ROOT,
                    isEn ? "%d line(s) · %d chars" : "%d 行 · %d 字符", lines, chars));
        };
        updateCharCount.run();
        messageTextArea.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                updateCharCount.run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                updateCharCount.run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                updateCharCount.run();
            }
        });
        editorFooter.add(charCountLabel, BorderLayout.EAST);

        glassEditorCard.add(editorFooter, BorderLayout.SOUTH);
        panel.add(glassEditorCard, BorderLayout.CENTER);

        return panel;
    }

    private JPanel createAuthorPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(0, 0, 0, 8);

        JLabel authorLbl = new JLabel(I18nUtils.getString(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_SECTION_AUTHOR));
        authorLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        panel.add(authorLbl, gbc);

        gbc.gridx = 1;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(0, 0, 0, 8);

        authorField = new JTextField();
        authorField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        authorField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        String initialAuthor = formatAuthorString(config.getGitAuthorName(), config.getGitAuthorEmail());
        authorField.setText(initialAuthor);
        panel.add(authorField, gbc);

        gbc.gridx = 2;
        gbc.weightx = 0.0;
        gbc.fill = GridBagConstraints.NONE;
        gbc.insets = new Insets(0, 0, 0, 0);

        JLabel hintLbl = new JLabel(I18nUtils.getString(I18nKeys.CLOUD_SYNC_GIT_AUTHOR_HINT));
        hintLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        hintLbl.setForeground(UIManager.getColor("Label.disabledForeground"));
        panel.add(hintLbl, gbc);

        return panel;
    }

    private JPanel createBottomActionBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(10, 16, 12, 16)
        ));

        cancelBtn = new JButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_BTN_CANCEL));
        cancelBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        cancelBtn.setFocusable(false);
        cancelBtn.addActionListener(e -> onCancel());
        bar.add(cancelBtn, BorderLayout.WEST);

        JPanel rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightActions.setOpaque(false);

        if (allowCommitOnly) {
            commitOnlyBtn = new JButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_BTN_COMMIT));
            commitOnlyBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
            commitOnlyBtn.setFocusable(false);
            commitOnlyBtn.addActionListener(e -> onCommitOnly());
            rightActions.add(commitOnlyBtn);
        }

        commitAndPushBtn = new JButton(
                I18nUtils.getString(I18nKeys.CLOUD_SYNC_DIALOG_COMMIT_BTN_COMMIT_AND_PUSH),
                AppIcons.UPLOAD.get(AppIcons.SIZE_SMALL, Color.WHITE)
        );
        commitAndPushBtn.putClientProperty("JButton.buttonType", "default");
        commitAndPushBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        commitAndPushBtn.setFocusable(false);
        commitAndPushBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        commitAndPushBtn.addActionListener(e -> onCommitAndPush());
        rightActions.add(commitAndPushBtn);

        bar.add(rightActions, BorderLayout.EAST);
        return bar;
    }

    private void onCommitAndPush() {
        finishWithAction(Action.COMMIT_AND_PUSH);
    }

    private void onCommitOnly() {
        finishWithAction(Action.COMMIT_ONLY);
    }

    private void onCancel() {
        this.decision = new GitCommitDecision(Action.CANCEL, "", "", "");
        dispose();
    }

    private void finishWithAction(Action act) {
        String msg = messageTextArea.getText().trim();
        if (msg.isEmpty()) {
            msg = config.resolveCommitMessage(nextRevision);
        }
        ParsedAuthor parsed = parseAuthorString(authorField.getText().trim());
        this.decision = new GitCommitDecision(act, msg, parsed.name, parsed.email);
        dispose();
    }

    private void applyPresetMessage(String msg) {
        messageTextArea.setText(msg);
        messageTextArea.requestFocusInWindow();
        messageTextArea.selectAll();
    }

    private JButton createPresetPill(String title, Runnable onClick) {
        JButton pill = new JButton(title);
        pill.putClientProperty("JButton.buttonType", "toolBarButton");
        pill.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        pill.setForeground(ThemeUtils.getInfoColor());
        pill.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        pill.setFocusable(false);
        pill.addActionListener(e -> onClick.run());
        return pill;
    }

    private JLabel createStatLabel(String text, AppIcons icon) {
        JLabel l = new JLabel(text);
        l.setIcon(icon.get(AppIcons.SIZE_SMALL, ThemeUtils.getInfoColor()));
        l.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        return l;
    }

    private void initShortcuts() {
        getRootPane().registerKeyboardAction(
                e -> onCancel(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );

        int menuMask = MacWindowUtils.isMac() ? InputEvent.META_DOWN_MASK : InputEvent.CTRL_DOWN_MASK;
        KeyStroke commitShortcut = KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, menuMask);
        getRootPane().registerKeyboardAction(
                e -> onCommitAndPush(),
                commitShortcut,
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );
        if (messageTextArea != null) {
            messageTextArea.getInputMap(JComponent.WHEN_FOCUSED).put(commitShortcut, "commitAndPush");
            messageTextArea.getActionMap().put("commitAndPush", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    onCommitAndPush();
                }
            });
        }

        getRootPane().setDefaultButton(commitAndPushBtn);
    }

    private static String formatAuthorString(String name, String email) {
        if (name == null || name.isBlank()) {
            return email != null ? email.trim() : "";
        }
        if (email == null || email.isBlank()) {
            return name.trim();
        }
        return name.trim() + " <" + email.trim() + ">";
    }

    private static ParsedAuthor parseAuthorString(String raw) {
        if (raw == null || raw.isBlank()) {
            return new ParsedAuthor("", "");
        }
        int lt = raw.indexOf('<');
        int gt = raw.indexOf('>');
        if (lt >= 0 && gt > lt) {
            String name = raw.substring(0, lt).trim();
            String email = raw.substring(lt + 1, gt).trim();
            return new ParsedAuthor(name, email);
        }
        if (raw.contains("@")) {
            return new ParsedAuthor("", raw.trim());
        }
        return new ParsedAuthor(raw.trim(), "");
    }

    private record ParsedAuthor(String name, String email) {
    }

    /**
     * 打开 IDEA 风格 Git Commit 对话框并返回用户的决策结果。
     *
     * @param owner           所属父窗口
     * @param config          云同步配置
     * @param snapshot        待提交的快照数据
     * @param nextRev         递增后的目标版本号
     * @param allowCommitOnly 是否提供「仅本地提交」选项
     * @return GitCommitDecision
     */
    public static GitCommitDecision showCommitDialog(Window owner, CloudSyncConfig config,
                                                     SyncPlainSnapshot snapshot, long nextRev,
                                                     boolean allowCommitOnly) {
        GitCommitDialog dlg = new GitCommitDialog(owner, config, snapshot, nextRev, allowCommitOnly);
        dlg.setVisible(true);
        return dlg.decision;
    }

    public GitCommitDecision getDecision() {
        return decision;
    }

    public JTextArea getMessageTextArea() {
        return messageTextArea;
    }
}
