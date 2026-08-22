package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.util.ColorFunctions;
import com.jgl.bovinishell.exception.BaseException;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ExceptionCategory;
import com.jgl.bovinishell.exception.ProgramException;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;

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
    private BaseException exception;
    private JLabel mainTitleLabel;
    private JPanel badgeWrapperPanel;
    private JLabel badgeTextLabel;
    private JLabel codeLabel;
    private JLabel timeLabel;
    private JLabel msgLabel;
    private JLabel suggestionLabel;
    private JPanel detailsPanel;
    private JLabel detailsTitleLabel;
    private JTextArea stackArea;
    private JLabel toggleLabel;
    private JButton sendLogBtn;
    private boolean detailsVisible = false;
    private String stackTraceText = "";

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public ExceptionDialog() {
        this(null, new ProgramException(ErrorCode.OTHER_UNCAUGHT_RUNTIME_ERROR, "示例异常信息：网络连接已断开"));
    }

    public ExceptionDialog(Window owner, BaseException exception) {
        super(owner, "BoviniShell 异常提示", ModalityType.APPLICATION_MODAL);
        this.exception = exception != null ? exception : new ProgramException(ErrorCode.OTHER_UNCAUGHT_RUNTIME_ERROR, "未知异常");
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
        setSize(560, 240);
        setResizable(false);
        setLocationRelativeTo(getOwner());

        JPanel root = new JPanel(new BorderLayout());
        root.setBorder(new EmptyBorder(20, 20, 20, 20));

        // 1. 顶部标题
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setOpaque(false);
        mainTitleLabel = new JLabel("[程序错误] Program Error");
        mainTitleLabel.setFont(mainTitleLabel.getFont().deriveFont(Font.PLAIN, 16f));
        mainTitleLabel.setForeground(UIManager.getColor("Label.foreground"));
        headerPanel.add(mainTitleLabel, BorderLayout.NORTH);

        // 2. 徽章行 (Badge Row)
        JPanel badgeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        badgeRow.setOpaque(false);
        badgeRow.setBorder(new EmptyBorder(12, 0, 16, 0));

        badgeWrapperPanel = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(getBackground());
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        badgeWrapperPanel.setOpaque(false);
        badgeWrapperPanel.setBackground(Color.decode("#EF4444"));

        badgeTextLabel = new JLabel("程序错误");
        badgeTextLabel.setFont(badgeTextLabel.getFont().deriveFont(Font.BOLD, 12f));
        badgeTextLabel.setForeground(Color.WHITE);
        badgeTextLabel.setBorder(new EmptyBorder(4, 8, 4, 8));
        badgeWrapperPanel.add(badgeTextLabel, BorderLayout.CENTER);

        codeLabel = new JLabel("CODE: 50001");
        codeLabel.setFont(codeLabel.getFont().deriveFont(Font.BOLD, 12f));
        codeLabel.setForeground(UIManager.getColor("Label.foreground"));

        timeLabel = new JLabel("2026-08-18 12:00:00");
        timeLabel.setFont(timeLabel.getFont().deriveFont(Font.PLAIN, 12f));
        timeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        badgeRow.add(badgeWrapperPanel);
        badgeRow.add(codeLabel);
        badgeRow.add(timeLabel);

        // 3. 错误信息与建议
        JPanel msgPanel = new JPanel();
        msgPanel.setLayout(new BoxLayout(msgPanel, BoxLayout.Y_AXIS));
        msgPanel.setOpaque(false);

        msgLabel = new JLabel("<html><b>发生未捕获的运行时异常</b></html>");
        msgLabel.setFont(msgLabel.getFont().deriveFont(13f));
        suggestionLabel = new JLabel("<html>建议检查网络或日志详情。</html>");
        suggestionLabel.setFont(suggestionLabel.getFont().deriveFont(12f));
        suggestionLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        msgLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        suggestionLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        msgPanel.add(msgLabel);
        msgPanel.add(Box.createVerticalStrut(10));
        msgPanel.add(suggestionLabel);

        JPanel topContainer = new JPanel(new BorderLayout());
        topContainer.setOpaque(false);
        topContainer.add(headerPanel, BorderLayout.NORTH);
        topContainer.add(badgeRow, BorderLayout.CENTER);
        topContainer.add(msgPanel, BorderLayout.SOUTH);
        root.add(topContainer, BorderLayout.NORTH);

        // 4. 堆栈信息面板 (初始隐藏)
        detailsPanel = new JPanel(new BorderLayout());
        detailsPanel.setOpaque(false);
        detailsPanel.setBorder(new EmptyBorder(16, 0, 16, 0));

        detailsTitleLabel = new JLabel("详细错误堆栈信息 (Stack Trace):");
        detailsTitleLabel.setFont(detailsTitleLabel.getFont().deriveFont(Font.BOLD, 12f));
        detailsTitleLabel.setBorder(new EmptyBorder(0, 0, 8, 0));

        stackArea = new JTextArea();
        FallbackTextAreaUI.apply(stackArea);
        stackArea.setEditable(false);
        stackArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11f));
        stackArea.setBackground(UIManager.getColor("Panel.background"));
        stackArea.setForeground(UIManager.getColor("Label.disabledForeground"));

        JScrollPane scrollPane = new JScrollPane(stackArea);
        scrollPane.setPreferredSize(new Dimension(500, 200));
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);
        Color borderColor = UIManager.getColor("Component.borderColor");
        if (borderColor == null) borderColor = Color.GRAY;
        scrollPane.setBorder(BorderFactory.createLineBorder(ColorFunctions.mix(borderColor, Color.decode("#404040"), 0.5f), 1, true));

        detailsPanel.add(detailsTitleLabel, BorderLayout.NORTH);
        detailsPanel.add(scrollPane, BorderLayout.CENTER);
        detailsPanel.setVisible(false);
        root.add(detailsPanel, BorderLayout.CENTER);

        // 5. 底部操作栏
        JPanel bottomBar = new JPanel(new BorderLayout());
        bottomBar.setOpaque(false);
        bottomBar.setBorder(new EmptyBorder(16, 0, 0, 0));

        toggleLabel = new JLabel("显示详细信息");
        toggleLabel.setIcon(UIManager.getIcon("Tree.collapsedIcon"));
        toggleLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        toggleLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        sendLogBtn = new JButton("发送日志");
        sendLogBtn.putClientProperty("JButton.buttonType", "default");
        sendLogBtn.setBackground(new Color(0x3B, 0x82, 0xF6));
        sendLogBtn.setForeground(Color.WHITE);

        bottomBar.add(toggleLabel, BorderLayout.WEST);
        bottomBar.add(sendLogBtn, BorderLayout.EAST);
        root.add(bottomBar, BorderLayout.SOUTH);

        setContentPane(root);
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

        msgLabel.setText("<html><b>" + (ex.getMessage() != null ? ex.getMessage().replace("\n", "<br>") : "") + "</b></html>");
        suggestionLabel.setText("<html>" + code.getSuggestion() + "</html>");

        StringWriter sw = new StringWriter();
        ex.printStackTrace(new PrintWriter(sw));
        stackTraceText = sw.toString();
        stackArea.setText(stackTraceText);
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
            JOptionPane.showMessageDialog(ExceptionDialog.this, "日志已复制到剪贴板！", "成功", JOptionPane.INFORMATION_MESSAGE);
        });
    }

    private void toggleDetails() {
        detailsVisible = !detailsVisible;
        detailsPanel.setVisible(detailsVisible);
        toggleLabel.setText(detailsVisible ? "隐藏详细信息" : "显示详细信息");
        toggleLabel.setIcon(UIManager.getIcon(detailsVisible ? "Tree.expandedIcon" : "Tree.collapsedIcon"));
        if (detailsVisible) {
            setSize(560, 480);
        } else {
            setSize(560, 240);
        }
        revalidate();
        repaint();
    }
}
