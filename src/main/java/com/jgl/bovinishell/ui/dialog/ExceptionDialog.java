package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.exception.BaseException;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ExceptionCategory;
import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.ui.FlatUIUtils;
import com.formdev.flatlaf.util.ColorFunctions;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.format.DateTimeFormatter;

public class ExceptionDialog extends JDialog {

    private final BaseException exception;
    private JPanel detailsPanel;
    private JLabel toggleLabel;
    private boolean detailsVisible = false;
    private String stackTraceText;

    private ExceptionDialog(Window owner, BaseException exception) {
        super(owner, "BoviniShell - " + exception.getCategory().getDisplayName(), ModalityType.APPLICATION_MODAL);
        this.exception = exception;
        initUI();
    }

    public static void showDialog(Window owner, BaseException exception) {
        SwingUtilities.invokeLater(() -> {
            ExceptionDialog dialog = new ExceptionDialog(owner, exception);
            dialog.setVisible(true);
        });
    }

    private void initUI() {
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(560, 240); // 初始小尺寸
        setResizable(false);
        setLocationRelativeTo(getOwner());

        JPanel root = new JPanel(new BorderLayout());
        root.setBorder(new EmptyBorder(20, 20, 20, 20));

        // 提取异常信息
        ExceptionCategory category = exception.getCategory();
        ErrorCode code = exception.getErrorCode();
        
        StringWriter sw = new StringWriter();
        exception.printStackTrace(new PrintWriter(sw));
        stackTraceText = sw.toString();

        // 1. 顶部标题
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setOpaque(false);
        
        JLabel mainTitle = new JLabel(String.format("[%s] %s", category.getDisplayName(), category.getEnglishName()));
        mainTitle.setFont(mainTitle.getFont().deriveFont(Font.PLAIN, 16f));
        mainTitle.setForeground(UIManager.getColor("Label.foreground"));
        headerPanel.add(mainTitle, BorderLayout.NORTH);

        // 2. 徽章行 (Badge Row)
        JPanel badgeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        badgeRow.setOpaque(false);
        badgeRow.setBorder(new EmptyBorder(12, 0, 16, 0));

        // 颜色徽章
        JLabel badgeLabel = new JLabel(category.getDisplayName());
        badgeLabel.setFont(badgeLabel.getFont().deriveFont(Font.BOLD, 12f));
        badgeLabel.setForeground(Color.WHITE);
        badgeLabel.setOpaque(true);
        badgeLabel.setBackground(Color.decode(category.getBadgeColor()));
        badgeLabel.setBorder(BorderFactory.createCompoundBorder(
            new com.formdev.flatlaf.ui.FlatLineBorder(new Insets(0,0,0,0), Color.decode(category.getBadgeColor()), 6, 6),
            new EmptyBorder(4, 8, 4, 8)
        ));
        
        // 我们用一个带圆角的面板来包裹标签，实现更完美的胶囊样式
        JPanel badgeWrapper = new JPanel(new BorderLayout());
        badgeWrapper.setOpaque(false);
        badgeWrapper.putClientProperty(FlatClientProperties.STYLE, "background: " + category.getBadgeColor() + "; arc: 10;");
        JLabel badgeText = new JLabel(category.getDisplayName());
        badgeText.setFont(badgeText.getFont().deriveFont(Font.BOLD, 12f));
        // FlatLaf 中可能浅色底色下白字看不清，但这里都是饱和色，直接用白字
        badgeText.setForeground(Color.WHITE); 
        badgeText.setBorder(new EmptyBorder(4, 8, 4, 8));
        badgeWrapper.add(badgeText);

        JLabel codeLabel = new JLabel("CODE: " + code.getCode());
        codeLabel.setFont(codeLabel.getFont().deriveFont(Font.BOLD, 12f));
        codeLabel.setForeground(UIManager.getColor("Label.foreground"));

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        JLabel timeLabel = new JLabel(exception.getTimestamp().format(formatter));
        timeLabel.setFont(timeLabel.getFont().deriveFont(Font.PLAIN, 12f));
        timeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        badgeRow.add(badgeWrapper);
        badgeRow.add(codeLabel);
        badgeRow.add(timeLabel);

        // 3. 错误信息与建议
        JPanel msgPanel = new JPanel();
        msgPanel.setLayout(new BoxLayout(msgPanel, BoxLayout.Y_AXIS));
        msgPanel.setOpaque(false);

        JLabel msgLabel = new JLabel("<html><b>" + exception.getMessage().replace("\n", "<br>") + "</b></html>");
        msgLabel.setFont(msgLabel.getFont().deriveFont(13f));
        
        JLabel suggestionLabel = new JLabel("<html>" + code.getSuggestion() + "</html>");
        suggestionLabel.setFont(suggestionLabel.getFont().deriveFont(12f));
        suggestionLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        
        msgLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        suggestionLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        
        msgPanel.add(msgLabel);
        msgPanel.add(Box.createVerticalStrut(10));
        msgPanel.add(suggestionLabel);

        // 顶部总容器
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
        
        JLabel detailsTitle = new JLabel("详细错误堆栈信息 (Stack Trace):");
        detailsTitle.setFont(detailsTitle.getFont().deriveFont(Font.BOLD, 12f));
        detailsTitle.setBorder(new EmptyBorder(0, 0, 8, 0));
        
        JTextArea stackArea = new JTextArea(stackTraceText);
        stackArea.setEditable(false);
        stackArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        stackArea.setBackground(UIManager.getColor("Panel.background"));
        stackArea.setForeground(UIManager.getColor("Label.disabledForeground"));
        
        JScrollPane scrollPane = new JScrollPane(stackArea);
        scrollPane.setPreferredSize(new Dimension(500, 200));
        // 圆角边框
        scrollPane.putClientProperty(FlatClientProperties.STYLE, "arc: 8;");
        // 如果是深色主题，给一个稍微亮一点的边框
        Color borderColor = UIManager.getColor("Component.borderColor");
        if (borderColor == null) borderColor = Color.GRAY;
        scrollPane.setBorder(BorderFactory.createLineBorder(ColorFunctions.mix(borderColor, Color.decode("#404040"), 0.5f), 1, true));

        detailsPanel.add(detailsTitle, BorderLayout.NORTH);
        detailsPanel.add(scrollPane, BorderLayout.CENTER);
        detailsPanel.setVisible(false);
        
        root.add(detailsPanel, BorderLayout.CENTER);

        // 5. 底部操作栏
        JPanel bottomBar = new JPanel(new BorderLayout());
        bottomBar.setOpaque(false);
        bottomBar.setBorder(new EmptyBorder(16, 0, 0, 0));

        // 展开/折叠按钮
        toggleLabel = new JLabel("显示详细信息");
        toggleLabel.setIcon(UIManager.getIcon("Tree.collapsedIcon"));
        toggleLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        toggleLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        toggleLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                toggleDetails();
            }
        });
        
        JButton sendLogBtn = new JButton("发送日志");
        sendLogBtn.putClientProperty("JButton.buttonType", "default");
        sendLogBtn.setBackground(new Color(0x3B, 0x82, 0xF6)); // 蓝色
        sendLogBtn.setForeground(Color.WHITE);
        sendLogBtn.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(stackTraceText), null);
            JOptionPane.showMessageDialog(ExceptionDialog.this, "日志已复制到剪贴板！", "成功", JOptionPane.INFORMATION_MESSAGE);
        });

        bottomBar.add(toggleLabel, BorderLayout.WEST);
        bottomBar.add(sendLogBtn, BorderLayout.EAST);
        
        root.add(bottomBar, BorderLayout.SOUTH);

        setContentPane(root);
    }

    private void toggleDetails() {
        detailsVisible = !detailsVisible;
        detailsPanel.setVisible(detailsVisible);
        toggleLabel.setText(detailsVisible ? "隐藏详细信息" : "显示详细信息");
        toggleLabel.setIcon(UIManager.getIcon(detailsVisible ? "Tree.expandedIcon" : "Tree.collapsedIcon"));
        
        // 动态调整窗口大小
        if (detailsVisible) {
            setSize(560, 480);
        } else {
            setSize(560, 240);
        }
        revalidate();
        repaint();
    }
}
