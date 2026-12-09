package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.ai.AiDiagnosticService;
import com.jgl.bovinishell.ai.TerminalErrorMatch;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.util.function.Consumer;

/**
 * 终端 AI 智能诊断交互弹窗 (AiDiagnosticDialog)。
 * <p>
 * 遵循 WindowBuilder 三段式架构生命周期，展示捕获的终端错误日志、
 * 离线核心归因、一键修复命令行以及云端大语言模型实时深度会诊报告。
 */
public class AiDiagnosticDialog extends JDialog {
    private final TerminalErrorMatch match;
    private final AiDiagnosticService aiService;
    private final Consumer<String> onInsertDraftConsumer;

    private JLabel titleLabel;
    private JLabel categoryBadgeLabel;
    private JTextArea snippetArea;
    private JTextArea causeArea;
    private JTextField suggestedCmdField;
    private JButton copyCmdBtn;
    private JButton insertDraftBtn;
    private JButton deepAnalyzeBtn;
    private JButton closeBtn;
    private JTextArea llmReportArea;
    private JScrollPane llmScrollPane;

    /**
     * 构造 AI 诊断交互弹窗。
     *
     * @param owner                 父级窗口组件
     * @param match                 终端捕获的错误模型
     * @param aiService             AI 诊断服务
     * @param onInsertDraftConsumer 插入命令到终端输入行的回调
     */
    public AiDiagnosticDialog(Window owner, TerminalErrorMatch match, AiDiagnosticService aiService, Consumer<String> onInsertDraftConsumer) {
        super(owner, I18nUtils.getString(I18nKeys.AI_DIAG_DIALOG_TITLE), ModalityType.MODELESS);
        this.match = match;
        this.aiService = aiService != null ? aiService : new AiDiagnosticService();
        this.onInsertDraftConsumer = onInsertDraftConsumer;

        initStyle();
        initComponents();
        initEvents();
        loadData();
    }

    /**
     * 第一阶段：窗口基础样式与尺寸规范初始化
     */
    private void initStyle() {
        setSize(680, 560);
        setMinimumSize(new Dimension(540, 440));
        setLocationRelativeTo(getOwner());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);
    }

    /**
     * 第二阶段：UI 界面组件构建
     */
    private void initComponents() {
        JPanel rootPanel = new JPanel(new BorderLayout(0, 10));
        rootPanel.setOpaque(false);
        rootPanel.setBorder(new EmptyBorder(14, 18, 14, 18));

        // 1. 顶部 Header
        JPanel headerPanel = new JPanel(new BorderLayout(8, 0));
        headerPanel.setOpaque(false);

        titleLabel = new JLabel(I18nUtils.getString(I18nKeys.AI_DIAG_DIALOG_TITLE));
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 15f));
        titleLabel.setIcon(AppIcons.AI.get(AppIcons.SIZE_MEDIUM));
        headerPanel.add(titleLabel, BorderLayout.WEST);

        categoryBadgeLabel = new JLabel();
        categoryBadgeLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11f));
        categoryBadgeLabel.setForeground(new Color(99, 102, 241));
        categoryBadgeLabel.setBorder(new EmptyBorder(2, 8, 2, 8));
        headerPanel.add(categoryBadgeLabel, BorderLayout.EAST);
        rootPanel.add(headerPanel, BorderLayout.NORTH);

        // 2. 中部内容区（错误上下文 + 归因建议 + LLM 会诊报告）
        JPanel contentPanel = new JPanel();
        contentPanel.setLayout(new BoxLayout(contentPanel, BoxLayout.Y_AXIS));
        contentPanel.setOpaque(false);

        // 2.1 捕获的终端日志上下文
        JPanel snippetCard = createCardSection("命中错误日志片段：");
        snippetArea = new JTextArea(3, 40);
        snippetArea.setUI(new FallbackTextAreaUI());
        snippetArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        snippetArea.setEditable(false);
        snippetArea.setLineWrap(true);
        snippetArea.setWrapStyleWord(true);
        snippetArea.setOpaque(false);
        snippetArea.setForeground(ThemeUtils.isDark() ? new Color(248, 113, 113) : new Color(220, 38, 38));
        snippetArea.setCaretColor(snippetArea.getForeground());
        snippetArea.setBorder(new EmptyBorder(6, 8, 6, 8));

        JScrollPane snippetScrollPane = new JScrollPane(snippetArea) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    if (hasWp) {
                        g2.setColor(ThemeUtils.getGlassCardBackground());
                    } else {
                        g2.setColor(ThemeUtils.isDark() ? new Color(24, 26, 32) : new Color(240, 242, 245));
                    }
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        snippetScrollPane.setOpaque(false);
        snippetScrollPane.getViewport().setOpaque(false);
        snippetScrollPane.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getGlassBorderColor(), 1, true),
                new EmptyBorder(2, 2, 2, 2)
        ));
        ScrollBarUtils.applyIdeaScrollBar(snippetScrollPane);
        snippetCard.add(snippetScrollPane, BorderLayout.CENTER);
        contentPanel.add(snippetCard);
        contentPanel.add(Box.createVerticalStrut(8));

        // 2.2 专家根因分析
        JPanel causeCard = createCardSection(I18nUtils.getString(I18nKeys.AI_DIAG_LABEL_CAUSE));
        causeArea = new JTextArea(2, 40);
        causeArea.setUI(new FallbackTextAreaUI());
        causeArea.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        causeArea.setEditable(false);
        causeArea.setLineWrap(true);
        causeArea.setWrapStyleWord(true);
        causeArea.setOpaque(false);
        causeArea.setBorder(new EmptyBorder(4, 4, 4, 4));
        causeCard.add(causeArea, BorderLayout.CENTER);
        contentPanel.add(causeCard);
        contentPanel.add(Box.createVerticalStrut(8));

        // 2.3 建议修复命令行
        JPanel cmdCard = createCardSection(I18nUtils.getString(I18nKeys.AI_DIAG_LABEL_SUGGESTION));
        JPanel cmdRow = new JPanel(new BorderLayout(8, 0));
        cmdRow.setOpaque(false);

        suggestedCmdField = new JTextField();
        suggestedCmdField.setEditable(false);
        suggestedCmdField.setFont(FontUtils.getTerminalFont(Font.BOLD, 12f));
        suggestedCmdField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 3,6,3,6;");
        cmdRow.add(suggestedCmdField, BorderLayout.CENTER);

        copyCmdBtn = new JButton(I18nUtils.getString(I18nKeys.AI_DIAG_BTN_COPY), AppIcons.EDIT.get(AppIcons.SIZE_SMALL));
        copyCmdBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        copyCmdBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        cmdRow.add(copyCmdBtn, BorderLayout.EAST);

        cmdCard.add(cmdRow, BorderLayout.CENTER);
        contentPanel.add(cmdCard);
        contentPanel.add(Box.createVerticalStrut(8));

        // 2.4 大模型深度诊断会诊报告区域
        JPanel llmCard = createCardSection("大模型深度排障报告：");
        llmReportArea = new JTextArea(6, 40);
        llmReportArea.setUI(new FallbackTextAreaUI());
        llmReportArea.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        llmReportArea.setEditable(false);
        llmReportArea.setLineWrap(true);
        llmReportArea.setWrapStyleWord(true);
        llmReportArea.setOpaque(false);
        llmReportArea.setBorder(new EmptyBorder(6, 8, 6, 8));

        llmScrollPane = new JScrollPane(llmReportArea) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    if (hasWp) {
                        g2.setColor(ThemeUtils.getGlassCardBackground());
                    } else {
                        g2.setColor(ThemeUtils.isDark() ? new Color(24, 26, 32) : new Color(240, 242, 245));
                    }
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        llmScrollPane.setOpaque(false);
        llmScrollPane.getViewport().setOpaque(false);
        llmScrollPane.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getGlassBorderColor(), 1, true),
                new EmptyBorder(2, 2, 2, 2)
        ));
        ScrollBarUtils.applyIdeaScrollBar(llmScrollPane);
        llmCard.add(llmScrollPane, BorderLayout.CENTER);
        contentPanel.add(llmCard);

        rootPanel.add(contentPanel, BorderLayout.CENTER);

        // 3. 底部操作按钮栏
        JPanel bottomBar = new JPanel(new BorderLayout(8, 0));
        bottomBar.setOpaque(false);
        bottomBar.setBorder(new EmptyBorder(6, 0, 0, 0));

        JPanel leftActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftActions.setOpaque(false);

        deepAnalyzeBtn = new JButton(I18nUtils.getString(I18nKeys.AI_DIAG_BTN_DEEP_ANALYZE), AppIcons.AI.get(AppIcons.SIZE_SMALL));
        deepAnalyzeBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        leftActions.add(deepAnalyzeBtn);
        bottomBar.add(leftActions, BorderLayout.WEST);

        JPanel rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightActions.setOpaque(false);

        insertDraftBtn = new JButton(I18nUtils.getString(I18nKeys.AI_DIAG_BTN_INSERT_DRAFT), AppIcons.SHELL_SOLID.get(AppIcons.SIZE_SMALL));
        insertDraftBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        insertDraftBtn.putClientProperty(FlatClientProperties.STYLE, "background: #4F46E5; foreground: #FFFFFF;");

        closeBtn = new JButton(I18nUtils.getString(I18nKeys.AI_DIAG_BTN_DISMISS));
        closeBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));

        rightActions.add(insertDraftBtn);
        rightActions.add(closeBtn);
        bottomBar.add(rightActions, BorderLayout.EAST);

        rootPanel.add(bottomBar, BorderLayout.SOUTH);

        setContentPane(rootPanel);
        DialogWallpaperSupport.install(this);
    }

    private JPanel createCardSection(String sectionTitle) {
        JPanel card = new JPanel(new BorderLayout(0, 4));
        card.setOpaque(false);
        JLabel titleLbl = new JLabel(sectionTitle);
        titleLbl.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        titleLbl.setForeground(ThemeUtils.isDark() ? new Color(160, 165, 175) : new Color(90, 95, 105));
        card.add(titleLbl, BorderLayout.NORTH);
        return card;
    }

    /**
     * 第三阶段：交互事件绑定
     */
    private void initEvents() {
        // 复制推荐修复命令
        copyCmdBtn.addActionListener(e -> {
            String cmd = suggestedCmdField.getText().trim();
            if (!cmd.isEmpty()) {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(cmd), null);
            }
        });

        // 填入终端命令行
        insertDraftBtn.addActionListener(e -> {
            String cmd = suggestedCmdField.getText().trim();
            if (!cmd.isEmpty() && onInsertDraftConsumer != null) {
                onInsertDraftConsumer.accept(cmd);
            }
            dispose();
        });

        // 触发云端/本地大模型深度分析
        deepAnalyzeBtn.addActionListener(e -> {
            deepAnalyzeBtn.setEnabled(false);
            deepAnalyzeBtn.setText(I18nUtils.getString(I18nKeys.AI_DIAG_ANALYZING));
            llmReportArea.setText("正在通过异步网络调度连接大语言模型会诊排障中，请稍候...");

            aiService.diagnoseWithLlmAsync(match)
                    .thenAccept(report -> SwingUtilities.invokeLater(() -> {
                        llmReportArea.setText(report);
                        llmReportArea.setCaretPosition(0);
                        deepAnalyzeBtn.setEnabled(true);
                        deepAnalyzeBtn.setText(I18nUtils.getString(I18nKeys.AI_DIAG_BTN_DEEP_ANALYZE));
                    }));
        });

        // 关闭弹窗
        closeBtn.addActionListener(e -> dispose());
    }

    /**
     * 装载初始数据
     */
    private void loadData() {
        if (match == null) {
            return;
        }
        categoryBadgeLabel.setText(match.getCategory());
        snippetArea.setText(match.getMatchedSnippet());
        snippetArea.setCaretPosition(0);
        causeArea.setText(match.getRootCauseZh());
        suggestedCmdField.setText(match.getSuggestedCommand());
        suggestedCmdField.setCaretPosition(0);

        // 初始填充离线专家建议
        llmReportArea.setText(aiService.formatOfflineDiagnosis(match));
        llmReportArea.setCaretPosition(0);
    }
}
