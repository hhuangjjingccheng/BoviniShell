package com.jgl.bovinishell.ui.rag;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.dialog.DialogTitleBarPanel;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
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
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 新增运维知识手册弹窗 ({@code NewRunbookDialog})。
 * <p>
 * 遵循 BoviniShell 对话框视觉规范（macOS 融合标题栏、壁纸毛玻璃适配、Esc 取消与 ⌘/Ctrl+Enter 快速创建），
 * 允许用户输入标题、检索标签与初始 Markdown 内容，创建后自动加入本地 RAG 索引并在内置编辑器打开。
 */
public final class NewRunbookDialog extends JDialog {

    private static final int DEFAULT_WIDTH = 560;
    private static final int DEFAULT_HEIGHT = 470;
    private static final int MIN_WIDTH = 460;
    private static final int MIN_HEIGHT = 380;
    private static final int STANDARD_FIELD_HEIGHT = 30;

    /**
     * 新建知识手册表单数据。
     */
    public record RunbookDraft(String title, List<String> tags, String markdownBody) {
    }

    private JTextField titleField;
    private JTextField tagsField;
    private JTextArea bodyArea;
    private RunbookDraft result;

    /**
     * 弹出新增知识手册对话框，若用户确认则返回表单内容，否则返回 {@link Optional#empty()}。
     */
    public static Optional<RunbookDraft> showDialog(Component parent) {
        Window owner = parent != null ? SwingUtilities.getWindowAncestor(parent) : null;
        Window resolvedOwner = WindowUtils.resolveDialogOwner(owner);
        NewRunbookDialog dialog = new NewRunbookDialog(resolvedOwner);
        dialog.setVisible(true);
        return Optional.ofNullable(dialog.result);
    }

    /**
     * 解析中英文逗号或空白分隔的标签字符串并去重。
     */
    public static List<String> parseTags(String rawTags) {
        if (rawTags == null || rawTags.isBlank()) {
            return List.of();
        }
        Set<String> dedup = new LinkedHashSet<>();
        for (String part : rawTags.split("[,，;；\\s]+")) {
            String trimmed = part.strip();
            if (!trimmed.isEmpty()) {
                dedup.add(trimmed);
            }
        }
        return new ArrayList<>(dedup);
    }

    /**
     * 生成新建 Runbook 的默认 Markdown 骨架，便于开箱填写排查脚本。
     */
    public static String defaultMarkdownTemplate() {
        return """
                ## 1. 现象与根因定位
                记录触发告警特征、适用服务与注意事项：

                ```bash
                # 在此填写排查命令（多行脚本将自动载入命令编辑器，支持 <PARAM> 或 {{PARAM}} 占位符）
                ```
                """.strip();
    }

    private NewRunbookDialog(Window owner) {
        super(owner, I18nUtils.getString(I18nKeys.RAG_NEW_DIALOG_TITLE), ModalityType.APPLICATION_MODAL);
        initUI();
        initShortcuts();
    }

    private void initUI() {
        setSize(DEFAULT_WIDTH, DEFAULT_HEIGHT);
        setMinimumSize(new Dimension(MIN_WIDTH, MIN_HEIGHT));
        setLocationRelativeTo(getOwner());
        setResizable(true);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        WindowUtils.installEscapeCloseOperation(this, this::onCancel);

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);
        MacWindowUtils.applyDialogTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT);

        getContentPane().setLayout(new BorderLayout(0, 0));

        DialogTitleBarPanel titleBar = new DialogTitleBarPanel(
                this,
                I18nUtils.getString(I18nKeys.RAG_NEW_DIALOG_TITLE),
                AppIcons.ADD_ROUNDED.get(AppIcons.SIZE_TAB, ThemeUtils.getInfoColor())
        );
        getContentPane().add(titleBar, BorderLayout.NORTH);

        JPanel contentPanel = new JPanel();
        contentPanel.setLayout(new BoxLayout(contentPanel, BoxLayout.Y_AXIS));
        contentPanel.setOpaque(false);
        contentPanel.setBorder(new EmptyBorder(12, 18, 12, 18));

        titleField = createStyledTextField(I18nUtils.getString(I18nKeys.RAG_NEW_DIALOG_TITLE_PLACEHOLDER));
        titleField.addActionListener(e -> tagsField.requestFocusInWindow());
        contentPanel.add(createFieldRow(I18nUtils.getString(I18nKeys.RAG_NEW_DIALOG_TITLE_LABEL), titleField));
        contentPanel.add(Box.createVerticalStrut(10));

        tagsField = createStyledTextField(I18nUtils.getString(I18nKeys.RAG_NEW_DIALOG_TAGS_PLACEHOLDER));
        tagsField.addActionListener(e -> bodyArea.requestFocusInWindow());
        contentPanel.add(createFieldRow(I18nUtils.getString(I18nKeys.RAG_NEW_DIALOG_TAGS_LABEL), tagsField));
        contentPanel.add(Box.createVerticalStrut(10));

        contentPanel.add(createBodyRow());
        getContentPane().add(contentPanel, BorderLayout.CENTER);
        getContentPane().add(createBottomActionBar(), BorderLayout.SOUTH);

        DialogWallpaperSupport.install(this);
        SwingUtilities.invokeLater(titleField::requestFocusInWindow);
    }

    private static JTextField createStyledTextField(String placeholder) {
        JTextField field = new JTextField();
        field.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        field.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        field.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, placeholder);
        field.setPreferredSize(new Dimension(0, STANDARD_FIELD_HEIGHT));
        field.setMinimumSize(new Dimension(0, STANDARD_FIELD_HEIGHT));
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, STANDARD_FIELD_HEIGHT));
        return field;
    }

    private static JPanel createFieldRow(String labelText, JTextField field) {
        JPanel panel = new JPanel(new BorderLayout(0, 5)) {
            @Override
            public Dimension getMaximumSize() {
                Dimension pref = getPreferredSize();
                return new Dimension(Integer.MAX_VALUE, pref != null ? pref.height : STANDARD_FIELD_HEIGHT + 24);
            }
        };
        panel.setOpaque(false);
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel label = new JLabel(labelText);
        label.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        label.setForeground(UIManager.getColor("Label.foreground"));
        panel.add(label, BorderLayout.NORTH);
        panel.add(field, BorderLayout.CENTER);
        return panel;
    }

    private JPanel createBodyRow() {
        JPanel panel = new JPanel(new BorderLayout(0, 5));
        panel.setOpaque(false);
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel label = new JLabel(I18nUtils.getString(I18nKeys.RAG_NEW_DIALOG_CONTENT_LABEL));
        label.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        label.setForeground(UIManager.getColor("Label.foreground"));
        panel.add(label, BorderLayout.NORTH);

        bodyArea = new JTextArea(defaultMarkdownTemplate());
        bodyArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        bodyArea.setLineWrap(true);
        bodyArea.setWrapStyleWord(true);
        bodyArea.setTabSize(4);
        bodyArea.setOpaque(false);
        bodyArea.setForeground(ThemeUtils.isDark() ? new Color(223, 225, 229) : new Color(30, 30, 30));
        bodyArea.setCaretColor(bodyArea.getForeground());
        bodyArea.setBorder(new EmptyBorder(6, 8, 6, 8));

        JScrollPane scroll = new JScrollPane(bodyArea) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    g2.setColor(hasWp ? ThemeUtils.getGlassCardBackground() : ThemeUtils.getInputFieldBackground());
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setPreferredSize(new Dimension(-1, 170));
        scroll.setMinimumSize(new Dimension(-1, 100));
        scroll.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getGlassBorderColor(), 1, true),
                new EmptyBorder(2, 2, 2, 2)
        ));
        ScrollBarUtils.applyIdeaScrollBar(scroll);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    private JPanel createBottomActionBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createDynamicMatteBorder(1, 0, 0, 0, ThemeUtils::getHeaderSeparatorColor),
                new EmptyBorder(10, 18, 12, 18)
        ));

        String shortcutKey = MacWindowUtils.isMac() ? "⌘+Enter" : "Ctrl+Enter";
        JLabel shortcutHint = new JLabel(I18nUtils.getMessage(I18nKeys.RAG_NEW_DIALOG_SHORTCUT_HINT, shortcutKey));
        shortcutHint.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        shortcutHint.setForeground(UIManager.getColor("Label.disabledForeground"));
        shortcutHint.setIcon(AppIcons.KEY.get(12, ThemeUtils.getInfoColor()));
        bar.add(shortcutHint, BorderLayout.WEST);

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightBtns.setOpaque(false);

        JButton cancelBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        cancelBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        cancelBtn.setFocusable(false);
        cancelBtn.addActionListener(e -> onCancel());

        JButton createBtn = new JButton(I18nUtils.getString(I18nKeys.RAG_NEW_DIALOG_BTN_CREATE));
        createBtn.putClientProperty("JButton.buttonType", "default");
        createBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        createBtn.setFocusable(false);
        createBtn.addActionListener(e -> onCreate());

        rightBtns.add(cancelBtn);
        rightBtns.add(createBtn);
        bar.add(rightBtns, BorderLayout.EAST);
        return bar;
    }

    private void initShortcuts() {
        int mask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        KeyStroke createKey = KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, mask);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(createKey, "createRunbookAction");
        getRootPane().getActionMap().put("createRunbookAction", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                onCreate();
            }
        });
    }

    private void onCreate() {
        String title = titleField.getText().strip();
        if (title.isEmpty()) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.RAG_NEW_DIALOG_TITLE_REQUIRED));
            titleField.requestFocusInWindow();
            return;
        }
        List<String> tags = parseTags(tagsField.getText());
        String body = bodyArea.getText();
        this.result = new RunbookDraft(title, tags, body);
        dispose();
    }

    private void onCancel() {
        this.result = null;
        dispose();
    }
}
