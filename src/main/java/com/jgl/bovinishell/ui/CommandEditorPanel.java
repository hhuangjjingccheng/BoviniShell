package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.extras.FlatSVGIcon;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.SendCommandEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.PopupMenuUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.beans.Beans;

/**
 * 底部命令编辑器面板 (CommandEditorPanel)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class CommandEditorPanel extends RoundedCardPanel {
    private MainWindow mainWindow;
    private JLabel titleLabel;
    private JButton foldBtn;
    private JTextArea commandTextArea;
    private JButton saveBtn;
    private JButton formatBtn;
    private JButton optionsBtn;
    private JLabel sendToLabel;
    private JComboBox<String> targetComboBox;
    private JButton sendBtn;
    private boolean clearAfterSend = true;
    private boolean appendCR = true;

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public CommandEditorPanel() {
        this(null);
    }

    public CommandEditorPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        initComponents();
        if (!Beans.isDesignTime()) {
            initEvents();
        }
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        setLayout(new BorderLayout());
        setPreferredSize(new Dimension(0, 160));
        setMinimumSize(new Dimension(0, 100));

        // 1. 顶栏：标题 + 折叠按钮
        JPanel topPanel = new JPanel(new BorderLayout());
        topPanel.setOpaque(false);
        topPanel.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        topPanel.setBorder(ThemeUtils.createHeaderBorder());

        titleLabel = new JLabel("命令编辑器 (Command Editor)");
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 12f));
        topPanel.add(titleLabel, BorderLayout.WEST);

        foldBtn = new JButton();
        foldBtn.setIcon(new FlatSVGIcon("icon/chevron-down.svg", 14, 14));
        foldBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        foldBtn.setToolTipText("折叠");
        foldBtn.setFocusable(false);
        foldBtn.setPreferredSize(new Dimension(20, 20));
        topPanel.add(foldBtn, BorderLayout.EAST);
        add(topPanel, BorderLayout.NORTH);

        // 2. 中间：多行文本编辑器
        commandTextArea = new JTextArea();
        commandTextArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 13f));
        commandTextArea.setLineWrap(true);
        commandTextArea.setWrapStyleWord(true);
        commandTextArea.setOpaque(false);

        JScrollPane scrollPane = new JScrollPane(commandTextArea);
        scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);
        scrollPane.setBorder(new EmptyBorder(4, 8, 0, 8));
        add(scrollPane, BorderLayout.CENTER);

        // 3. 底栏：保存、选项、发送到下拉框、发送按钮
        JPanel bottomPanel = new JPanel(new BorderLayout());
        bottomPanel.setOpaque(false);
        bottomPanel.setBorder(new EmptyBorder(4, 8, 0, 8));

        JPanel leftBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        leftBtns.setOpaque(false);

        saveBtn = new JButton("保存");
        saveBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        saveBtn.setFocusable(false);

        formatBtn = new JButton("<>");
        formatBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        formatBtn.setToolTipText("格式化命令");
        formatBtn.setFocusable(false);
        formatBtn.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));

        optionsBtn = new JButton("选项 ∨");
        optionsBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        optionsBtn.setFocusable(false);

        leftBtns.add(saveBtn);
        leftBtns.add(formatBtn);
        leftBtns.add(optionsBtn);

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightBtns.setOpaque(false);

        sendToLabel = new JLabel("发送到:");
        targetComboBox = new JComboBox<>(new String[]{"当前会话", "全部会话"});
        targetComboBox.setFocusable(false);

        sendBtn = new JButton("发送");
        sendBtn.putClientProperty("JButton.buttonType", "default");
        sendBtn.setFocusable(false);
        sendBtn.setFont(sendBtn.getFont().deriveFont(Font.BOLD));

        rightBtns.add(sendToLabel);
        rightBtns.add(targetComboBox);
        rightBtns.add(sendBtn);

        bottomPanel.add(leftBtns, BorderLayout.WEST);
        bottomPanel.add(rightBtns, BorderLayout.EAST);
        add(bottomPanel, BorderLayout.SOUTH);
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        foldBtn.addActionListener(e -> EventBusManager.post(new ToggleToolWindowEvent("CommandEditor")));

        commandTextArea.getInputMap().put(KeyStroke.getKeyStroke("meta ENTER"), "sendCmd");
        commandTextArea.getActionMap().put("sendCmd", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                sendCommands();
            }
        });

        saveBtn.addActionListener(e -> {
            String text = commandTextArea.getText().trim();
            if (!text.isEmpty()) {
                JOptionPane.showMessageDialog(mainWindow, "命令已保存！", "提示", JOptionPane.INFORMATION_MESSAGE);
            }
        });

        JPopupMenu optionsMenu = new JPopupMenu();
        JMenuItem shortcutItem = new JMenuItem("按Command+Return发送");
        shortcutItem.setEnabled(false);
        optionsMenu.add(shortcutItem);
        optionsMenu.addSeparator();

        JCheckBoxMenuItem clearItem = new JCheckBoxMenuItem("发送后清空", clearAfterSend);
        clearItem.addActionListener(e -> clearAfterSend = clearItem.isSelected());
        optionsMenu.add(clearItem);

        JCheckBoxMenuItem appendCRItem = new JCheckBoxMenuItem("末尾添加回车符CR", appendCR);
        appendCRItem.addActionListener(e -> appendCR = appendCRItem.isSelected());
        optionsMenu.add(appendCRItem);

        PopupMenuUtils.installToggleListener(optionsMenu, optionsBtn);
        optionsBtn.addActionListener(e -> {
            if (PopupMenuUtils.shouldBlockPopupReopen(optionsBtn)) {
                return;
            }
            optionsMenu.show(optionsBtn, 0, -optionsMenu.getPreferredSize().height);
        });

        sendBtn.addActionListener(e -> sendCommands());
    }

    private void sendCommands() {
        String code = commandTextArea.getText();
        if (code == null || code.trim().isEmpty()) return;
        if (appendCR) {
            if (!code.endsWith("\r") && !code.endsWith("\n")) {
                code += "\r";
            }
        }
        String targetStr = (String) targetComboBox.getSelectedItem();
        SendCommandEvent.Target target = "全部会话".equals(targetStr) ?
                SendCommandEvent.Target.ALL_SESSIONS : SendCommandEvent.Target.CURRENT_SESSION;
        EventBusManager.post(new SendCommandEvent(code, target));
        if (clearAfterSend) {
            commandTextArea.setText("");
        }
    }
}
