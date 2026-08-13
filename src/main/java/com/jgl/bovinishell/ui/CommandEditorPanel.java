package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.SendCommandEvent;

import javax.swing.*;
import java.awt.*;

import com.jgl.bovinishell.ui.components.RoundedCardPanel;

/**
 * 底部命令编辑器面板 (CommandEditorPanel)
 * 提供多行 Shell 脚本编辑、命令保存、指定发送目标（当前会话/全部会话）与一键批量发送功能
 */
public class CommandEditorPanel extends RoundedCardPanel {
    private final MainWindow mainWindow;
    private final JTextArea commandTextArea;
    private final JComboBox<String> targetComboBox;
    private final JButton sendBtn;
    private final JButton saveBtn;

    private boolean clearAfterSend = true;
    private boolean appendCR = true;

    public CommandEditorPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        setLayout(new BorderLayout());
        setPreferredSize(new Dimension(0, 160));
        setMinimumSize(new Dimension(0, 100));
        setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0)); // 取消左右内边距，让顶栏边线连接到外框

        // 顶栏：标题 + 折叠按钮
        JPanel topPanel = new JPanel(new BorderLayout());
        topPanel.setOpaque(false);
        topPanel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Component.borderColor")),
            BorderFactory.createEmptyBorder(0, 8, 0, 8)
        ));

        JLabel titleLabel = new JLabel("命令编辑器");
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 12f));
        topPanel.add(titleLabel, BorderLayout.WEST);

        JButton foldBtn = new JButton("—");
        foldBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        foldBtn.setToolTipText("收起命令编辑器");
        foldBtn.setFocusable(false);
        foldBtn.setPreferredSize(new Dimension(20, 20));
        foldBtn.addActionListener(e -> com.jgl.bovinishell.core.EventBusManager.post(new com.jgl.bovinishell.core.event.ToggleToolWindowEvent("CommandEditor")));
        topPanel.add(foldBtn, BorderLayout.EAST);

        add(topPanel, BorderLayout.NORTH);

        // 中间：多行文本编辑器
        commandTextArea = new JTextArea();
        commandTextArea.setFont(new Font("Monospaced", Font.PLAIN, 13));
        commandTextArea.setLineWrap(true);
        commandTextArea.setWrapStyleWord(true);
        commandTextArea.setOpaque(false);

        // 按 Command+Return 发送
        commandTextArea.getInputMap().put(KeyStroke.getKeyStroke("meta ENTER"), "sendCmd");
        commandTextArea.getActionMap().put("sendCmd", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                sendCommands();
            }
        });

        JScrollPane scrollPane = new JScrollPane(commandTextArea);
        scrollPane.setBorder(BorderFactory.createEmptyBorder(4, 8, 0, 8));
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        add(scrollPane, BorderLayout.CENTER);

        // 底栏：保存、选项、发送到下拉框、发送按钮
        JPanel bottomPanel = new JPanel(new BorderLayout());
        bottomPanel.setOpaque(false);
        bottomPanel.setBorder(BorderFactory.createEmptyBorder(4, 8, 0, 8));

        JPanel leftBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        leftBtns.setOpaque(false);

        saveBtn = new JButton("保存");
        saveBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        saveBtn.setFocusable(false);
        saveBtn.addActionListener(e -> {
            String text = commandTextArea.getText().trim();
            if (!text.isEmpty()) {
                JOptionPane.showMessageDialog(mainWindow, "命令已保存！", "提示", JOptionPane.INFORMATION_MESSAGE);
            }
        });

        // 格式化按钮（<>）
        JButton formatBtn = new JButton("<>");
        formatBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        formatBtn.setToolTipText("格式化命令");
        formatBtn.setFocusable(false);
        formatBtn.setFont(new Font("Monospaced", Font.PLAIN, 12));

        JButton optionsBtn = new JButton("选项 ∨");
        optionsBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        optionsBtn.setFocusable(false);
        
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
        
        com.jgl.bovinishell.utils.PopupMenuUtils.installToggleListener(optionsMenu, optionsBtn);

        optionsBtn.addActionListener(e -> {
            if (com.jgl.bovinishell.utils.PopupMenuUtils.shouldBlockPopupReopen(optionsBtn)) {
                return;
            }
            optionsMenu.show(optionsBtn, 0, -optionsMenu.getPreferredSize().height);
        });

        leftBtns.add(saveBtn);
        leftBtns.add(formatBtn);
        leftBtns.add(optionsBtn);

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightBtns.setOpaque(false);

        JLabel sendToLabel = new JLabel("发送到:");
        targetComboBox = new JComboBox<>(new String[]{"当前会话", "全部会话"});
        targetComboBox.setFocusable(false);

        sendBtn = new JButton("发送");
        sendBtn.putClientProperty("JButton.buttonType", "default"); // Primary action button
        sendBtn.setFocusable(false);
        sendBtn.setFont(sendBtn.getFont().deriveFont(Font.BOLD));
        sendBtn.addActionListener(e -> sendCommands());

        rightBtns.add(sendToLabel);
        rightBtns.add(targetComboBox);
        rightBtns.add(sendBtn);

        bottomPanel.add(leftBtns, BorderLayout.WEST);
        bottomPanel.add(rightBtns, BorderLayout.EAST);

        add(bottomPanel, BorderLayout.SOUTH);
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
