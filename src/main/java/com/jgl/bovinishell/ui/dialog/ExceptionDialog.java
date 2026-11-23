package com.jgl.bovinishell.ui.dialog;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.util.ColorFunctions;
import com.jgl.bovinishell.exception.BaseException;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ExceptionCategory;
import com.jgl.bovinishell.exception.ProgramException;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.beans.Beans;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.format.DateTimeFormatter;

/**
 * 全局异常弹窗 (ExceptionDialog)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class ExceptionDialog extends JDialog {
    private static final int DEFAULT_WIDTH = 600;
    private static final int DEFAULT_COLLAPSED_HEIGHT = 300;
    private static final int DEFAULT_EXPANDED_HEIGHT = 540;
    private static final int STACK_SCROLL_HEIGHT = 200;

    private BaseException exception;
    private JLabel mainTitleLabel;
    private JPanel badgeWrapperPanel;
    private JLabel badgeTextLabel;
    private JLabel codeLabel;
    private JLabel timeLabel;
    private JLabel errHeaderLabel;
    private JTextArea msgArea;
    private JPanel detailsPanel;
    private JLabel detailsTitleLabel;
    private JTextArea stackArea;
    private JScrollPane stackScrollPane;
    private JLabel toggleLabel;
    private JButton sendLogBtn;
    private boolean detailsVisible = false;
    private String stackTraceText = "";

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public ExceptionDialog() {
        this(null, new ProgramException(ErrorCode.OTHER_UNCAUGHT_RUNTIME_ERROR, "Example runtime error"));
    }

    public ExceptionDialog(Window owner, BaseException exception) {
        super(WindowUtils.resolveDialogOwner(owner), I18nUtils.getString(I18nKeys.EXCEPTION_DIALOG_TITLE), ModalityType.APPLICATION_MODAL);
        this.exception = exception != null ? exception : new ProgramException(ErrorCode.OTHER_UNCAUGHT_RUNTIME_ERROR, "Unknown error");
        initComponents();
        if (!Beans.isDesignTime()) {
            initData(this.exception);
            initEvents();
        } else {
            initData(this.exception);
        }
    }

    public static void showDialog(Window owner, BaseException exception) {
        SwingUtilities.invokeLater(() -> {
            ExceptionDialog dialog = new ExceptionDialog(owner, exception);
            dialog.setVisible(true);
        });
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(DEFAULT_WIDTH, 260));
        setResizable(true);
        setLocationRelativeTo(getOwner());
        WindowUtils.installEscapeCloseOperation(this);

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        JPanel root = new JPanel(new BorderLayout(0, 16));
        root.setOpaque(false);
        root.setBorder(new EmptyBorder(20, 24, 20, 24));

        // 1. 上半部分内容面板 (topSection)
        JPanel topSection = new JPanel();
        topSection.setLayout(new BoxLayout(topSection, BoxLayout.Y_AXIS));
        topSection.setOpaque(false);

        // 1.1 大标题
        mainTitleLabel = new JLabel("Program Error");
        mainTitleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 16f));
        mainTitleLabel.setForeground(UIManager.getColor("Label.foreground"));
        mainTitleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        topSection.add(mainTitleLabel);
        topSection.add(Box.createVerticalStrut(12));

        // 1.2 徽章行 (Badge Row)
        JPanel badgeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        badgeRow.setOpaque(false);
        badgeRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        badgeWrapperPanel = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(getBackground());
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        badgeWrapperPanel.setOpaque(false);
        badgeWrapperPanel.setBackground(Color.decode("#EF4444"));

        badgeTextLabel = new JLabel("ERROR");
        badgeTextLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        badgeTextLabel.setForeground(Color.WHITE);
        badgeTextLabel.setBorder(new EmptyBorder(3, 8, 3, 8));
        badgeWrapperPanel.add(badgeTextLabel, BorderLayout.CENTER);

        codeLabel = new JLabel("CODE: 50001");
        codeLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        codeLabel.setForeground(UIManager.getColor("Label.foreground"));

        timeLabel = new JLabel("2026-08-18 12:00:00");
        timeLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        timeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        badgeRow.add(badgeWrapperPanel);
        badgeRow.add(codeLabel);
        badgeRow.add(timeLabel);
        topSection.add(badgeRow);
        topSection.add(Box.createVerticalStrut(14));

        // 1.3 错误描述与建议文本
        errHeaderLabel = new JLabel(I18nUtils.getString(I18nKeys.EXCEPTION_DIALOG_ERROR_INFO));
        errHeaderLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        errHeaderLabel.setForeground(UIManager.getColor("Label.foreground"));
        errHeaderLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        topSection.add(errHeaderLabel);
        topSection.add(Box.createVerticalStrut(4));

        msgArea = createAutoWrapTextArea(FontUtils.getUIFont(Font.PLAIN, 12.5f), null);
        topSection.add(msgArea);

        // 2. 堆栈信息面板 (detailsPanel)
        detailsPanel = new JPanel(new BorderLayout(0, 8));
        detailsPanel.setOpaque(false);
        detailsPanel.setBorder(new EmptyBorder(14, 0, 0, 0));

        detailsTitleLabel = new JLabel(I18nUtils.getString(I18nKeys.EXCEPTION_DIALOG_STACK_TRACE));
        detailsTitleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));

        stackArea = new JTextArea();
        FallbackTextAreaUI.apply(stackArea);
        stackArea.setEditable(false);
        stackArea.setOpaque(false);
        stackArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));
        stackArea.setForeground(new Color(0xBE, 0xC5, 0xD1));
        stackArea.setMargin(new Insets(10, 12, 10, 12));

        stackScrollPane = new JScrollPane(stackArea) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    g2.setColor(hasWp ? ThemeUtils.getGlassCardBackground() : new Color(0x22, 0x24, 0x27));
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        stackScrollPane.setOpaque(false);
        stackScrollPane.getViewport().setOpaque(false);
        stackScrollPane.setPreferredSize(new Dimension(DEFAULT_WIDTH - 60, STACK_SCROLL_HEIGHT));
        ScrollBarUtils.applyIdeaScrollBar(stackScrollPane);
        stackScrollPane.setBorder(BorderFactory.createLineBorder(ThemeUtils.getGlassBorderColor(), 1, true));

        detailsPanel.add(detailsTitleLabel, BorderLayout.NORTH);
        detailsPanel.add(stackScrollPane, BorderLayout.CENTER);
        detailsPanel.setVisible(false);

        // 3. 中间工作容器 (centerContainer)
        JPanel centerContainer = new JPanel(new BorderLayout(0, 8));
        centerContainer.setOpaque(false);
        centerContainer.add(topSection, BorderLayout.NORTH);
        centerContainer.add(detailsPanel, BorderLayout.CENTER);

        root.add(centerContainer, BorderLayout.CENTER);

        // 4. 底部操作栏
        JPanel bottomBar = new JPanel(new BorderLayout());
        bottomBar.setOpaque(false);
        bottomBar.setBorder(new EmptyBorder(8, 0, 0, 0));

        toggleLabel = new JLabel(I18nUtils.getString(I18nKeys.EXCEPTION_DIALOG_SHOW_DETAILS));
        toggleLabel.setIcon(UIManager.getIcon("Tree.collapsedIcon"));
        toggleLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        toggleLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        toggleLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        sendLogBtn = new JButton(I18nUtils.getString(I18nKeys.EXCEPTION_DIALOG_SEND_LOG));
        sendLogBtn.putClientProperty("JButton.buttonType", "default");
        sendLogBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        sendLogBtn.setBackground(new Color(0x35, 0x74, 0xF0));
        sendLogBtn.setForeground(Color.WHITE);

        bottomBar.add(toggleLabel, BorderLayout.WEST);
        bottomBar.add(sendLogBtn, BorderLayout.EAST);
        root.add(bottomBar, BorderLayout.SOUTH);

        setContentPane(root);
        DialogWallpaperSupport.install(this);
        pack();
        setSize(DEFAULT_WIDTH, Math.max(DEFAULT_COLLAPSED_HEIGHT, getPreferredSize().height));
    }

    /**
     * 创建支持自动折行且精确动态计算高度的文本显示框
     */
    private JTextArea createAutoWrapTextArea(Font font, Color fg) {
        JTextArea area = new JTextArea() {
            @Override
            public Dimension getPreferredSize() {
                int w = getWidth() > 0 ? getWidth() : (DEFAULT_WIDTH - 60);
                javax.swing.text.View view = getUI().getRootView(this);
                if (view != null) {
                    view.setSize(w, Short.MAX_VALUE);
                    float h = view.getPreferredSpan(javax.swing.text.View.Y_AXIS);
                    return new Dimension(w, (int) Math.ceil(h));
                }
                return super.getPreferredSize();
            }
        };
        FallbackTextAreaUI.apply(area);
        area.setFont(font);
        if (fg != null) {
            area.setForeground(fg);
        }
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setEditable(false);
        area.setOpaque(false);
        area.setBorder(null);
        area.setAlignmentX(Component.LEFT_ALIGNMENT);
        return area;
    }

    /**
     * 运行时数据加载
     */
    private void initData(BaseException ex) {
        if (ex == null) return;
        ExceptionCategory category = ex.getCategory();
        ErrorCode code = ex.getErrorCode();

        setTitle("BoviniShell - " + category.getDisplayName());
        mainTitleLabel.setText(String.format("[%s] %s", category.getDisplayName(), category.getEnglishName()));

        badgeTextLabel.setText(category.getDisplayName());
        badgeWrapperPanel.setBackground(Color.decode(category.getBadgeColor()));

        codeLabel.setText("CODE: " + code.getCode());
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        timeLabel.setText(ex.getTimestamp().format(formatter));

        String rawMsg = ex.getMessage() != null ? ex.getMessage() : "";
        String cleanMsg = rawMsg.replaceFirst("^(错误|ERROR)[:：\\s\\n]+", "");
        msgArea.setText(cleanMsg);

        StringWriter sw = new StringWriter();
        ex.printStackTrace(new PrintWriter(sw));
        stackTraceText = sw.toString();
        stackArea.setText(stackTraceText);
        stackArea.setCaretPosition(0);

        pack();
        setSize(DEFAULT_WIDTH, Math.max(DEFAULT_COLLAPSED_HEIGHT, getPreferredSize().height));
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        toggleLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                toggleDetails();
            }
        });

        sendLogBtn.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(stackTraceText), null);
            JOptionPane.showMessageDialog(ExceptionDialog.this,
                    I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_COPIED),
                    I18nUtils.getString(I18nKeys.COMMON_INFO),
                    JOptionPane.INFORMATION_MESSAGE);
        });
    }

    private void toggleDetails() {
        detailsVisible = !detailsVisible;
        detailsPanel.setVisible(detailsVisible);
        toggleLabel.setText(detailsVisible ?
                I18nUtils.getString(I18nKeys.EXCEPTION_DIALOG_HIDE_DETAILS) :
                I18nUtils.getString(I18nKeys.EXCEPTION_DIALOG_SHOW_DETAILS));
        toggleLabel.setIcon(UIManager.getIcon(detailsVisible ? "Tree.expandedIcon" : "Tree.collapsedIcon"));
        if (detailsVisible) {
            setSize(DEFAULT_WIDTH, DEFAULT_EXPANDED_HEIGHT);
            SwingUtilities.invokeLater(() -> {
                if (stackScrollPane != null) {
                    stackScrollPane.getVerticalScrollBar().setValue(0);
                    stackScrollPane.getHorizontalScrollBar().setValue(0);
                }
            });
        } else {
            pack();
            setSize(DEFAULT_WIDTH, Math.max(DEFAULT_COLLAPSED_HEIGHT, getPreferredSize().height));
        }
        revalidate();
        repaint();
    }
}
