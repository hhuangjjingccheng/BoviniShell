package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.exception.BaseException;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ExceptionCategory;
import com.jgl.bovinishell.exception.ProgramException;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.View;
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
 * 对齐全应用标准模态对话框规范：
 * 1. 顶部采用统一 {@link DialogTitleBarPanel}（34px 高度、通栏 1px 底部分割线、macOS 红绿灯垂直居中对齐）；
 * 2. 中部展示异常大标题、分类徽章、错误码、时间戳、自动折行错误信息与可折叠堆栈详情；
 * 3. 底部采用通栏 1px 顶部分割线操作栏，支持深浅主题实时热切换与壁纸玻璃质感。
 */
public class ExceptionDialog extends JDialog implements ThemeRefreshable {
    private static final int DEFAULT_WIDTH = 600;
    private static final int DEFAULT_COLLAPSED_HEIGHT = 300;
    private static final int DEFAULT_EXPANDED_HEIGHT = 540;
    private static final int STACK_SCROLL_HEIGHT = 200;
    private static final int CONTENT_HORIZONTAL_PADDING = 20;

    private final BaseException exception;
    private DialogTitleBarPanel titleBarPanel;
    private JPanel bottomBar;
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

    @Override
    public void setTitle(String title) {
        super.setTitle(title);
        if (titleBarPanel != null) {
            titleBarPanel.setTitleText(title);
        }
    }

    /**
     * 纯 UI 组件初始化（对齐全应用 DialogTitleBarPanel + 通栏上下分割线规范）
     */
    private void initComponents() {
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(DEFAULT_WIDTH, 280));
        setResizable(true);
        WindowUtils.installEscapeCloseOperation(this);

        getContentPane().setLayout(new BorderLayout(0, 0));
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        // 统一顶层窗口样式：macOS 原生全窗口内容与透明标题栏集成，红绿灯 34px 严格垂直居中
        MacWindowUtils.applyDialogTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT);

        // 1. 顶部标准标题栏（34px 基准高度 + 通栏 1px 底部分割线 + 标题垂直居中）
        titleBarPanel = new DialogTitleBarPanel(this, getTitle());
        getContentPane().add(titleBarPanel, BorderLayout.NORTH);

        // 2. 上半部分内容面板 (topSection)
        JPanel topSection = new JPanel();
        topSection.setLayout(new BoxLayout(topSection, BoxLayout.Y_AXIS));
        topSection.setOpaque(false);

        // 2.1 大标题
        mainTitleLabel = new JLabel("Program Error");
        mainTitleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 16f));
        mainTitleLabel.setForeground(UIManager.getColor("Label.foreground"));
        mainTitleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        topSection.add(mainTitleLabel);
        topSection.add(Box.createVerticalStrut(10));

        // 2.2 徽章行 (Badge Row)：零左缩进，与标题和错误信息严格左对齐
        JPanel badgeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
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
        badgeRow.add(Box.createHorizontalStrut(10));
        badgeRow.add(codeLabel);
        badgeRow.add(Box.createHorizontalStrut(10));
        badgeRow.add(timeLabel);
        topSection.add(badgeRow);
        topSection.add(Box.createVerticalStrut(14));

        // 2.3 错误描述与建议文本
        errHeaderLabel = new JLabel(I18nUtils.getString(I18nKeys.EXCEPTION_DIALOG_ERROR_INFO));
        errHeaderLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        errHeaderLabel.setForeground(UIManager.getColor("Label.foreground"));
        errHeaderLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        topSection.add(errHeaderLabel);
        topSection.add(Box.createVerticalStrut(4));

        msgArea = createAutoWrapTextArea(FontUtils.getUIFont(Font.PLAIN, 12.5f), null);
        topSection.add(msgArea);

        // 3. 堆栈信息面板 (detailsPanel)
        detailsPanel = new JPanel(new BorderLayout(0, 8));
        detailsPanel.setOpaque(false);
        detailsPanel.setBorder(new EmptyBorder(12, 0, 0, 0));

        detailsTitleLabel = new JLabel(I18nUtils.getString(I18nKeys.EXCEPTION_DIALOG_STACK_TRACE));
        detailsTitleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        detailsTitleLabel.setForeground(UIManager.getColor("Label.foreground"));

        stackArea = new JTextArea();
        FallbackTextAreaUI.apply(stackArea);
        stackArea.setEditable(false);
        stackArea.setOpaque(false);
        stackArea.setCaretColor(new Color(0, 0, 0, 0));
        stackArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));
        stackArea.setForeground(resolveStackForeground());
        stackArea.setMargin(new Insets(10, 12, 10, 12));

        stackScrollPane = new JScrollPane(stackArea) {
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
        stackScrollPane.setOpaque(false);
        stackScrollPane.getViewport().setOpaque(false);
        stackScrollPane.setPreferredSize(new Dimension(DEFAULT_WIDTH - CONTENT_HORIZONTAL_PADDING * 2, STACK_SCROLL_HEIGHT));
        ScrollBarUtils.applyIdeaScrollBar(stackScrollPane);
        stackScrollPane.setBorder(ThemeUtils.createDynamicRoundedBorder(1, 8, () ->
                AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper()
                        ? ThemeUtils.getGlassBorderColor()
                        : ThemeUtils.getHeaderSeparatorColor()));

        detailsPanel.add(detailsTitleLabel, BorderLayout.NORTH);
        detailsPanel.add(stackScrollPane, BorderLayout.CENTER);
        detailsPanel.setVisible(false);

        // 4. 中间工作容器 (centerContainer)
        JPanel centerContainer = new JPanel(new BorderLayout(0, 8));
        centerContainer.setOpaque(false);
        centerContainer.setBorder(new EmptyBorder(16, CONTENT_HORIZONTAL_PADDING, 14, CONTENT_HORIZONTAL_PADDING));
        centerContainer.add(topSection, BorderLayout.NORTH);
        centerContainer.add(detailsPanel, BorderLayout.CENTER);

        getContentPane().add(centerContainer, BorderLayout.CENTER);

        // 5. 底部操作栏（通栏 1px 动态顶部分割线，与全应用模态对话框底栏视觉统一）
        bottomBar = new JPanel(new BorderLayout());
        bottomBar.setOpaque(false);
        bottomBar.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createDynamicMatteBorder(1, 0, 0, 0, ThemeUtils::getHeaderSeparatorColor),
                new EmptyBorder(10, CONTENT_HORIZONTAL_PADDING, 12, CONTENT_HORIZONTAL_PADDING)
        ));

        toggleLabel = new JLabel(I18nUtils.getString(I18nKeys.EXCEPTION_DIALOG_SHOW_DETAILS));
        toggleLabel.setIcon(UIManager.getIcon("Tree.collapsedIcon"));
        toggleLabel.setVerticalAlignment(SwingConstants.CENTER);
        toggleLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        toggleLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        toggleLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        sendLogBtn = new JButton(I18nUtils.getString(I18nKeys.EXCEPTION_DIALOG_SEND_LOG));
        sendLogBtn.putClientProperty("JButton.buttonType", "default");
        sendLogBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 4,16,4,16;");
        sendLogBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        sendLogBtn.setBackground(new Color(0x35, 0x74, 0xF0));
        sendLogBtn.setForeground(Color.WHITE);
        sendLogBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        sendLogBtn.setFocusable(false);

        bottomBar.add(toggleLabel, BorderLayout.WEST);
        bottomBar.add(sendLogBtn, BorderLayout.EAST);
        getContentPane().add(bottomBar, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(sendLogBtn);

        DialogWallpaperSupport.install(this);
        pack();
        setSize(DEFAULT_WIDTH, Math.max(DEFAULT_COLLAPSED_HEIGHT, getPreferredSize().height));
        setLocationRelativeTo(getOwner());
    }

    private Color resolveStackForeground() {
        return ThemeUtils.isDark() ? new Color(0xBE, 0xC5, 0xD1) : new Color(0x2B, 0x2D, 0x30);
    }

    /**
     * 创建支持自动折行且精确动态计算高度的文本显示框
     */
    private JTextArea createAutoWrapTextArea(Font font, Color fg) {
        JTextArea area = new JTextArea() {
            @Override
            public Dimension getPreferredSize() {
                int w = getWidth() > 0 ? getWidth() : (DEFAULT_WIDTH - CONTENT_HORIZONTAL_PADDING * 2);
                View view = getUI().getRootView(this);
                if (view != null) {
                    view.setSize(w, Short.MAX_VALUE);
                    float h = view.getPreferredSpan(View.Y_AXIS);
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
        area.setCaretColor(new Color(0, 0, 0, 0));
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
        setLocationRelativeTo(getOwner());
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
            pack();
            setSize(DEFAULT_WIDTH, Math.max(DEFAULT_EXPANDED_HEIGHT, getPreferredSize().height));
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

    @Override
    public void refreshTheme() {
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);
        if (titleBarPanel != null) {
            titleBarPanel.refreshTheme();
        }
        Color fg = UIManager.getColor("Label.foreground");
        Color mutedFg = UIManager.getColor("Label.disabledForeground");
        if (mainTitleLabel != null) {
            mainTitleLabel.setForeground(fg);
        }
        if (codeLabel != null) {
            codeLabel.setForeground(fg);
        }
        if (timeLabel != null) {
            timeLabel.setForeground(mutedFg);
        }
        if (errHeaderLabel != null) {
            errHeaderLabel.setForeground(fg);
        }
        if (msgArea != null) {
            msgArea.setForeground(fg);
        }
        if (detailsTitleLabel != null) {
            detailsTitleLabel.setForeground(fg);
        }
        if (stackArea != null) {
            stackArea.setForeground(resolveStackForeground());
        }
        if (toggleLabel != null) {
            toggleLabel.setForeground(mutedFg);
            toggleLabel.setIcon(UIManager.getIcon(detailsVisible ? "Tree.expandedIcon" : "Tree.collapsedIcon"));
        }
        DialogWallpaperSupport.syncContainerOpacityForWallpaper(getContentPane());
        repaint();
    }

    public DialogTitleBarPanel getTitleBarPanel() {
        return titleBarPanel;
    }

    public JPanel getBottomBar() {
        return bottomBar;
    }
}
